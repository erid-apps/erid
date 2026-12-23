//! Descargador streaming basado en la metadata ya autenticada.

use std::collections::BTreeMap;
use std::fs::OpenOptions;
use std::io::{Read, Write};
use std::path::Path;
use std::time::{Duration, Instant};

use reqwest::header::{ACCEPT_ENCODING, CONTENT_ENCODING, CONTENT_RANGE, CONTENT_TYPE, ETAG, IF_RANGE, RANGE};
use reqwest::{Client, Response, StatusCode};
use serde_json::json;
use sigstore_crypto::HashContext;
use sigstore_tuf::metadata::TargetFile;
use sigstore_types::HashAlgorithm;

use crate::state::{self, hex, strong_etag, FileLock, Partial, Sidecar, Temporary};
use crate::trust::{self, Session};
use crate::{App, Failure, Report, Result};

const CONNECT_TIMEOUT: Duration = Duration::from_secs(10);
const IDLE_TIMEOUT: Duration = Duration::from_secs(30);
const MAX_CONTINUATIONS: u32 = 5;
const BUFFER_SIZE: usize = 64 * 1024;

/// Lo que autoriza la metadata TUF para un target.
struct Artifact {
    path: String,
    length: u64,
    sha256: String,
    hashes: BTreeMap<String, String>,
    url: String,
}

fn valid_target_path(path: &str) -> bool {
    path.split('/').all(|segment| {
        !matches!(segment, "" | "." | "..")
            && segment.bytes().all(|b| b.is_ascii_alphanumeric() || b"._+-".contains(&b))
    })
}

fn artifact(app: &App, path: &str, target: &TargetFile, consistent: bool) -> Result<Artifact> {
    let unsupported = |message: String| Failure::new("unsupported_hash", message);
    if let Some(algorithm) = target.hashes.keys().find(|a| *a != "sha256" && *a != "sha512") {
        return Err(unsupported(format!("unknown hash algorithm {algorithm:?}")));
    }
    let sha256 = target
        .hashes
        .get("sha256")
        .filter(|h| h.len() == 64 && h.bytes().all(|b| b.is_ascii_hexdigit()))
        .ok_or_else(|| unsupported("a sha256 digest is required".into()))?
        .to_ascii_lowercase();
    let remote = match (consistent, path.rsplit_once('/')) {
        (false, _) => path.to_string(),
        (true, Some((dir, name))) => format!("{dir}/{sha256}.{name}"),
        (true, None) => format!("{sha256}.{path}"),
    };
    Ok(Artifact {
        path: path.to_string(),
        length: target.length,
        hashes: target.hashes.iter().map(|(a, h)| (a.clone(), h.to_ascii_lowercase())).collect(),
        url: format!("{}/targets/{remote}", app.repo),
        sha256,
    })
}

/// Calcula de forma incremental todos los hashes declarados.
struct Digests {
    contexts: Vec<(String, Box<dyn HashContext>)>,
    size: u64,
}

impl Digests {
    fn new(artifact: &Artifact) -> Result<Self> {
        let contexts = artifact
            .hashes
            .keys()
            .map(|name| {
                let algorithm = if name == "sha512" { HashAlgorithm::Sha2512 } else { HashAlgorithm::Sha2256 };
                let context = sigstore_crypto::default_provider()
                    .hash(algorithm)
                    .map_err(|e| Failure::new("internal", e.to_string()))?;
                Ok((name.clone(), context))
            })
            .collect::<Result<_>>()?;
        Ok(Self { contexts, size: 0 })
    }

    fn update(&mut self, data: &[u8]) {
        for (_, context) in &mut self.contexts {
            context.update(data);
        }
        self.size += data.len() as u64;
    }

    fn check(self, artifact: &Artifact) -> Result<()> {
        if self.size != artifact.length {
            return Err(Failure::new(
                "integrity",
                format!("length {}, expected {}", self.size, artifact.length),
            ));
        }
        for (name, context) in self.contexts {
            if Some(&hex(&context.finalize())) != artifact.hashes.get(&name) {
                return Err(Failure::new("integrity", format!("{name} mismatch")));
            }
        }
        Ok(())
    }
}

