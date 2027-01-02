# ADR 0003: Permisos acotados en `v0.1.0-alpha.3`

- **Fecha:** 30 de diciembre de 2026
- **Estado:** Aceptado; implementado (PR 2: nombres, parser, errores y logs; PR 3: permisos de WebKit y URI principal; PR 4: capacidades y lectura del portapapeles)
- **Contexto:** [`webview-api.md`](../design/webview-api.md), [`csp-and-dev-mode.md`](../design/csp-and-dev-mode.md), [ADR 0002](0002-avaje-webview-adoption-and-upstream-strategy.md), `framework/` en `87de439`

Este ADR describe la política y cómo se entregó (ver «Entrega»). `alpha.3` incluye hasta el PR 3.

## Contexto

- Solo se puede invocar lo registrado con `Builder.command(...)`. Con una ventana y un origen, una segunda lista de comandos permitidos repetiría ese registro.
- `avaje-webview` 1.0-RC1 entrega al host solo el texto del mensaje, sin origen ni marco. La señal `script-message-received` de WebKitGTK 6.0 tampoco los publica, aunque WebKit los recibe internamente (leído en su rama `main`, no en 2.52.6 ni 2.54.3). `1.0-RC2` no cambia esto (leído en sus fuentes el 30-12-2026).
- El manejador nativo es alcanzable desde un marco. Hoy los marcos ajenos se frenan con `frame-src 'none'` y el bloqueo de navegación.
- El constructor público de `Application` no valida nombres, y `command("")` se acepta.
- Un comando inexistente se rechaza sin dejar rastro en el log.

## Modelo de amenaza

**Se pretende bloquear:**

- Comandos no registrados y, desde el PR 4, capacidades nativas no habilitadas.
- Solicitudes de permiso de WebKit (puntero, cámara, micrófono y demás).
- Mensajes mal formados.
- Invocaciones, respuestas y eventos cuando el documento principal no es del origen de la aplicación (defensa adicional).

**No bloquea:**

- Un XSS o una dependencia npm comprometida dentro del origen de la aplicación: puede usar todo comando registrado y toda capacidad habilitada.
- Argumentos maliciosos: validarlos es tarea de cada comando.
- Abuso por volumen de llamadas, mensajes o líneas de log.
- Un proceso web comprometido.
- La identidad del marco emisor: Erid no la conoce.

## Decisiones

### 1. Alcance

En `alpha.3`: validación y parser estrictos, reserva del prefijo `erid:`, contrato de errores y logs, solicitudes de permiso de WebKit denegadas y comprobación de la URI principal.

La API de capacidades (`Permissions`, `Capability` y `Builder.permissions(...)`) llega en el PR 4, en `alpha.4`, con la primera capacidad real: `alpha.3` no publica una API vacía.

Fuera de `v0.1`: ACL por varias ventanas o varios orígenes, grupos, comodines y permisos para diálogos, ficheros o red. La red sigue gobernada por `ContentSecurity`.

### 2. Registrar es conceder

`Builder.command(nombre, comando)` concede ese comando. No hay `allow("comando")`, comodines ni grupos.

### 3. Política: API Java inmutable (PR 4)

Como `ContentSecurity`: sin reflexión, sin archivos externos y sin metadata adicional de Native Image.

```java
Application.builder("dev.erid.demo")
    .command("greet", call -> "\"Hola\"")          // registrar = conceder
    .permissions(Permissions.none()                 // valor por defecto
        .allow(Capability.CLIPBOARD_READ))
    .build();
```

`Permissions`, `Capability` y `Builder.permissions(...)` no existen antes del PR 4. Cada capacidad se publica junto con su implementación: ninguna versión ofrece una constante sin efecto.

Alternativas descartadas: un archivo declarativo en recursos (más fácil de auditar, pero pide un parser, registrar el recurso en la imagen y detecta los errores al arrancar) y un híbrido (dos fuentes de verdad y reglas de precedencia).

### 4. Marcos

Se mantiene `frame-src 'none'` y el bloqueo de navegación, con pruebas explícitas de `iframe` `about:blank`, `srcdoc`, mismo origen y `window.open` o ventanas nuevas. No se implementa un secreto por carga ni una *web process extension* salvo que esas pruebas muestren un marco que ejecute código y alcance `__eridPost` o el manejador nativo `__webview__`.

