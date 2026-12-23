# Revisión independiente de solo lectura (23-12-2026)

La hizo otro agente de IA (modelo `sonnet`), sin el contexto de la implementación. **No es una auditoría externa.**
No compiló, ejecutó ni modificó nada. Aquí «confirmado» significa por lectura; la última columna indica qué se reprodujo después con pruebas.
No leyó `results/`, `harness/`, dependencias transitivas, la criptografía de las bibliotecas ni el interior de `reqwest` y `net/http`.

| Id | Severidad | Origen | Hallazgo | Reproducido |
|---|---|---|---|---|
| H1 | Alta | Integración (Go) y SPEC | El `root.json` guardado sustituye a `--root`; rotar la raíz fijada no afecta a un estado existente | Sí |
| M1 | Media | Biblioteca (Rust) | Tras un refresh interrumpido se pierde el piso anti-rollback de snapshot/targets | Sí |
| B1 | Baja | SPEC e integración | El contenido no se vuelve a hashear entre la verificación y la publicación; requiere escribir en `partial/` o `store/` | No |
| B2 | Baja | SPEC | `active` no se serializa entre artefactos distintos: puede ganar una autorización más antigua | No |
| B3 | Baja | SPEC e integración | La espera de `metadata.lock` y la descarga no tienen plazo total | La espera del lock, sí |
| B4 | Baja | Integración | Go y Rust tratan distinto los hashes desconocidos en los pines de metadata | Parcial |
| B5 | Baja | Integración (Go) | Algunos errores de disco se clasifican como `network` | Sí |
| B6 | Baja | Integración (Go) | Un `root.json` corrupto exige borrado manual | Sí |
| B7 | Baja | Biblioteca (Rust) | Un 403 se trata como fin de la cadena de roots | Sí (Etapa 4) |
| B8 | Baja | Integración (Rust) | Temporal `.tmp-<pid>` predecible, que seguiría symlinks (solo plausible) | No |

Sin hallazgos en la lectura: validación de rutas, exigencia de `sha256`, verificación del `.part`, condiciones de reanudación,
respuestas 206/200/416, redirects del target y segundo refresh antes de activar. Las pruebas encontraron después un problema
que la revisión no vio en el `.part` (symlink).