/// Alimenta los hashes con un archivo, por bloques; cede para poder cancelar.
async fn hash_file(path: &Path, artifact: &Artifact) -> Result<Digests> {
    let mut file = state::open_regular(path, OpenOptions::new().read(true))?;
    let mut digests = Digests::new(artifact)?;
    let mut buffer = vec![0; BUFFER_SIZE];
    let mut blocks = 0u32;
    loop {
        let read = file.read(&mut buffer)?;
        if read == 0 {
            return Ok(digests);
        }
        digests.update(&buffer[..read]);
        blocks += 1;
        if blocks % 64 == 0 {
            tokio::task::yield_now().await;
        }
    }
}

async fn matches(path: &Path, artifact: &Artifact) -> bool {
    match hash_file(path, artifact).await {
        Ok(digests) => digests.check(artifact).is_ok(),
        Err(_) => false,
    }
}

enum Outcome {
    Complete,
    Continue(Digests),
    /// 416: hay que descartar y empezar desde cero.
    Restart,
}

struct Download<'a> {
    app: &'a App,
    artifact: &'a Artifact,
    client: Client,
}

impl Download<'_> {
    /// Decide desde dónde continuar. `None` indica que el .part ya está completo.
    async fn inspect(&self, partial: &mut Partial, report: &mut Report) -> Result<Option<Digests>> {
        let artifact = self.artifact;
        let sidecar = state::read_sidecar(&partial.meta).filter(|s| {
            s.repo == self.app.repo
                && s.path == artifact.path
                && s.sha256 == artifact.sha256
                && s.length == artifact.length
        });
        if let Some(sidecar) = &sidecar {
            partial.etag = sidecar.etag.clone();
        }
        let found = match std::fs::symlink_metadata(&partial.file) {
            Ok(metadata) => Some(metadata),
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => None,
            // No se descarta lo que no se ha podido examinar.
            Err(error) => return Err(error.into()),
        };
        // Un enlace u otra cosa no se reanuda: se quita el nombre, no su destino.
        if let Some(metadata) = found.filter(state::single_file) {
            let size = metadata.len();
            if size == artifact.length && matches(&partial.file, artifact).await {
                report.bytes.insert("resumed_from", size);
                return Ok(None);
            }
            if size > 0 && size < artifact.length && sidecar.is_some() && strong_etag(&partial.etag) {
                let digests = hash_file(&partial.file, artifact).await?;
                report.bytes.insert("resumed_from", digests.size);
                return Ok(Some(digests));
            }
        }
        partial.discard()?;
        Ok(Some(Digests::new(artifact)?))
    }

    /// Deja en el .part el artefacto completo.
    async fn run(&self, partial: &mut Partial, report: &mut Report) -> Result<()> {
        let Some(mut digests) = self.inspect(partial, report).await? else {
            return Ok(());
        };
        let mut restarted = false;
        for _ in 0..=MAX_CONTINUATIONS {
            match self.request(partial, digests, report).await? {
                Outcome::Complete => return Ok(()),
                Outcome::Continue(next) => digests = next,
                Outcome::Restart if !restarted => {
                    restarted = true;
                    partial.discard()?;
                    digests = Digests::new(self.artifact)?;
                }
                Outcome::Restart => break,
            }
        }
        Err(Failure::new("http", "too many continuations"))
    }

    async fn request(&self, partial: &mut Partial, mut digests: Digests, report: &mut Report) -> Result<Outcome> {
        let artifact = self.artifact;
        let network = |e: reqwest::Error| Failure::new("network", format!("{e:?}"));
        let mut offset = digests.size;
        let mut request = self.client.get(&artifact.url).header(ACCEPT_ENCODING, "identity");
        if offset > 0 {
            request = request
                .header(RANGE, format!("bytes={offset}-"))
                .header(IF_RANGE, partial.etag.clone());
        }
        let mut response = request.send().await.map_err(network)?;
        let encoding = header(&response, CONTENT_ENCODING);
        if !encoding.is_empty() && encoding != "identity" {
            partial.discard()?;
            return Err(Failure::new("http", format!("unexpected Content-Encoding {encoding:?}")));
        }
        let etag = header(&response, ETAG);
        let status = response.status();
        let expected = if status == StatusCode::OK {
            // Representación completa: nunca se anexa a lo anterior.
            partial.discard()?;
            offset = 0;
            digests = Digests::new(artifact)?;
            report.bytes.insert("resumed_from", 0);
            if let Some(length) = response.content_length().filter(|l| *l != artifact.length) {
                return Err(Failure::new(
                    "integrity",
                    format!("Content-Length {length}, expected {}", artifact.length),
                ));
            }
            partial.etag = etag.clone();
            let sidecar = serde_json::to_vec(&Sidecar {
                schema: state::SIDECAR_SCHEMA,
                repo: self.app.repo.clone(),
                path: artifact.path.clone(),
                sha256: artifact.sha256.clone(),
                length: artifact.length,
                etag,
            })?;
            Temporary::write(&partial.meta, &sidecar)?.rename(&partial.meta)?;
            artifact.length
        } else if status == StatusCode::PARTIAL_CONTENT && offset > 0 {
            let mut last = check_range(&response, offset, artifact.length);
            if last.is_ok() && !etag.is_empty() && etag != partial.etag {
                last = Err(Failure::new("http", "206 with a different ETag"));
            }
            match last {
                Ok(last) => last - offset + 1,
                Err(failure) => {
                    partial.discard()?;
                    return Err(failure);
                }
            }
        } else if status == StatusCode::RANGE_NOT_SATISFIABLE && offset > 0 {
            return Ok(Outcome::Restart);
        } else {
            return Err(Failure::new("http", format!("unexpected status {status}")));
        };

        let mut options = OpenOptions::new();
        // Desde cero se exige crear el archivo: nunca se escribe en uno que ya existiera.
        if offset > 0 {
            options.append(true);
        } else {
            options.write(true).create_new(true);
        }
        let mut file = state::open_regular(&partial.file, &mut options)?;
        self.app.pause("after_headers").await?;

        let mut received = 0u64;
        while let Some(chunk) = response.chunk().await.map_err(network)? {
            if received + chunk.len() as u64 > expected {
                partial.discard()?;
                return Err(Failure::new("integrity", "body longer than expected"));
            }
            file.write_all(&chunk)?;
            digests.update(&chunk);
            received += chunk.len() as u64;
            *report.bytes.entry("transferred").or_default() += chunk.len() as u64;
        }
        if received < expected {
            return Err(Failure::new(
                "network",
                format!("body ended after {received} of {expected} bytes"),
            ));
        }
        Ok(if digests.size == artifact.length {
            Outcome::Complete
        } else {
            Outcome::Continue(digests)
        })
    }
}