Las pruebas deben distinguir «el marco no se crea o no ejecuta nada» de «la prueba no llegó a intentarlo».

**Resultado (PR 3, NixOS, `Xvfb`):** el marco del mismo origen lo bloquea `frame-src`, `window.open` llega a Erid y se bloquea, y `srcdoc` no ejecuta nada. Un `about:blank` vacío sí se crea y el padre alcanza su manejador `__webview__`; no cambia nada, porque el padre ya puede usar el puente. No se observó ningún marco que ejecute código propio. En `devServer` no hay CSP de Erid: un marco del mismo origen puede llamar.

### 5. URI principal

Antes de despachar un mensaje, y antes de evaluar una respuesta o un evento, Erid lee `webkit_web_view_get_uri` y compara el **origen exacto** (esquema, host y puerto), nunca un prefijo de la URI. El origen válido es `erid://localhost`, o el de `devServer` cuando está activo (solo JVM).

Si no hay WebView, la URI es nula o no se puede interpretar, o el origen no coincide, **falla cerrado y no evalúa JavaScript en esa página**, tampoco para informar del rechazo:

- **Mensaje entrante:** no se atiende (ni `hello`, `ready` o `invoke`) y el rechazo se registra en Java, sin el contenido. La promesa de una llamada queda sin resolver.
- **Respuesta:** se descarta y se registra. El comando ya se ejecutó: sus efectos no se deshacen.
- **Evento:** se descarta y se registra; no se vuelve a encolar.

La comprobación de salida se hace **justo antes de evaluar el JavaScript**, no al llamar a `emit`. Un evento emitido antes de `ready()`, también durante una recarga normal, sigue en la cola y se comprueba cuando se va a entregar.

**Esto no identifica el marco emisor.** La URI es la del documento principal y, durante una navegación, puede ser ya la de destino.

El WebView hace falta antes de la primera carga: lo entrega el enganche de `load-changed` de `ScriptClipboard`, lo que depende de detalles internos de Avaje (ADR 0002). Si no llega o no se puede conectar `permission-request`, se ignora todo mensaje y queda una línea en el log.

**Comparación (PR 3):** se toma `esquema://autoridad` de la URI, hasta `/`, `?` o `#`, se pasan a minúsculas las letras ASCII y se exige igualdad. Se rechazan autoridad vacía, `@`, `\`, espacios, controles y cualquier carácter no ASCII. No se interpreta la URI entera.

**Excepción: la respuesta propia de Avaje (31-12-2026).** Al volver cualquier binding, Avaje evalúa `window.__webview__.onReply(id, 0, "null")` en la página, y no ofrece API para evitarlo. Ocurre también con un mensaje ignorado. Erid no evalúa nada ni despacha el comando o evento, y la promesa de `invoke` sigue sin resolverse. `id` lo elige la página y Avaje lo escapa siempre como cadena (comillas, barra, controles y todo lo no ASCII; comprobado en `1.0-RC2` con entradas hostiles): no permite inyectar código. Sustituir el binding queda como posibilidad futura.

Los bindings propios de Avaje (por ejemplo, la consola con `devTools`) no pasan por este control.

La comprobación no puede romper los escenarios `reload-slow`, `crash`, `early-crash-dev` ni el modo `devServer`.

### 6. Solicitudes de permiso de WebKit

El adaptador conecta `permission-request` antes de la primera carga y **deniega toda solicitud no concedida**, incluido el bloqueo del puntero. En `alpha.3` no hay capacidad que conceda ninguna.

Es un cambio de comportamiento: según la documentación de WebKitGTK, el bloqueo del puntero se concede hoy por defecto (sin probar).

Las pruebas deben comprobar que el manejador **se invoca** y deniega; que la función de la página falle no basta. Para demostrarlo sirve cualquier solicitud que llegue a emitirse, como el bloqueo del puntero, la geolocalización o las notificaciones, y `navigator.mediaDevices` en `devServer` si allí está disponible.

**Resultado (PR 3, `Xvfb`):** geolocalización, notificaciones y bloqueo del puntero se emiten en `erid://` y el manejador las deniega.

