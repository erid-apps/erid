# Correcciones de los defectos 1, 3, 4 y 5 (23-12-2026)

Comando: `POC_RESULTS=fixes ./env.sh python3 harness/run.py {test|b|btime|fix} out/tuf-go out/tuf-rust`.
Go 1.27.5, rustc 1.95.0; `env.json` de cada directorio registra sistema y hashes de fuentes y binarios.
Binarios finales: tuf-go `dd191b45…`, tuf-rust `ba01a0e6…`.

## Cambios

| Defecto | Cambio | Archivos |
|---|---|---|
| 1 y 4 (Go) | El ancla es siempre `--root`; `metadata/root.json` ya no se lee. Las rotaciones se guardan en `metadata/root_history/` y se verifican en cadena en cada ejecución | `go/root.go` (nuevo), `go/trust.go` |
| 3 (ambos) | `partial/` se abre con `O_NOFOLLOW` y se usa a través de su descriptor (`/proc/self/fd`); los archivos se abren sin seguir enlaces y se comprueba lo abierto; desde cero se crea con `O_EXCL`; el temporal de Rust también | `go/{state,download}.go`, `rust/src/{state,download}.rs` |
| 5 (Go) | Un `errno` ajeno a una operación de red se informa como `disk`; el parcial solo se descarta si no existe o no es un archivo válido (también en Rust) | `go/{main,download}.go`, `rust/src/download.rs` |

`SPEC.md` no cambia; no fija la precedencia entre la raíz fijada y la caché, ni menciona `root_history/`.
En Linux ambos dependen ahora de `/proc`; Rust declara los flags de `open(2)` solo para x86_64 (no compila en otra arquitectura).

## Resultados con los binarios finales

| Batería | Go | Rust |
|---|---|---|
| Base (59) | 59 | 59 |
| Bloque B (64, dos veces) | 64 | 63: defecto 2, sin corregir |
| Plazos (8) | 8 | 8 |
| Propiedades (`test_fixes.py`, 28, tres veces) | 28 | 28 |

«28 de 28» incluye una prueba que solo registra: la carrera con enlaces duros al reanudar.

## Ejecuciones con fallos, conservadas

| Directorio | Qué pasó |
|---|---|
| 203757Z-fix | Errores de las pruebas: limpieza tras borrar el temporal y expectativa de rechazo en una descarga nueva |
| 203855Z-fix | Fallo real: los enlaces duros burlaban la comprobación en descargas nuevas. Motivó `O_EXCL` |
| 204003Z-fix | Confirmación: fallan los enlaces duros, no los symlinks |
| 204944Z-fix | La prueba de descarga nueva reanudó un parcial de la iteración anterior (Rust). Es la carrera abierta; la prueba se ajustó para aislar la ruta nueva |

## Lo que no queda protegido

- **Enlaces duros al reanudar:** entre 27 y 41 de 100 intentos modificaron el archivo externo (añadiendo datos). Un atacante que pueda plantar
  enlaces puede también plantar el sidecar y forzar la reanudación. No son enlaces simbólicos, el alcance autorizado. Cerrarlo exige no escribir
  en un archivo preexistente (copiar el parcial a uno nuevo), lo que cambia la gestión de descargas parciales.
- Symlinks en `metadata.lock`, `locks/`, `metadata/`, `store/` o el propio directorio de estado: no se han tratado ni probado.
- Borrar `root_history/` devuelve el cliente a la raíz fijada (igual en Rust): quien escribe en la caché puede forzarlo.
- Las pruebas de carrera con bucle son probabilísticas: pasar no demuestra ausencia de carreras.
- El código y las pruebas de estas correcciones no han tenido revisión independiente.
