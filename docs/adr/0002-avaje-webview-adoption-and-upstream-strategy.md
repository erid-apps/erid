# ADR 0002: Adopción provisional de Avaje Webview y estrategia de contribución aguas arriba

- **Fecha:** 23 de diciembre de 2026
- **Estado:** Propuesto
- **Contexto:** `PROJECT_TRUTH.md` (secciones 3.5, 3.7, 3.8 y 12.2), [ADR 0001](0001-close-tuf-poc-and-prioritize-core-mvp.md), `vertical-slice/`

## Contexto y problema

Erid necesita una capa de ventana y WebView en Linux, macOS y Windows, con assets servidos desde un origen propio, sin servidor HTTP. El vertical slice usa Avaje Webview 1.0-RC1. Hay que decidir si se adopta, se bifurca o se sustituye por un adaptador FFM propio, antes de diseñar la API pública de la v0.1.

## Evidencia

### Linux: probado

Ejecutado en NixOS x86_64 con WebKitGTK 6.0, en JVM y Native Image (detalle en `PROJECT_TRUTH.md` 3.8):

- El puente asíncrono JS ↔ Java funciona, con manejo de errores.
- `erid://localhost` funciona **sin modificar Avaje**, registrando el esquema por FFM en el contexto web por defecto. Depende de un detalle interno: Avaje crea la vista con `webkit_web_view_new()`.
- Para aislar `localStorage` entre aplicaciones hay que llamar a `g_set_prgname` antes de crear la ventana.
- Native Image necesitó tres ajustes: corregir dos entradas `struct` de la metadata del jar, añadir el downcall de `gtk_box_new` y activar `-H:+SharedArenaSupport`.
- Los bindings son síncronos en el hilo de la interfaz, y la API pública solo expone el puntero de la ventana.

### macOS y Windows: deducido, pendiente de validar en hardware real

**Nada de esta subsección se ha ejecutado.** Sale de leer el bytecode del jar 1.0-RC1 y la documentación oficial, y se contrastó con el código fuente del commit `e48ce16` (1.0-RC1).

| | Cómo crea la vista Avaje | Consecuencia deducida |
|---|---|---|
| macOS | El constructor público crea `WKWebViewConfiguration` y enseguida el `WKWebView`, sin punto de extensión | El manejador de esquema debe estar en la configuración antes de crear la vista; no se puede añadir desde fuera de forma soportada |
| Windows | `CreateCoreWebView2EnvironmentWithOptions` con opciones nulas; no expone el objeto WebView2 | Un esquema propio debe registrarse en las opciones del entorno. `WebResourceRequested` sobre un host `https` virtual serviría después, pero requiere el objeto |
| Windows | Carpeta de datos fija en `%APPDATA%\avaje-webview` | Las aplicaciones la compartirían y, con el mismo origen, también `localStorage` |

Comprobado en el código fuente: las dos rutas de Windows (`WebView2Loader.dll` y la alternativa localizada por el registro) pasan opciones nulas. En macOS, `ObjC.NS_RECT_LAYOUT`, el struct de las dos entradas de metadata, son cuatro `double` planos.