Cámara y micrófono quedan como **no verificados** en `erid://` mientras no exponga `navigator.mediaDevices` (sin comprobar). Lo que se observe en `devServer` o con otro permiso no lo verifica. Cada tipo de solicitud que no llegue a emitirse se anota igual, no como aprobado.

### 7. Contrato

**Nombres**, validados en `Builder` y en el constructor público de `Application`:

- Comandos de la aplicación: `[A-Za-z][A-Za-z0-9_.-]{0,63}`, sin duplicados ni nulos (ni nombre ni comando).
- El prefijo `erid:` está reservado, sin distinguir mayúsculas y comprobado antes del patrón para dar un mensaje propio. El patrón ya excluye `:`. En el puente, solo `erid:` en minúsculas se busca en la lista interna.
- Los comandos internos `erid:*` se validan contra una lista blanca interna de Erid.

**Parser:** un mensaje es un array JSON de cadenas y nada más: `["hello"]`, `["ready"]` o `["invoke", id, nombre, args]`, con esa longitud exacta.

**Errores.** La comprobación del origen (punto 5) va primero; las filas siguientes a la primera suponen un origen válido.

| Situación | Respuesta a JavaScript | Log |
|---|---|---|
| Origen principal inválido o no comprobable | ninguna: no se evalúa JavaScript | aviso |
| Nombre no registrado, incluido un `erid:*` fuera de la lista blanca | `unknown_command` | aviso |
| Capacidad `erid:*` no habilitada (desde el PR 4) | `permission_denied` | aviso |
| Mensaje mal formado cuyo principio es `"invoke", id` | `internal` | aviso o error |
| Otro mensaje mal formado | ninguna | aviso o error |
| Excepción no controlada del comando | `internal` | error con traza, solo en Java |
| `CommandException` | el código y mensaje del comando | ninguno |

- `permission_denied` solo se envía a una página de origen válido, con un mensaje fijo, sin el motivo ni detalles internos. `alpha.3` no lo emite, porque no tiene capacidades.
- Un texto que venga de la página se registra **sin saltos de línea ni caracteres de control y recortado**, también en `unknown_command`. Se aplica igualmente al nombre que se devuelve en ese mensaje.
- Cada rechazo escribe una línea: recortar no evita inundar el log. No se limita la frecuencia en `alpha.3`.

**Comprobación previa (30-12-2026):** los nombres de comando de `framework/webview-demo` (Java y TypeScript), 34 en total, cumplen el patrón. Debe repetirse en el PR 2 antes de aplicarlo.

### 8. Portapapeles (#24)

**No se reactiva `javascript-can-access-clipboard`:** daría lectura y escritura sin gesto a cualquier script de la página. La lectura será un comando propio, `erid:clipboard.readText`, leído con GDK y habilitado con `Capability.CLIPBOARD_READ`. Pasa por las mismas comprobaciones que cualquier invocación.

Requisitos del PR 4:

- **Tope de bytes aplicado durante la lectura.** `gdk_clipboard_read_text_async` entrega el texto ya entero, así que habrá que leer el flujo de `gdk_clipboard_read_async` por partes. Al superar el tope, **la llamada falla explícitamente**: nunca se trunca, para no devolver texto parcial ni UTF-8 roto. El valor del tope y el código de error se fijan en ese PR.
- Validar que el tipo MIME sea de texto y que los bytes sean UTF-8 válido; si no, fallar sin sustituir caracteres.
- Cancelar la lectura con `GCancellable` al cerrar la ventana. El callback asíncrono no deja que salgan excepciones a código nativo ni usa memoria ya liberada.
- Validación manual en Wayland (Fedora), con y sin foco de la ventana.

**Implementado en el PR 4** (`ClipboardReader` y `ClipboardText`):

- **Tope:** 1 048 576 bytes. **Plazo:** 5 s. **Tipos:** `text/plain;charset=utf-8` y `text/plain`, o texto propio de GDK. Una lectura a la vez.
- **Códigos:**

| Situación | Código |
|---|---|
| Sin la capacidad | `permission_denied` |
| Portapapeles vacío o sin texto | `clipboard_no_text` |
| Más de 1 MiB | `clipboard_too_large` |
| No es UTF-8 válido | `clipboard_invalid_text` |
| Error de GDK o plazo agotado | `clipboard_unavailable` |
| Otra lectura en curso | `clipboard_busy` |

  El texto vacío (`""`) no es un error. El log solo lleva el código.
