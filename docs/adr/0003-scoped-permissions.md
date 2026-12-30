# ADR 0003: Permisos acotados en `v0.1.0-alpha.3`

- **Fecha:** 30 de diciembre de 2026
- **Estado:** Aceptado (sin implementar)
- **Contexto:** [`webview-api.md`](../design/webview-api.md), [`csp-and-dev-mode.md`](../design/csp-and-dev-mode.md), [ADR 0002](0002-avaje-webview-adoption-and-upstream-strategy.md), `framework/` en `87de439`

Este ADR describe lo que se va a construir. Hasta que entren los PR de «Entrega», el comportamiento de Erid no cambia.

## Contexto

- Solo se puede invocar lo registrado con `Builder.command(...)`. Con una ventana y un origen, una segunda lista de comandos permitidos repetiría ese registro.
- `avaje-webview` 1.0-RC1 entrega al host solo el texto del mensaje, sin origen ni marco. La señal `script-message-received` de WebKitGTK 6.0 tampoco los publica, aunque WebKit los recibe internamente (leído en su rama `main`, no en 2.52.6 ni 2.54.3).
- El manejador nativo es alcanzable desde un marco. Hoy los marcos ajenos se frenan con `frame-src 'none'` y el bloqueo de navegación.
- El constructor público de `Application` no valida nombres, y `command("")` se acepta.
- Un comando inexistente se rechaza sin dejar rastro en el log.

## Modelo de amenaza

**Se pretende bloquear:**

- Comandos no registrados y capacidades nativas no habilitadas.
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

En `alpha.3`: validación y parser estrictos, contrato de errores y logs, política de capacidades (`Permissions`), solicitudes de permiso de WebKit denegadas y comprobación de la URI principal.

Fuera de `v0.1`: ACL por varias ventanas o varios orígenes, grupos, comodines y permisos para diálogos, ficheros o red. La red sigue gobernada por `ContentSecurity`.

### 2. Registrar es conceder

`Builder.command(nombre, comando)` concede ese comando. No hay `allow("comando")`, comodines ni grupos.

### 3. Política: API Java inmutable

Como `ContentSecurity`: sin reflexión, sin archivos externos y sin metadata adicional de Native Image.

```java
Application.builder("dev.erid.demo")
    .command("greet", call -> "\"Hola\"")          // registrar = conceder
    .permissions(Permissions.none()                 // valor por defecto
        .allow(Capability.CLIPBOARD_READ))          // PR 4
    .build();
```

Una capacidad se publica junto con su implementación: ninguna versión ofrece una constante sin efecto. `CLIPBOARD_READ` llega con el PR 4.

Alternativas descartadas: un archivo declarativo en recursos (más fácil de auditar, pero pide un parser, registrar el recurso en la imagen y detecta los errores al arrancar) y un híbrido (dos fuentes de verdad y reglas de precedencia).

### 4. Marcos

Se mantiene `frame-src 'none'` y el bloqueo de navegación, con pruebas explícitas de `iframe` `about:blank`, `srcdoc`, mismo origen y `window.open` o ventanas nuevas. No se implementa un secreto por carga ni una *web process extension* salvo que esas pruebas muestren un marco que ejecute código y alcance `__eridPost` o el manejador nativo `__webview__`.

Las pruebas deben distinguir «el marco no se crea o no ejecuta nada» de «la prueba no llegó a intentarlo».

### 5. URI principal

Antes de despachar un mensaje, y antes de evaluar una respuesta o un evento, Erid lee `webkit_web_view_get_uri` y compara el **origen exacto** (esquema, host y puerto), nunca un prefijo de la URI.

- Si no hay WebView, la URI es nula o no se puede interpretar, o el origen no coincide: **fallo cerrado**.
- Al despachar: el comando no se ejecuta y la llamada se rechaza con `permission_denied`. `hello` y `ready` se ignoran y se registran.
- Al responder o emitir: lo que iba a la página se descarta y se registra. El rechazo anterior es la única excepción: solo lleva el identificador de la llamada, el código y el mensaje fijo.
- El origen válido es `erid://localhost`, o el de `devServer` cuando está activo (solo JVM).

**Esto no identifica el marco emisor.** La URI es la del documento principal y, durante una navegación, puede ser ya la de destino.

El WebView hace falta antes de la primera carga. `WebProcess` lo obtiene hoy cuando esta termina; habrá que engancharlo antes, como hace `ScriptClipboard`, lo que depende de detalles internos de Avaje (ADR 0002).

La comprobación no puede romper los escenarios `reload-slow`, `crash`, `early-crash-dev` ni el modo `devServer`.

### 6. Solicitudes de permiso de WebKit

El adaptador conecta `permission-request` antes de la primera carga y **deniega toda solicitud no concedida**, incluido el bloqueo del puntero. En `alpha.3` no hay capacidad que conceda ninguna.

