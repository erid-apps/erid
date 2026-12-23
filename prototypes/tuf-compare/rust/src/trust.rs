//! Refresh TUF, identidad de la metadata autorizante y revalidación local.

use std::collections::BTreeMap;
use std::error::Error as _;
use std::time::Duration;

use serde_json::{json, Map, Value};
use sigstore_tuf::metadata::{MetaFile, TargetFile};
use sigstore_tuf::{Error, FileStore, HttpRepository, Updater};

use crate::state::{hex, FileLock};
use crate::{App, Failure, Result};

const REFRESH_TIMEOUT: Duration = Duration::from_secs(120);

/// Resultado de un refresh. Conserva el Updater con la metadata original.
pub struct Session {
    pub updater: Updater,
    pub consistent: bool,
    pub target: Option<TargetFile>,
    pub identity: Value,
}

pub fn classify(error: Error) -> Failure {
    let mut message = error.to_string();
    let mut source = error.source();
    while let Some(cause) = source {
        message = format!("{message}: {cause}");
        source = cause.source();
    }
    let code = match &error {
        Error::Expired { .. } => "expired",
        Error::ThresholdNotMet { .. }
        | Error::DuplicateSignature { .. }
        | Error::UnusableKey { .. }
        | Error::UnsupportedScheme { .. } => "signature",
        Error::Rollback { .. } | Error::BadRootVersion { .. } | Error::EqualVersion { .. } => "rollback",
        Error::TargetNotFound(_) => "target_not_found",
        Error::Io { .. } => "disk",
        Error::Transport { source: Some(_), .. } => "network",
        Error::Transport { message, .. }
            if message.contains("returned status") || message.ends_with("not found") =>
        {
            "http"
        }
        _ => "metadata",
    };
    Failure::new(code, message)
}

/// Actualiza la metadata y, si se pide, resuelve un target.
pub async fn refresh(app: &App, target_path: Option<&str>) -> Result<Session> {
    let _lock = FileLock::wait(&app.path("metadata.lock")).await?;
    tokio::time::timeout(REFRESH_TIMEOUT, refresh_locked(app, target_path))
        .await
        .map_err(|_| Failure::new("network", "refresh exceeded 120 s"))?
}

async fn refresh_locked(app: &App, target_path: Option<&str>) -> Result<Session> {
    let repository = HttpRepository::new(&format!("{}/metadata/", app.repo)).map_err(classify)?;
    let mut updater = Updater::new(repository, &app.root)
        .map_err(classify)?
        .with_store(FileStore::new(app.path("metadata")));
    let now = jiff::Timestamp::now();
    updater.refresh(now).await.map_err(classify)?;
    let target = match target_path {
        Some(path) => Some(
            updater
                .get_target_info(path, now)
                .await
                .map_err(classify)?
                .ok_or_else(|| Failure::new("target_not_found", format!("target {path} not found")))?,
        ),
        None => None,
    };
    let identity = identity(app, &updater)?;
    Ok(Session {
        consistent: updater.trusted().root().consistent_snapshot,
        updater,
        target,
        identity,
    })
}

/// La biblioteca omite algoritmos desconocidos en los pines; la PoC los rechaza.
fn check_pins(pins: &BTreeMap<String, MetaFile>) -> Result<()> {
    for (name, pin) in pins {
        for algorithm in pin.hashes.iter().flat_map(|hashes| hashes.keys()) {
            if algorithm != "sha256" && algorithm != "sha512" {
                return Err(Failure::new(
                    "unsupported_hash",
                    format!("unknown hash algorithm {algorithm:?} pinned for {name}"),
                ));
            }
        }
    }
    Ok(())
}

/// Describe la metadata en la que se basa la autorización.
fn identity(app: &App, updater: &Updater) -> Result<Value> {
    let trusted = updater.trusted();
    let incomplete = || Failure::new("metadata", "incomplete refresh");
    let timestamp = trusted.timestamp().ok_or_else(incomplete)?;
    let snapshot = trusted.snapshot().ok_or_else(incomplete)?;
    let targets = trusted.targets_role("targets").ok_or_else(incomplete)?;
    check_pins(&timestamp.meta)?;
    check_pins(&snapshot.meta)?;

    let versions = [
        ("root", trusted.root().version),
        ("timestamp", timestamp.version),
        ("snapshot", snapshot.version),
        ("targets", targets.version),
    ];
    let mut identity = Map::new();
    for (role, version) in versions {
        // La biblioteca solo avisa si no puede escribir la caché: se comprueba aquí.
        let bytes = std::fs::read(app.path(format!("metadata/{role}.json")))?;
        let cached = serde_json::from_slice::<Value>(&bytes)
            .ok()
            .and_then(|doc| doc["signed"]["version"].as_u64());
        if cached != Some(version) {
            return Err(Failure::new(
                "disk",
                format!("cached {role} does not match the trusted version {version}"),
            ));
        }
        let digest = hex(sigstore_crypto::sha256(&bytes).as_bytes());
        identity.insert(role.into(), json!({ "version": version, "sha256": digest }));
    }
    let pinned: BTreeMap<_, _> = snapshot.meta.iter().map(|(name, meta)| (name, meta.version)).collect();
    identity.insert("pinned".into(), json!(pinned));
    Ok(Value::Object(identity))
}