- Al empezar otra carga, caer el proceso web o cerrar, la lectura se cancela y no se contesta. Al contestar o descartar, el turno queda libre; el `GCancellable` vive hasta el último callback de GIO.

**Observado con GTK 4.22.5 en X11 (`Xvfb`):**

- **Pedir texto a quien solo ofrece una imagen no da error:** `gdk_clipboard_read_async` entrega un flujo vacío. Por eso Erid mira antes los formatos ofrecidos. Un dueño que anuncie texto y se niegue a entregarlo daría `""`.
- **Más de 256 KiB de otra aplicación GTK4 no llegan.** La transferencia no termina (coincide con el paso a `INCR` de X11, sin confirmar); reproducido con `gdk_clipboard_read_text_async` en un programa en C sin Erid (200 000 bytes llegan; 300 000 y 1 MiB, no). Erid contesta `clipboard_unavailable` a los 5 s. No probado con dueños que no sean GTK4 ni en Wayland.
- **Formatos que se miran:** el tipo `gchararray` de GDK o los MIME `text/plain;charset=utf-8` y `text/plain`. No se busca `UTF8_STRING`: GDK lo traduce al anunciar los formatos, así que un dueño X11 que solo ofrezca ese tipo se lee bien.
- **Un dueño que solo ofrezca `STRING`** (Latin-1, aplicaciones antiguas) entrega el texto con un `\u0000` al final, añadido por GDK. Erid no lo recorta.
- **Con el dueño congelado (`SIGSTOP`), cancelar no hace volver a GIO de inmediato:** el callback cancelado llegó mucho después. El turno se libera igual, pero hasta entonces queda en memoria lo de esa lectura; repetir lecturas contra un dueño congelado acumula una cada 5 s.

**Decidido (31-12-2026):** el PR 4 entra en `alpha.4`; `alpha.3` se corta con los PR 1 a 3.

Dato para el PR 4, observado en Kali (WebKitGTK 2.54.3): con un clic, leer el portapapeles desde la página emite `WebKitClipboardPermissionRequest`, que hoy se deniega. La lectura por GDK no pasa por esa señal, así que `erid:clipboard.readText` no requiere concederla.

## Entrega

1. **PR 1:** este ADR.
2. **PR 2:** validación de nombres, reserva de `erid:`, parser estricto, matriz de errores y logs de rechazo, con la decisión en una clase pura. **Implementado** (31-12-2026): `CommandNames`, `Message` y `Dispatch`. Precisiones: el `id` de un mensaje mal formado se devuelve solo si mide como mucho 128; `args` no tiene tope propio; el saneado cubre además los caracteres de formato (marcas y aisladores de dirección).
3. **PR 3:** `permission-request` y control de origen. **Implementado** (31-12-2026): `PageGuard` y `Origin`.
4. **PR 4** (`alpha.4`): `Permissions`, `Capability`, `Builder.permissions(...)` y `erid:clipboard.readText`. **Implementado** (31-12-2026). El constructor público de `Application` gana el componente `permissions`, sin constructor de compatibilidad.

Las pruebas nuevas van en `PermissionChecks.java` y `permissions.ts`, sin refactorizar `Main.java`. Lo que no necesita GTK se prueba como unitaria; el resto en JVM y Native Image con el aislamiento de WebKit activo. El job `native` no corre en los PR: los cambios de FFM o de metadata de GraalVM requieren lanzarlo con `workflow_dispatch` antes de fusionar.

## Consecuencias

- La aplicación que solo registra comandos no cambia, salvo que un nombre incumpla el patrón: fallará al construirse.
- Se pierde el bloqueo del puntero, sin forma de habilitarlo en `alpha.3`.
- Con un origen principal inválido, las promesas pendientes no se resuelven; el motivo solo queda en el log de Java.
- Hay más FFM que mantener y que declarar para Native Image.

## Pendiente

- Volver a los marcos si las pruebas del punto 4 lo exigen.
- Ampliar la política cuando haya varias ventanas u orígenes.
