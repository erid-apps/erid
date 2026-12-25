# Segunda auditoría, de `901d6a6` (24-12-2026)

> Histórico: recoge lo que se sabía en su momento. El estado vigente está en [`PROJECT_TRUTH.md`](../../PROJECT_TRUTH.md) 3.8.

Según la auditoría, 5 de los 7 defectos originales quedaron corregidos, el 1 está mitigado y no hay defectos altos nuevos; el 5 sigue como límite documentado. Correcciones en `fix/audit-901d6a6`:

| Hallazgo | Resultado en `fix/audit-901d6a6` |
|---|---|
| 8. La documentación limitaba el aborto al salir a `close()` | Corregida: con 2.52.6 también falla al cerrar el usuario (ver defecto 1) |
| 9. `System.exit` desde `onReady` u `onCloseRequested` tardaba ~10 s | ~5 s. Medido antes (10,1 s) y después (5,1 s) en JVM y nativo; desde un comando, 5,2 s |
| 10. Un comando sin fin retrasaba siempre el cierre | `Window.isClosed()`, `true` desde que comienza el cierre; no se interrumpen hilos |
| Sin pruebas unitarias sin ventana | 103 comprobaciones de `Json`, `ContentSecurity`, `AppId` y rutas de `erid://`, sin dependencias nuevas; `run-tests.sh --unit` |

- De los hallazgos 8 a 10, uno es de severidad media y dos bajas.
- **Hallazgo 11, recomendación:** el job `native` no corre en los PR (~5 min); conviene lanzar `workflow_dispatch` antes de fusionar cambios en FFM o en la metadata de GraalVM.
- `framework/run-tests.sh` en NixOS con WebKitGTK 2.54.3: 1032 líneas `OK` y 0 fallos (`sh` y `dash`); con `--jvm`, 589 y 0.
- En Ubuntu 24.04 con WebKitGTK 2.52.6, sobre `c1ddfed`, sin fallos en ningún job:

| Ejecución | JVM | Native Image |
|---|---|---|
| PR #2 (run `51635644239`) | 589 `OK`, 103 unitarias, 2 min 58 s | omitido en los PR |
| `workflow_dispatch` (run `51635641264`) | 589 `OK`, 3 min 18 s | 1032 `OK`, 6 min 0 s |
| CI de `main` (run `51638116185`) | 589 `OK`, 2 min 39 s | 1032 `OK`, 6 min 20 s |

- En las dos primeras ejecuciones, con 2.52.6, la salida con `System.exit` desde `onReady`, `onCloseRequested` y un comando tardó entre 5,01 y 5,04 s (JVM y nativo), e `isClosed()` terminó el comando en bucle en 17–19 ms.
- El modo `return-user`, añadido después, comprueba que tras el cierre por el usuario y con `System.exit(0)` el proceso sale limpio; `return` sigue cubriendo `close()`. En NixOS con 2.54.3: 1180 `OK` y 0 fallos (`sh` y `dash`).
- **Sin probar:** `SIGTERM` con un comando en curso; que `return-user` falle si se quita `System.exit(0)` (con 2.54.3 el cierre por el usuario no aborta y el control requiere 2.52.6). **Corrección de la quinta auditoría:** con 2.54.3 sí aborta; lo ocultaba un `emit` previo al cierre.
