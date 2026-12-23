//! Locks, sidecar, parcial y puntero activo.

use std::fs::{File, Metadata, OpenOptions, TryLockError};
use std::io::{Read, Write};
use std::os::fd::AsRawFd;
use std::os::unix::fs::{MetadataExt, OpenOptionsExt};
use std::path::{Path, PathBuf};
use std::time::Duration;

use serde::{Deserialize, Serialize};

use crate::{App, Failure, Result};

pub const SIDECAR_SCHEMA: u32 = 1;

// Valores de open(2) en Linux x86_64; evitan añadir la dependencia libc.
#[cfg(not(all(target_os = "linux", target_arch = "x86_64")))]
compile_error!("el prototipo solo define los flags de open(2) para Linux x86_64");
const O_NOFOLLOW: i32 = 0o400000;
const O_DIRECTORY: i32 = 0o200000;
const O_NONBLOCK: i32 = 0o4000;

/// Fija un directorio sin seguir enlaces. Las rutas que cuelgan de la devuelta
/// se resuelven contra ese descriptor, aunque luego se cambie el nombre.
pub fn open_dir(path: &Path) -> Result<(File, PathBuf)> {
    let dir = OpenOptions::new().read(true).custom_flags(O_DIRECTORY | O_NOFOLLOW).open(path)?;
    let through = PathBuf::from(format!("/proc/self/fd/{}", dir.as_raw_fd()));
    Ok((dir, through))
}

/// Archivo regular con un único nombre.
pub fn single_file(metadata: &Metadata) -> bool {
    metadata.is_file() && metadata.nlink() == 1
}

/// Abre sin seguir enlaces y comprueba lo abierto, no el nombre.
pub fn open_regular(path: &Path, options: &mut OpenOptions) -> Result<File> {
    let file = options.mode(0o600).custom_flags(O_NOFOLLOW | O_NONBLOCK).open(path)?;
    if !single_file(&file.metadata()?) {
        return Err(Failure::new(
            "disk",
            format!("{} is not a regular file with a single link", path.display()),
        ));
    }
    Ok(file)
}

/// Estado operativo no confiable: nunca decide el hash esperado.
#[derive(Serialize, Deserialize)]
pub struct Sidecar {
    pub schema: u32,
    pub repo: String,
    pub path: String,
    pub sha256: String,
    pub length: u64,
    pub etag: String,
}

pub fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|byte| format!("{byte:02x}")).collect()
}

pub fn strong_etag(etag: &str) -> bool {
    etag.len() >= 2 && etag.starts_with('"') && etag.ends_with('"')
}

/// Lock del sistema operativo; se libera al soltar el archivo.
pub struct FileLock(#[allow(dead_code)] File);

impl FileLock {
    fn open(path: &Path) -> Result<File> {
        Ok(OpenOptions::new().create(true).truncate(false).read(true).write(true).open(path)?)
    }

    pub fn try_new(path: &Path) -> Result<Self> {
        let file = Self::open(path)?;
        match file.try_lock() {
            Ok(()) => Ok(Self(file)),
            Err(TryLockError::WouldBlock) => Err(Failure::new(
                "locked",
                format!("another operation holds {}", path.display()),
            )),
            Err(TryLockError::Error(error)) => Err(error.into()),
        }
    }

    /// Espera sin bloquear el hilo, para poder cancelar.
    pub async fn wait(path: &Path) -> Result<Self> {
        loop {
            match Self::try_new(path) {
                Err(failure) if failure.code == "locked" => {
                    tokio::time::sleep(Duration::from_millis(20)).await;
                }
                other => return other,
            }
        }
    }
}

/// El .part de un artefacto. Sin ETag fuerte no sobrevive a un fallo.
pub struct Partial {
    pub file: PathBuf,
    pub meta: PathBuf,
    pub etag: String,
    pub keep: bool,
}

impl Partial {
    pub fn discard(&mut self) -> Result<()> {
        self.etag.clear();
        remove(&self.file)?;
        remove(&self.meta)
    }
}

impl Drop for Partial {
    fn drop(&mut self) {
        if !self.keep && !strong_etag(&self.etag) {
            let _ = self.discard();
        }
    }
}

pub fn remove(path: &Path) -> Result<()> {
    match std::fs::remove_file(path) {
        Err(error) if error.kind() != std::io::ErrorKind::NotFound => Err(error.into()),
        _ => Ok(()),
    }
}

pub fn read_sidecar(path: &Path) -> Option<Sidecar> {
    let file = open_regular(path, OpenOptions::new().read(true)).ok()?;
    let mut bytes = Vec::new();
    file.take(1 << 20).read_to_end(&mut bytes).ok()?;
    let sidecar: Sidecar = serde_json::from_slice(&bytes).ok()?;
    (sidecar.schema == SIDECAR_SCHEMA).then_some(sidecar)
}

/// Temporal del mismo directorio; se elimina si no llega a renombrarse.
pub struct Temporary {
    path: PathBuf,
}

impl Temporary {
    pub fn write(target: &Path, bytes: &[u8]) -> Result<Self> {
        let path = target.with_file_name(format!(".tmp-{}", std::process::id()));
        // El nombre es predecible: se quita lo que hubiera y se exige crearlo.
        remove(&path)?;
        let mut file = OpenOptions::new().write(true).create_new(true).open(&path)?;
        let temporary = Self { path };
        file.write_all(bytes)?;
        Ok(temporary)
    }

    pub fn rename(self, target: &Path) -> Result<()> {
        Ok(std::fs::rename(&self.path, target)?)
    }
}

impl Drop for Temporary {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.path);
    }
}

pub async fn activate(app: &App, sha256: &str) -> Result<()> {
    let active = app.path("active");
    let temporary = Temporary::write(&active, format!("{sha256}\n").as_bytes())?;
    app.pause("before_active_rename").await?;
    temporary.rename(&active)
}