Es un cambio de comportamiento: según la documentación de WebKitGTK, el bloqueo del puntero se concede hoy por defecto (sin probar).

Las pruebas deben comprobar que el manejador **se invoca** y deniega; que la función de la página falle no basta. Puntero, cámara y micrófono se prueban por separado. Si una solicitud no llega a emitirse (por ejemplo, porque `erid://` no ofrezca `navigator.mediaDevices`; sin comprobar), se anota como no verificada, no como aprobada.

### 7. Contrato

**Nombres**, validados en `Builder` y en el constructor público de `Application`:

- Comandos de la aplicación: `[A-Za-z][A-Za-z0-9_.-]{0,63}`, sin duplicados ni nulos (ni nombre ni comando).
- El prefijo `erid:` está reservado. El patrón ya excluye `:`, así que la aplicación no puede registrarlo.
- Los comandos internos `erid:*` se validan contra una lista blanca interna de Erid.

**Parser:** un mensaje es un array JSON de cadenas y nada más: `["hello"]`, `["ready"]` o `["invoke", id, nombre, args]`, con esa longitud exacta.

**Errores:**

| Situación | Respuesta a JavaScript | Log |
|---|---|---|
| Nombre no registrado, incluido un `erid:*` fuera de la lista blanca | `unknown_command` | aviso |
| Capacidad `erid:*` no habilitada | `permission_denied` | aviso |
| Origen principal inválido o no comprobable | `permission_denied` | aviso |
| Mensaje mal formado cuyo principio es `"invoke", id` | `internal` | aviso o error |
| Otro mensaje mal formado | ninguna | aviso o error |
| Excepción no controlada del comando | `internal` | error con traza, solo en Java |
| `CommandException` | el código y mensaje del comando | ninguno |

- `permission_denied` lleva un mensaje fijo, sin el motivo ni detalles internos.
- `unknown_command`, `permission_denied` e `internal` son códigos de Erid; los comandos no deberían reutilizarlos en `CommandException`.
- Un texto que venga de la página se registra **sin saltos de línea ni caracteres de control y recortado**, también en `unknown_command`. Se aplica igualmente al nombre que se devuelve en ese mensaje.
- Cada rechazo escribe una línea: recortar no evita inundar el log. No se limita la frecuencia en `alpha.3`.

**Comprobación previa (30-12-2026):** los nombres de comando de `framework/webview-demo` (Java y TypeScript), 34 en total, cumplen el patrón. Debe repetirse en el PR 2 antes de aplicarlo.

### 8. Portapapeles (#24)

**No se reactiva `javascript-can-access-clipboard`:** daría lectura y escritura sin gesto a cualquier script de la página. La lectura será un comando propio, `erid:clipboard.readText`, leído con GDK y habilitado con `Capability.CLIPBOARD_READ`. Pasa por las mismas comprobaciones que cualquier invocación.

Requisitos del PR 4:

- **Tope de tamaño aplicado durante la lectura.** `gdk_clipboard_read_text_async` entrega el texto ya entero, así que habrá que leer el flujo de `gdk_clipboard_read_async` por partes hasta el tope. El valor se fija en ese PR.
- Manejo seguro en el callback asíncrono de la cancelación, del cierre de la ventana y de un contenido sin MIME de texto, sin excepciones que crucen a código nativo ni memoria liberada antes de tiempo.
- Validación manual en Wayland (Fedora), con y sin foco de la ventana.

Al cerrar el PR 3 se decide si el PR 4 entra en `alpha.3` o en `alpha.4`.

## Entrega

1. **PR 1:** este ADR.
2. **PR 2:** validación de nombres, `Permissions`, decisión como clase pura, parser estricto y logs de rechazo.
3. **PR 3:** `permission-request` y comprobación de la URI principal.
4. **PR 4:** `erid:clipboard.readText`.

Las pruebas nuevas van en `PermissionChecks.java` y `permissions.ts`, sin refactorizar `Main.java`. Lo que no necesita GTK se prueba como unitaria; el resto en JVM y Native Image con el aislamiento de WebKit activo. El job `native` no corre en los PR: los cambios de FFM o de metadata de GraalVM requieren lanzarlo con `workflow_dispatch` antes de fusionar.

## Consecuencias

- La aplicación que solo registra comandos no cambia, salvo que un nombre incumpla el patrón: fallará al construirse.
- Se pierde el bloqueo del puntero, sin forma de habilitarlo en `alpha.3`.
- Hay más FFM que mantener y que declarar para Native Image.

## Pendiente

- Decidir si el PR 4 entra en `alpha.3`.
- Volver a los marcos si las pruebas del punto 4 lo exigen.
- Ampliar la política cuando haya varias ventanas u orígenes.