fn header(response: &Response, name: reqwest::header::HeaderName) -> String {
    response
        .headers()
        .get(name)
        .map(|v| String::from_utf8_lossy(v.as_bytes()).into_owned())
        .unwrap_or_default()
}

/// Valida un Content-Range de rango único y devuelve su último byte.
fn check_range(response: &Response, offset: u64, length: u64) -> Result<u64> {
    if header(response, CONTENT_TYPE).starts_with("multipart/") {
        return Err(Failure::new("http", "multipart/byteranges is not supported"));
    }
    let value = header(response, CONTENT_RANGE);
    let parsed = value.strip_prefix("bytes ").and_then(|spec| {
        let (span, total) = spec.split_once('/')?;
        let (first, last) = span.split_once('-')?;
        Some((first.parse::<u64>().ok()?, last.parse::<u64>().ok()?, total.parse::<u64>().ok()?))
    });
    match parsed {
        Some((first, last, total)) if first == offset && total == length && last >= first && last < length => Ok(last),
        _ => Err(Failure::new(
            "http",
            format!("invalid Content-Range {value:?} for offset {offset}"),
        )),
    }
}

/// Resuelve, descarga, revalida y activa un target.
pub async fn fetch(app: &App, target_path: &str, report: &mut Report) -> Result<()> {
    if !valid_target_path(target_path) {
        return Err(Failure::new("invalid_target", format!("invalid target path {target_path:?}")));
    }
    let start = Instant::now();
    let first = trust::refresh(app, Some(target_path)).await;
    report.timed("tuf_initial", start);
    let mut first: Session = first?;
    report.authorization = Some(json!({ "initial": first.identity, "final": null }));
    let target = first.target.clone().ok_or_else(|| Failure::new("internal", "no target"))?;
    report.target = Some(json!({ "path": target_path, "length": target.length }));
    let artifact = artifact(app, target_path, &target, first.consistent)?;
    report.hash = Some(json!({ "sha256": artifact.sha256 }));

    let _lock = FileLock::try_new(&app.path(format!("locks/{}.lock", artifact.sha256)))?;
    // Se declara antes que `partial` para que siga abierto mientras este se limpia.
    let (_partial_handle, partial_dir) = state::open_dir(&app.path("partial"))?;
    let mut partial = Partial {
        file: partial_dir.join(format!("{}.part", artifact.sha256)),
        meta: partial_dir.join(format!("{}.json", artifact.sha256)),
        etag: String::new(),
        keep: false,
    };
    let stored = app.path(format!("store/{}", artifact.sha256));
    let start = Instant::now();
    let have_stored = matches(&stored, &artifact).await;
    if have_stored {
        partial.keep = true;
        report.timed("verify", start);
    } else {
        let client = Client::builder()
            .connect_timeout(CONNECT_TIMEOUT)
            .read_timeout(IDLE_TIMEOUT)
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .map_err(|e| Failure::new("network", e.to_string()))?;
        let start = Instant::now();
        let outcome = Download { app, artifact: &artifact, client }.run(&mut partial, report).await;
        report.timed("download", start);
        outcome?;
        // Se comprueba lo que quedó en disco antes de revalidar.
        let start = Instant::now();
        if let Err(failure) = hash_file(&partial.file, &artifact).await?.check(&artifact) {
            partial.discard()?;
            return Err(failure);
        }
        report.timed("verify", start);
    }

    app.pause("before_recheck").await?;
    let start = Instant::now();
    let second = recheck(app, &mut first, &artifact, &mut partial, report).await;
    report.timed("tuf_recheck", start);
    second?;

    app.pause("before_publish").await?;
    let start = Instant::now();
    if !have_stored {
        std::fs::rename(&partial.file, &stored)?;
        partial.keep = true;
        state::remove(&partial.meta)?;
    }
    state::activate(app, &artifact.sha256).await?;
    report.timed("activate", start);
    report.activated = true;
    Ok(())
}

