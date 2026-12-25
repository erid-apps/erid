# Auditoría de `4608ca8` (24-12-2026)

> Histórico: recoge lo que se sabía en su momento. El estado vigente está en [`PROJECT_TRUTH.md`](../../PROJECT_TRUTH.md) 3.8.

Hecha en Ubuntu 24.04 + WebKitGTK 2.52.6 + Xvfb. Correcciones en `fix/audit-4608ca8`, probadas en NixOS + WebKitGTK 2.54.3.

| Defecto | Corrección |
|---|---|
| 1. `SIGABRT` al salir sin `System.exit` | Mitigación provisional (ver abajo) |
| 2. El cierre no esperaba a los comandos en curso | Se esperan hasta 5 s; si vence el plazo, se registra un aviso |
| 3. Peticiones `erid://` sin respuesta (Error, `\|`, `%`, ruta muy larga, `contentType` nulo) | Cualquier fallo responde 500; la ruta se extrae sin `java.net.URI` y se valida con un bucle. Las rutas con `\|` o `%` dan 404; sin `contentType`, `application/octet-stream` |
| 4. `setTitle(null)` terminaba el proceso | Lanza en quien llama; las tareas del hilo de la interfaz no propagan excepciones |
| 5. `AssetLoader` corre en el hilo de la interfaz | Solo documentado entonces; corregido después (ver abajo) |
| 6. Trazas de Java visibles desde JavaScript | El binding no lanza; `CommandException` exige un código |
| 7. `invoke` colgado y manejadores sin aislar en el SDK | La promesa se rechaza; cada manejador va aparte |

- **Defecto 1:** el aborto depende, según lo observado, de la versión de WebKitGTK. `WebKit::WebsiteDataStore` se destruye desde los manejadores de `exit`. La aplicación llama a `System.exit(0)` tras `Erid.run`; queda en la aplicación y no en el adaptador (**decisión aprobada**).
  - WebKitGTK 2.54.3 (NixOS), sin `System.exit(0)`: cerrando con `close()`, 8 de 8 abortos en JVM; con cierre por el usuario, 0 de 8 en JVM; en Native Image, 0 de 8 en cada caso. **Corrección de la quinta auditoría:** el 0 de 8 del cierre por el usuario se debía al `emit("welcome")` previo; sin él, 8 de 8 abortos en JVM.
  - WebKitGTK 2.52.6 (Ubuntu 24.04, segunda auditoría), sin `System.exit(0)`: **también falla al cerrar el usuario** (10 abortos y 2 cuelgues en 12 intentos). En total, 0 de 24 salidas limpias sin la llamada y 24 de 24 con ella. **Precisión de la cuarta auditoría:** el aborto es muy frecuente pero intermitente, no seguro; en ella salió limpia 1 de 8.
- **La mitigación es frágil:** atender al bucle de GTK después de cerrar hace que aborte incluso con `System.exit`. El adaptador solo vacía la cola hacia el compositor mientras espera.
- `framework/run-tests.sh`: 747 líneas `OK`, 0 fallos.
- Quedaban sin probar `System.exit` dentro de un comando, `SIGTERM` con un comando en curso y la repetición de la auditoría en Ubuntu (ver la segunda auditoría).
