# Bloque B: resultados de las pruebas automatizadas (23-12-2026)

Comando: `./env.sh python3 harness/run.py {b|btime|test} out/tuf-go out/tuf-rust`. Cada directorio tiene `env.json`
(versiones, sistema, hashes de binarios y fuentes), logs y observaciones. Los prototipos no se modificaron.

## Ejecuciones (todas conservadas)

| Directorio | Contenido | Nota |
|---|---|---|
| 200229Z-b | 61 pruebas | Válida; sin las 3 pruebas añadidas tras la revisión |
| 200502Z-b, 200712Z-b | 64 pruebas | Defecto del harness en la prueba de error de disco (directorio vacío): su resultado en esa prueba para Go no vale |
| 200921Z-test | Batería base, 59 | Go y Rust sin fallos |
| 201136Z-btime | 8 plazos | Defecto del harness en «refresh total» (solo 105 s de retraso): inválida para esa prueba |
| 202003Z-b, 202211Z-b | 64 pruebas | Válidas y coincidentes: Go 6 fallos, Rust 1 |
| 202421Z-btime | 8 plazos | Válida: sin fallos |

## Defectos reproducidos (sin corregir)

Atacante T1: escribe solo en `state/metadata/`. T2: escribe en todo el estado, incluidos `partial/`, `store/` y `active`.

1. **Go, raíz guardada (integración).** T1 sustituye `root.json` y sirve su repositorio. Esperado: rechazo. Observado: éxito y contenido hostil activado.
   `MetadataOnlyAttacker.test_planted_root_with_hostile_repository`. Con el repositorio legítimo, Go queda bloqueado. Rust rechaza el repositorio hostil.
2. **Rust, rollback tras refresh interrumpido (biblioteca).** Atacante con las claves de timestamp y snapshot, y control del servidor:
   sirve un timestamp nuevo sin su snapshot; en la ejecución siguiente, un snapshot que baja targets. Esperado: rechazo. Observado: activa la versión antigua.
   `ReviewFindings.test_targets_rollback_after_interrupted_refresh`. Sin la interrupción, Rust lo rechaza. Go rechaza ambos.
3. **Go, `root.json` corrupto (integración).** Vacío, truncado, no JSON o alterado. Esperado: recuperarse desde `--root`. Observado: falla en cada ejecución.
   `CacheCorruption.test_root_*`. El resto de roles se recupera en ambos; Rust también con root.
4. **Go, error de disco como red (integración).** Directorio no vacío donde va el `.part`. Esperado: `disk`/40. Observado: `network`/30.
   `ReviewFindings.test_local_file_error_is_classified_as_disk`.
5. **Ambos, symlink en `.part` (integración).** T2 enlaza el `.part` a un archivo externo y deja un sidecar válido. Observado: se añade contenido
   al archivo externo y después falla por hash. Esperado: no escribir fuera del estado. `FullStateAttacker.test_partial_replaced_by_symlink`
   es una observación: su log marca `ok` aunque registra `victim_modified: true`.

## Límites inherentes observados (ambos)

- T1 puede borrar la caché y así quitar el piso anti-rollback: se activó una versión antigua todavía vigente.
- Frente a T2 no hay garantía sobre `active`: nada lo verifica al consumirlo. `store/` alterado sí se detecta en `fetch` y se descarga de nuevo.

## Plazos

| Caso | Go | Rust |
|---|---|---|
| Conexión en descarga (acordado 10 s) | 10 s | 10 s |
| Conexión en refresh | 30 s | 30 s |
| Inactividad en descarga (30 s) | 30 s | 30 s |
| Refresh completo (120 s) | 120 s | 120 s |
| Una respuesta de metadata detenida | 120 s (plazo común) | 60 s (límite de lectura de la biblioteca) |
| Descarga lenta pero activa (36 s) | Termina | Termina |
| Espera de `metadata.lock` | Sigue a los 125 s | Sigue a los 125 s |

El timeout de conexión se provocó llenando la cola de aceptación, no con `netem`.

## Conductas que superan las pruebas o solo se registran

- SIGTERM (6 casos), HTTPS (CA propia, CA no confiable, nombre erróneo, certificado expirado, reanudación), proxy HTTP y CONNECT,
  `NO_PROXY`, credenciales de proxy ausentes de la salida, `multipart`, 206 con ETag distinto, `Content-Encoding` en el target,
  expiración de root y de rol delegado a mitad de descarga, delegación retirada: correcto en ambos.
- 206 sin ETag: ambos lo aceptan; la verificación final del hash sigue aplicando.
- Redirects en el target: rechazados. Redirects en metadata: **ambos los siguen**. No se cambió la política.
- `Content-Encoding: gzip` en metadata: Go lo descomprime; Rust falla.

## Sin probar

Almacén de certificados del sistema (se usó `SSL_CERT_FILE`), IPv6, HTTP/2, symlinks fuera de `.part`, otros errores de disco, pérdida de energía (fuera de alcance).
