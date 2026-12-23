//! PoC experimental: cliente TUF (sigstore-tuf) y descargador streaming. Ver ../../SPEC.md.

mod download;
mod state;
mod trust;

use std::collections::BTreeMap;
use std::path::PathBuf;
use std::process::ExitCode;
use std::time::{Duration, Instant};

use serde::Serialize;
use serde_json::{json, Value};

/// Error con el código común de la SPEC.
#[derive(Debug)]
pub struct Failure {
    pub code: &'static str,
    pub message: String,
}

impl Failure {
    pub fn new(code: &'static str, message: impl Into<String>) -> Self {
        Self { code, message: message.into() }
    }
}

impl From<std::io::Error> for Failure {
    fn from(error: std::io::Error) -> Self {
        Failure::new("disk", error.to_string())
    }
}

impl From<serde_json::Error> for Failure {
    fn from(error: serde_json::Error) -> Self {
        Failure::new("internal", error.to_string())
    }
}

pub type Result<T> = std::result::Result<T, Failure>;

fn exit_code(code: &str) -> u8 {
    match code {
        "usage" => 2,
        "signature" => 10,
        "expired" => 11,
        "rollback" => 12,
        "metadata" => 13,
        "target_not_found" => 14,
        "integrity" | "unsupported_hash" | "invalid_target" => 20,
        "authorization_changed" => 21,
        "network" | "http" => 30,
        "disk" => 40,
        "locked" => 41,
        "cancelled" => 130,
        _ => 1,
    }
}

#[derive(Serialize)]
pub struct Report {
    schema: u32,
    command: String,
    result: &'static str,
    error: Option<Value>,
    pub target: Option<Value>,
    pub hash: Option<Value>,
    pub bytes: BTreeMap<&'static str, u64>,
    pub activated: bool,
    pub authorization: Option<Value>,
    pub timings_ms: BTreeMap<&'static str, f64>,
}

impl Report {
    pub fn timed(&mut self, name: &'static str, start: Instant) {
        *self.timings_ms.entry(name).or_default() += start.elapsed().as_secs_f64() * 1000.0;
    }
}

pub struct App {
    pub repo: String,
    pub state: PathBuf,
    pub root: Vec<u8>,
    pause_at: Option<String>,
}

impl App {
    pub fn path(&self, relative: impl AsRef<std::path::Path>) -> PathBuf {
        self.state.join(relative)
    }

    /// Detiene la ejecución en un punto de prueba hasta que exista resume.<punto>.
    pub async fn pause(&self, point: &str) -> Result<()> {
        if self.pause_at.as_deref() != Some(point) {
            return Ok(());
        }
        std::fs::write(self.path(format!("paused.{point}")), b"")?;
        while !self.path(format!("resume.{point}")).exists() {
            tokio::time::sleep(Duration::from_millis(20)).await;
        }
        Ok(())
    }
}

async fn execute(args: &[String], report: &mut Report) -> Result<()> {
    let usage = |message: &str| Failure::new("usage", message);
    let command = args.first().map(String::as_str).unwrap_or_default();
    if command != "refresh" && command != "fetch" {
        return Err(usage("expected refresh or fetch"));
    }
    report.command = command.to_string();

    let mut options = BTreeMap::new();
    for pair in args[1..].chunks(2) {
        match pair {
            [flag, value] if ["--repo", "--root", "--state", "--target", "--pause-at"].contains(&flag.as_str()) => {
                options.insert(flag.as_str(), value.clone());
            }
            _ => return Err(usage("unknown or incomplete option")),
        }
    }
    let required = |name: &str| options.get(name).cloned().ok_or_else(|| usage(&format!("missing {name}")));
    let app = App {
        repo: required("--repo")?.trim_end_matches('/').to_string(),
        state: PathBuf::from(required("--state")?),
        root: std::fs::read(required("--root")?).map_err(|e| usage(&format!("root: {e}")))?,
        pause_at: options.get("--pause-at").cloned(),
    };
    for dir in ["metadata", "locks", "partial", "store"] {
        std::fs::create_dir_all(app.path(dir))?;
    }

    if command == "refresh" {
        let start = Instant::now();
        let session = trust::refresh(&app, None).await;
        report.timed("tuf_initial", start);
        report.authorization = Some(json!({ "initial": session?.identity, "final": null }));
        return Ok(());
    }
    download::fetch(&app, &required("--target")?, report).await
}

/// Espera SIGINT o SIGTERM.
async fn cancelled() {
    use tokio::signal::unix::{signal, SignalKind};
    let mut terminate = signal(SignalKind::terminate()).expect("signal handler");
    tokio::select! {
        _ = tokio::signal::ctrl_c() => {}
        _ = terminate.recv() => {}
    }
}

#[tokio::main(flavor = "current_thread")]
async fn main() -> ExitCode {
    let started = Instant::now();
    let args: Vec<String> = std::env::args().skip(1).collect();
    let mut report = Report {
        schema: 1,
        command: String::new(),
        result: "ok",
        error: None,
        target: None,
        hash: None,
        bytes: BTreeMap::from([("transferred", 0), ("resumed_from", 0)]),
        activated: false,
        authorization: None,
        timings_ms: ["tuf_initial", "download", "verify", "tuf_recheck", "activate", "total"]
            .into_iter()
            .map(|name| (name, 0.0))
            .collect(),
    };

    // Al cancelar se suelta el futuro: los guardas limpian el parcial.
    let outcome = tokio::select! {
        biased;
        _ = cancelled() => Err(Failure::new("cancelled", "cancelled")),
        result = execute(&args, &mut report) => result,
    };

    let mut code = 0;
    if let Err(failure) = outcome {
        code = exit_code(failure.code);
        report.result = "error";
        report.error = Some(json!({ "code": failure.code, "message": failure.message }));
    }
    report.timings_ms.insert("total", started.elapsed().as_secs_f64() * 1000.0);
    println!("{}", serde_json::to_string(&report).expect("serializable report"));
    ExitCode::from(code)
}
