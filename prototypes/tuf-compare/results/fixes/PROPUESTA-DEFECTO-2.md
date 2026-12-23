# Defecto 2: rollback de targets en Rust tras un refresh interrumpido

Propuesta comparativa. **No se ha implementado ni elegido ninguna alternativa.**

## Cómo ocurre (reproducido en `ReviewFindings.test_targets_rollback_after_interrupted_refresh`)

1. Estado bueno: timestamp T1, snapshot S1 (targets v2), todo en caché.
2. El atacante, con las claves de timestamp y snapshot, sirve T2 (apunta a S3) y hace fallar la descarga de S3.
   La biblioteca ya ha guardado T2 (`client.rs`, `refresh_timestamp`).
3. En la siguiente ejecución carga T2 y después S1. S1 no coincide con lo que fija T2, así que se descarta en silencio
   (`trusted.rs`, `update_snapshot_inner`; `client.rs`, `seed_lower_from_store`). Sin snapshot, tampoco carga targets.
4. El atacante sirve S3 con targets v1. No hay nada contra lo que compararlo y se acepta.

## Garantías actuales de la biblioteca

- Sí: la versión de timestamp y la versión de snapshot que fija no retroceden entre ejecuciones.
- Sí: con un refresh sin interrupción, las versiones de targets y roles delegados no retroceden.
- No: el piso de targets y delegados no sobrevive a un refresh que guardó un timestamp nuevo sin su snapshot.

**Origen: limitación de la biblioteca, no de nuestra integración.** Usamos `with_store` como está previsto y su documentación
promete protección entre ejecuciones. `go-tuf`, en la misma secuencia, conserva el snapshot antiguo como piso y rechaza.
No se ha contrastado con la especificación TUF texto a texto. 0.18.0 es la última versión publicada (índice de crates.io, 23-12-2026).

## Alternativas

### A. Almacén transaccional (implementar `MetadataStore`)
Retiene las escrituras y las confirma juntas solo si el refresh termina bien.
- Persistencia: T2 no se guarda si falla S3; la caché conserva el par T1+S1.
- Seguridad: cierra el caso reproducido. Pierde el piso de timestamp de un refresh fallido (se podría servir después un timestamp intermedio anterior a T2).
- Complejidad y recuperación: media. Confirmar tres archivos exige un directorio de generación y un puntero renombrado; con `rename` sueltos, un SIGKILL deja el mismo hueco. Las rotaciones de root deben seguir guardándose al momento.
- Mantenimiento: depende de en qué orden y con qué nombres escribe la biblioteca, que no es contrato de su API.

### B. Piso propio de versiones
Tras cada refresh correcto se guarda `snapshot.meta` (versiones) en un archivo nuestro y se comprueba en el siguiente.
- Persistencia: timestamp y snapshot de la biblioteca quedan como hoy.
- Seguridad: cierra el caso y cubre delegados. Solo ve refreshes completos. Quien borre el archivo quita el piso, igual que hoy con la caché.
- Riesgo principal: tras una rotación legítima de claves el piso debe reiniciarse; hacerlo mal bloquea al cliente o abre un rollback.
- Complejidad: baja en código, alta en semántica: reimplementa una regla de TUF, contra el criterio de no hacerlo por nuestra cuenta.

### C. Copia verificada del último snapshot bueno
Tras un refresh correcto se guarda el `snapshot.json` firmado; antes de autorizar se verifica su firma contra la raíz actual y se comparan versiones.
- Persistencia: un archivo adicional, escrito de forma atómica. No sirve comparar con la caché de la biblioteca: esta ya la sobrescribe durante el refresh atacado.
- Seguridad: como B, pero la rotación de claves invalida sola la copia (la firma deja de verificar) y una copia falsificada sin claves se ignora.
- Complejidad: media-baja, con API pública (`from_slice`, `verify_threshold`). También reimplementa la comparación de versiones.

### D. Parche local de la biblioteca (`[patch.crates-io]`)
Cargar el snapshot antiguo como piso sin exigir el pin del timestamp nuevo.
- Persistencia: sin cambios de formato.
- Seguridad: corrige la causa. Un error en el parche afecta a la verificación central.
- Mantenimiento: alto; bifurcación que rehacer en cada versión. Deja de compararse la biblioteca publicada.

### E. Proponer la corrección a sus autores
La mejor a largo plazo, con plazo incierto. Requiere tu autorización; no he contactado con nadie.

### F. Documentar la limitación
Sin código. Exige las claves en línea de timestamp y snapshot, que es precisamente el compromiso que la protección contra rollback pretende acotar.

## Pruebas para validar A–D

- El caso reproducido y su variante con un rol delegado y con un rol retirado del snapshot.
- Interrupción en cada punto (timeout, 404, SIGKILL entre escrituras, disco lleno) y ejecución posterior.
- Rotación de claves de timestamp y snapshot con versiones reiniciadas: el cliente debe aceptarla.
- Estado propio borrado, truncado, alterado, o firmado por otras claves: ni bloqueo permanente ni aceptación.
- Actualización normal y repetida; dos procesos a la vez.
- Solo A: repetir tras un cambio de versión de la biblioteca. Solo D: la batería de la propia biblioteca.

## Orden en que yo las evaluaría (no es una decisión)

C como mitigación y E para retirarla después. Antes de C habría que aceptar explícitamente que la integración repite una comprobación de TUF.