Fuentes: [configuración de `WKWebView`](https://developer.apple.com/documentation/webkit/wkwebview/configuration), [`setURLSchemeHandler`](https://developer.apple.com/documentation/webkit/wkwebviewconfiguration/seturlschemehandler(_:forurlscheme:)), [registro de esquemas en WebView2](https://learn.microsoft.com/en-us/microsoft-edge/webview2/reference/win32/icorewebview2customschemeregistration), [contenido local en WebView2](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/working-with-local-content).

### Proyecto aguas arriba

Consultado en [GitHub](https://github.com/avaje/avaje-webview) el 23-12-2026:

- Licencia MIT; 1.0-RC1 publicada el 18-12-2026.
- Los commits humanos se concentran en dos personas principales.
- No se encontraron PR externos ni guía de contribución: no se sabe cómo responderán.
- No se vio ninguna incidencia sobre esquemas o assets (se revisaron títulos y búsquedas, no los cuerpos ni el código).

### Publicado aguas arriba

| Fecha | Qué | Estado consultado el 23-12-2026 |
|---|---|---|
| 23-12-2026 | [Incidencia #163](https://github.com/avaje/avaje-webview/issues/163): la metadata de Native Image (sintaxis `struct` y downcall de `gtk_box_new`), con aviso sobre `-H:+SharedArenaSupport` | Abierta; una respuesta de agradecimiento, sin compromiso |
| 23-12-2026 | [PR #164](https://github.com/avaje/avaje-webview/pull/164): corrige la sintaxis `struct` y añade el downcall de `gtk_box_new` | Abierto, sin revisiones |
| 23-12-2026 | [Incidencia #165](https://github.com/avaje/avaje-webview/issues/165): los tres requisitos multiplataforma (punto 2 de la decisión). **Plazo de cuatro semanas: vence el 20-01-2027** | Publicada |

El PR indica que se probó en Linux, y un comentario del 23-12-2026 aclara que las entradas `struct` son de macOS (Cocoa) y que ahí no se han probado.

## Decisión propuesta

1. **Adoptar Avaje Webview 1.0-RC1 de forma provisional, detrás de una interfaz propia de Erid.** El núcleo y la API pública no dependen de tipos de Avaje; el acoplamiento, incluido el FFM que se apoye en sus detalles internos, queda en un adaptador sustituible.

2. **Contribuir aguas arriba primero.**
   - Abrir una incidencia con los tres requisitos:
     1. configurar `WKWebViewConfiguration` antes de crear la vista en macOS;
     2. acceder a las opciones del entorno o al objeto WebView2 en Windows;
     3. poder elegir la carpeta de datos por aplicación en Windows.
   - Enviar primero la corrección pequeña de la metadata de Native Image (`struct(...)`), para medir la respuesta de los mantenedores. Las dos entradas describen rectángulos de Cocoa (cuatro `double` planos, así que `struct(jdouble,jdouble,jdouble,jdouble)` coincide con el código); la corrección solo se ha comprobado en que GraalVM en Linux acepta el archivo, no en macOS, y el PR debe decirlo. Borradores en `docs/upstream/`.

3. **Plazo de cuatro semanas**, contado desde que se abrió la incidencia de los tres requisitos (#165, 23-12-2026): **vence el 20-01-2027**. Si no hay respuesta o acuerdo, evaluar un fork temporal mínimo para desbloquear el soporte multiplataforma. El fork no queda aprobado por este ADR.

4. **Descartar por ahora un adaptador FFM propio completo** para los tres sistemas.

## Actualización del 30-12-2026: `1.0-RC2`

- El 25-12-2026, antes del plazo del 20-01-2027, el mantenedor respondió a la incidencia #165 publicando `1.0-RC2`; la incidencia figura cerrada.
- `1.0-RC2` no expone los puntos de extensión pedidos: ofrece la alternativa del issue, `assets(esquema, handler)`, además de `dataDirectory(Path)`. En macOS y Windows **no se ha ejecutado**.
- Incluye la corrección de la metadata (`struct` y `gtk_box_new`), aunque el PR #164 se cerró sin fusionar. Erid deja de usar `--exclude-config` y su metadata declara solo sus propias llamadas FFM. Riesgo observado al leer las fuentes de RC2, **no reproducido**: conservar la exclusión con la copia basada en RC1 dejaría sin registrar downcalls de `LinuxAssets`, que se inicializa al cerrar la ventana.
- **Erid mantiene su `erid://` propio en Linux** y no llama a `assets` ni a `dataDirectory`: el handler de Avaje corre en el hilo de la interfaz y devuelve el cuerpo entero, mientras que Erid carga fuera de ese hilo, con un tope de cargas y la CSP en cada respuesta.
- No se propone el fork del punto 3; macOS y Windows siguen sin probar.

## Alternativas consideradas

| Alternativa | A favor | En contra |
|---|---|---|
| Contribuir a Avaje (elegida) | Cambio pequeño aguas arriba; la lógica de assets queda en Erid | Depende de que los mantenedores lo acepten |
| Fork temporal inmediato | No depende de terceros | Hay que seguir sus versiones y mantener código de plataformas que no podemos probar |
| Adaptador FFM propio | Control total | Ventanas, puente y WebView en tres sistemas |

## Consecuencias

- **Positivas:** la v0.1 puede avanzar en Linux sin esperar a terceros, y Avaje se puede sustituir sin cambiar la API pública.
- **Negativas:** hay una capa de abstracción que mantener. El origen propio en Linux depende de un detalle interno de Avaje que una versión nueva podría cambiar. macOS y Windows siguen sin soporte demostrado.

## Pendiente

- Validar macOS y Windows en hardware real.
- Seguir la incidencia #165 y revisar esta decisión el 20-01-2027.
- Seguir la incidencia #163 y el PR #164. Cuando haya una versión con la corrección, retirar `--exclude-config` y la metadata corregida.
- Decidir cómo se obtiene ese hardware o CI.
- Revisar esta decisión al vencer el plazo o al publicarse Avaje 1.0.
- Desde el 30-12-2026, la versión adoptada es `1.0-RC2` (ver «Actualización»).