/// La metadata original sigue vigente y una nueva autoriza el mismo contenido.
async fn recheck(
    app: &App,
    first: &mut Session,
    artifact: &Artifact,
    partial: &mut Partial,
    report: &mut Report,
) -> Result<()> {
    // Sobre la instancia original no hay red: solo se revalidan roles ya cargados.
    first
        .updater
        .get_target_info(&artifact.path, jiff::Timestamp::now())
        .await
        .map_err(trust::classify)?;

    let second = match trust::refresh(app, Some(&artifact.path)).await {
        Err(failure) if failure.code == "target_not_found" => {
            partial.discard()?;
            return Err(Failure::new("authorization_changed", "target is no longer authorized"));
        }
        other => other?,
    };
    if let Some(authorization) = report.authorization.as_mut() {
        authorization["final"] = second.identity.clone();
    }
    let same = second.target.as_ref().is_some_and(|target| {
        target.length == artifact.length
            && target.hashes.len() == artifact.hashes.len()
            && target
                .hashes
                .iter()
                .all(|(a, h)| artifact.hashes.get(a).is_some_and(|x| x.eq_ignore_ascii_case(h)))
    });
    if !same {
        partial.discard()?;
        return Err(Failure::new("authorization_changed", "target content changed during the download"));
    }
    first
        .updater
        .get_target_info(&artifact.path, jiff::Timestamp::now())
        .await
        .map_err(trust::classify)?;
    Ok(())
}
