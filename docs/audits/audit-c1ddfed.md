# Tercera auditoría, de `c1ddfed` (24-12-2026)

> Histórico: recoge lo que se sabía en su momento. El estado vigente está en [`PROJECT_TRUTH.md`](../../PROJECT_TRUTH.md) 3.8.

El informe completo no está en el repositorio; esto recoge lo que se comunicó de él.

## Cubierto antes de `fix/audit-c1ddfed`

- Cierre por el usuario en el modo de autoprueba `return`: variante `return-user`, PR #3 (`2837b7d`).
- Defecto 5 de la primera auditoría: PR #4 (`7f58add`).
- Resultados de Ubuntu y CI en `PROJECT_TRUTH.md`: PR #3 y #4.

**Defecto 5, corregido** (24-12-2026, `feat/async-asset-loader`, PR #4):

- `AssetLoader` y `Asset.Body` corren en un hilo virtual por petición. El adaptador guarda su propia referencia al `WebKitURISchemeRequest` (`g_object_ref`), vuelve al hilo de GTK para responder y la suelta (`g_object_unref`). Con la ventana cerrándose, descarta la respuesta.
- **Cambia el contrato:** `AssetLoader` se llama en paralelo y debe ser seguro entre hilos. Erid no interrumpe las cargas ni las espera al cerrar.
- `echo` con un asset de 1 s cargando, en NixOS: 902–904 ms antes, 1–3 ms después (JVM y nativo).
- En Ubuntu 24.04 con 2.52.6, sobre `900402b` (antes de rebasar): JVM 607 `OK`; Native Image 1068 `OK`; `echo` en 1–3 ms.
- Junto con `return-user`, en NixOS con 2.54.3: 1222 `OK` y 0 fallos.
- **Límites:** no hay tope de cargas simultáneas y cada cuerpo se lee entero en memoria.

CI de `main` sobre `7f58add` (run `51655366635`): JVM 684 `OK`, Native Image 1222 `OK`, 0 `FALLO`.

## Hallazgos corregidos en `fix/audit-c1ddfed`

| Hallazgo | Resultado |
|---|---|
| 12. La caída de `WebKitWebProcess` dejaba la ventana inservible y sin aviso | Se recarga una vez; si vuelve a caer antes de 30 s, se cierra. Sin API nueva ([diseño](../design/webview-api.md#caída-del-proceso-web)) |
| 13. Con `SIGTERM` y comandos en curso no aparecía el aviso (6 de 6 según la auditoría) | El gancho espera 1 s más que `run()` y el aviso va a `stderr`. Reproducido antes (0 de 6 avisos) y corregido (6 de 6) |
| 14. `Asset.length` no se leía | Eliminado de la API |
| 15. `mvn test` no ejecutaba las unitarias | Se lanzan en la fase `test` con `exec-maven-plugin` 3.8.0 |
| 16. `PROJECT_TRUTH.md` desfasado | Histórico de auditorías movido a `docs/audits/` |

Según la auditoría, con `SIGTERM` se esperó un guardado de 1,5 s, se cortó uno de 20 s a los 5 s y el proceso salió con 143.

## Verificación

En NixOS con WebKitGTK 2.54.3, sin red:

| Ejecución | `OK` | `FALLO` |
|---|---|---|
| `run-tests.sh` con `sh` | 1230 (583 JVM, 540 Native Image, 107 unitarias) | 0 |
| `run-tests.sh` con `dash` | 1230 (mismo reparto) | 0 |
| `run-tests.sh --jvm` | 690 | 0 |
| `run-tests.sh --unit` y `mvn -o test` | 107 | 0 |

- Salida con `System.exit`: 5,10–5,19 s. Con `SIGTERM` y un comando de 20 s: 143 a los 5,17–5,18 s, con aviso.
- Caída del proceso web en JVM y nativo: recarga, cierre a la segunda, sin `CRITICAL` con dos assets en vuelo.

En Ubuntu 24.04 con WebKitGTK 2.52.6, sobre `1770fb9` (PR #5), sin fallos:

| Ejecución | JVM | Native Image |
|---|---|---|
| PR (run `51664979068`) | 690 `OK`, 107 unitarias, 3 min 57 s | omitido en los PR |
| `workflow_dispatch` (run `51664976671`) | 690 `OK`, 3 min 38 s | 1230 `OK`, 12 min 15 s |

- Caída del proceso web en JVM y nativo: recarga, cierre a la segunda y sin `CRITICAL` con assets en vuelo.
- `SIGTERM` con un comando largo: 143 a los 5,03 s, con aviso. `System.exit`: 5,02–5,04 s. `echo`: 1–3 ms.
- **A vigilar:** el job nativo tardó 12 min 15 s (antes unos 7). Hubo pausas de `apt` de 103 y 34 s y la compilación nativa tardó 73 s en vez de 49 s; no explica toda la diferencia.
- Esas ejecuciones no probaron `mvn test`: `run-tests.sh` omite la fase `test`. Después se añadió un paso al job `jvm`.

**Sin probar:** caída del proceso web con la ventana ya cerrándose o en modo desarrollo; la recarga pasados 30 s con un proceso real (la política está en las unitarias).
