# Cuarta auditoría, de `cc721e1` (24-12-2026)

> Histórico: recoge lo que se sabía en su momento. El estado vigente está en [`PROJECT_TRUTH.md`](../../PROJECT_TRUTH.md) 3.8.

El informe completo no está en el repositorio; esto recoge lo que se comunicó de él.

Sin defectos altos nuevos. Quedaron cerrados los hallazgos 5, 13, 14, 15 y 16. Tres hallazgos medios (17, 18 y 19), uno bajo (20) y una precisión sobre informes anteriores.

## Hallazgos y correcciones en `fix/audit-cc721e1`

| Hallazgo | Resultado |
|---|---|
| 17. Si el proceso web moría antes de cargar la primera página, la ventana quedaba en blanco (3 de 3) | Sin URI en la vista, se navega a la página inicial. Reproducido antes en modo normal y de desarrollo |
| 18. Regresión desde `c1ddfed`: 60 assets de 8 MB a la vez con 256 MB de heap daban 30 errores 500 | Tope interno de 8 cargas, con 503 tras 30 s sin hueco |
| 19. `return` y `return-user` no detectaban el defecto 1 | Escenarios `exit` y `exit-user`, sin cargas pendientes |
| 20. Tras la segunda caída `Erid.run` retorna sin consultar `onCloseRequested` ni distinguir el cierre | Documentado; aplazado a la v0.2 |
| Precisión: «0 de 24 salidas limpias» en 2.52.6 | El aborto es intermitente: 1 de 8 salió limpia |

## Mediciones en NixOS, WebKitGTK 2.54.3

- 60 assets de 8 MB, `-Xmx256m`, JVM: **sin tope** 29–30 de 60, unos 30 `OutOfMemoryError`, pico de 1,1 GB; **con tope** 60 de 60 en tres ejecuciones, pico de 1,5–1,6 GB (`VmHWM` del proceso principal).
- El tope acota los cuerpos en el heap de Java. La memoria del proceso sube porque ahora se entregan las 60 respuestas y WebKit guarda una copia nativa de cada una hasta leerla.
- `exit` sin `System.exit(0)`: 10 de 10 abortos; con él, 10 de 10 limpias. `exit-user`: limpio en los dos casos con 2.54.3.
- En `exit`, `close()` tiene que llegar desde otro hilo: llamado dentro de `onReady` no abortaba.

## Verificación

En NixOS con WebKitGTK 2.54.3, sin red:

| Ejecución | `OK` | `FALLO` |
|---|---|---|
| `run-tests.sh` con `sh` | 1239 (588 JVM, 544 Native Image, 107 unitarias) | 0 |
| `run-tests.sh` con `dash` | 1239 (mismo reparto) | 0 |
| `mvn -o test` | 107 | 0 |

- `echo` con un asset lento: 1–3 ms; dos en paralelo: 1002–1003 ms. `System.exit`: 5,12–5,20 s. `SIGTERM`: 143 a los 5,13–5,19 s, con aviso.
- 60 assets en Native Image con `-Xmx256m`: 60 de 60, pico de 1,4–1,5 GB.

En Ubuntu 24.04 con WebKitGTK 2.52.6, sobre `7bf19ed` (PR #6), sin fallos:

| Ejecución | `run-tests.sh` | `mvn -B test` | Native Image |
|---|---|---|---|
| PR (run `51678414974`) | 695 `OK`, 4 min 27 s | 107 `OK` | omitido en los PR |
| `workflow_dispatch` (run `51678412569`) | 695 `OK`, 4 min 22 s | 107 `OK` | 1239 `OK`, 8 min 51 s |

- #17: la página se vuelve a cargar en modo normal y de desarrollo, y en Native Image.
- #18: 60 de 60 en JVM y nativo, con un pico del proceso principal de ~1,5–1,6 GB.
- `exit` y `exit-user` con `System.exit(0)`: 8 de 8 salidas limpias en JVM y 2 de 2 en nativo.
- `echo` 1–4 ms, `System.exit` ~5,0 s y `SIGTERM` 143 con aviso.
- El job nativo pasó de 7 min 39 s a 8 min 51 s. Coincide con los escenarios nuevos y no parece una regresión, aunque no se ha medido cuánto aporta cada uno: comprobarlo en la ejecución de `main`.

**Sin probar:** el control negativo con `ERID_SKIP_EXIT` en 2.52.6, así que `exit` y `exit-user` no se han visto fallar allí; la caída antes de la primera página en modo desarrollo con Vite (se probó con un servidor local de la demo).
