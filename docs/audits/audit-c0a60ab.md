# Quinta auditoría, de `c0a60ab` (24-12-2026)

> Histórico: recoge lo que se sabía en su momento. El estado vigente está en [`PROJECT_TRUTH.md`](../../PROJECT_TRUTH.md) 3.8.

El informe completo no está en el repositorio; esto recoge lo que se comunicó de él.

Sin defectos altos nuevos. El hallazgo 17 quedó resuelto y el escenario `exit` detecta el defecto 1. Dos hallazgos medios (21 y 22) y uno bajo (23).

## Hallazgos y correcciones en `fix/audit-c0a60ab`

| Hallazgo | Resultado |
|---|---|
| 21. Regresión: al recargar, `index.html` esperaba detrás de las 8 cargas de la página anterior (9,7 s; con cargas sin fin, 503 y sin página) | El tope es por página: generación nueva al empezar una navegación y al caer el proceso web |
| 22. En 2.52.6, `exit-user` salía limpio sin `System.exit(0)` (10 de 10) porque la demo emitía `welcome` justo antes de cerrar | No emite en ese escenario. `exit-control.sh` comprueba en la CI que ambos escenarios fallan sin la llamada |
| 23. Con 80 cargas de 4 s, 16 recibían 503 aunque la cola avanzaba | El plazo de 30 s se cuenta desde la última liberación de un hueco |

## Estado de hallazgos anteriores

| Hallazgo | Estado |
|---|---|
| 1. Aborto al salir | Sigue mitigado con `System.exit(0)`; sin resolver en el adaptador |
| 17. Caída antes de la primera página | Resuelto |
| 18. 500 con muchas cargas a la vez | Resuelto; 60 de 60 con el tope por página |
| 19. Pruebas de salida que no fallaban | `exit` resuelto en el anterior; `exit-user`, en este (22) |
| 20. Cierre por segunda caída indistinguible | Documentado; aplazado a la v0.2 |

## Cómo se detecta el cambio de página

- `load-changed` con `WEBKIT_LOAD_STARTED`, solo del marco principal. Trazado en 2.54.3: llega antes que la petición `erid://` de `index.html` en la primera carga, en la recarga, tras una caída y en la caída temprana. `fetch`, el hash, `pushState`, `history.back()` y un `window.stop()` en la misma vuelta no la disparan.
- `web-process-terminated` también abre generación, antes de recargar.
- `WebKitURISchemeRequest.h` de 2.54.3 solo tiene consultas y `finish*`: no hay forma de saber que la página canceló una petición.

## Verificación

En NixOS con WebKitGTK 2.54.3, sin red:

| Ejecución | `OK` | `FALLO` |
|---|---|---|
| `run-tests.sh` con `sh` | 1258 (591 JVM, 547 Native Image, 120 unitarias) | 0 |
| `run-tests.sh` con `dash` | 1258 (mismo reparto) | 0 |
| `mvn -o test` | 120 | 0 |
| `exit-control.sh` | `exit` y `exit-user` fallan 8 de 8 sin `System.exit(0)` | |

| Página nueva con 8 cargas en curso | JVM | Native Image | Sin rotación (JVM) |
|---|---|---|---|
| Recarga, cargas de 10 s | 31–32 ms | 26–32 ms | 10076 ms |
| Recarga, cargas atascadas | 26–27 ms | 16–23 ms | no carga |
| Caída del proceso web, atascadas | 341–345 ms | 333–335 ms | no carga |

- `echo` con un asset lento: 1–4 ms; dos en paralelo: 1003–1004 ms. `System.exit`: 5,14–5,24 s. `SIGTERM`: 143 a los 5,19–5,22 s, con aviso.
- 60 assets de 8 MB con `-Xmx256m`: 60 de 60, pico de 1,4–1,5 GB.
- `exit-user` sin la mitigación también falla en 2.54.3: antes se creía que allí el cierre por el usuario no abortaba, y era el mensaje `welcome`.

**Sin probar:** Ubuntu 24.04 y la CI, incluido el paso de control negativo y el orden de las señales en 2.52.6; el escenario de 80 cargas de 4 s de principio a fin (el plazo se prueba en unitarias con reloj simulado); peticiones canceladas en la misma página.
