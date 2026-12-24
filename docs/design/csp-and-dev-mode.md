# Propuesta: CSP en producción y modo desarrollo con Vite

**Estado:** aprobada (23-12-2026). CSP y modo desarrollo implementados.
**Base:** [`webview-api.md`](webview-api.md) y ADR 0002. Solo Linux/WebKitGTK 6.0.

## Comprobado antes de proponer

Prueba desechable en JVM (no está en el repositorio), con la cabecera añadida por FFM a las respuestas de `erid://`:

- WebKitGTK la aplica y `'self'` funciona con `erid://localhost`.
- Bloqueó `fetch`, imagen, script, hoja de estilos, fuente, WebSocket, `EventSource`, `sendBeacon`, script en línea y `eval`, con 0 peticiones al servidor ajeno y el evento `securitypolicyviolation` correspondiente.
- El puente, los eventos, React y la recarga siguieron funcionando.

No probado: Native Image, relajaciones, `data:`, workers ni el modo desarrollo.

## Producción

Cabecera por defecto en **toda** respuesta de `erid://` (también 404), junto con `X-Content-Type-Options: nosniff`:

```
default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:;
font-src 'self' data:; media-src 'self'; connect-src 'self'; worker-src 'self';
frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'
```

`data:` en imágenes y fuentes es necesario porque Vite incrusta así los recursos pequeños.

### Relajación explícita

Tipada, por recurso y por origen exacto. No se acepta una cadena CSP libre.

```java
Application.builder("dev.erid.demo")
    .contentSecurity(ContentSecurity.strict()
        .allow(Resource.CONNECT, "https://api.ejemplo.com")
        .allow(Resource.IMAGE, "https://img.ejemplo.com")
        .allowInlineStyles())
```

- `Resource`: `CONNECT`, `IMAGE`, `FONT`, `MEDIA`, `STYLE`.
- Un origen es `esquema://host[:puerto]`, con `https` o `wss`; `http` y `ws` solo hacia la propia máquina.
- Se rechazan al construir: `*`, comodines de subdominio, esquemas sueltos, rutas y cualquier carácter que permita añadir directivas.
- **No se pueden relajar scripts ni marcos.** Un script ajeno en la página tendría acceso completo al puente, y el manejador nativo también es alcanzable desde un marco.

Permitir `connect-src` no evita CORS: el servidor remoto debe aceptar el origen `erid://localhost` (sin probar).

## Modo desarrollo

La página se carga **directamente** desde Vite, no a través de `erid://`: así la recarga en caliente funciona sin un proxy propio.

```java
.devServer(URI.create("http://localhost:5173"))
```

- Acepta solo `http`, host `localhost` o `127.0.0.1`, puerto explícito y sin ruta. `[::1]` se descartó porque CSP no lo admite como origen.
- La navegación se permite a ese origen exacto, en lugar de `erid://localhost`. No se sirve nada desde `AssetLoader`.
- **Solo funciona en JVM.** En Native Image, `run` falla si hay un `devServer`: un binario distribuido no puede cargar una página remota con acceso al puente.
- Erid no lee variables de entorno para activarlo; la aplicación decide en su código cuándo llamar a `devServer`.
- La política de producción no cambia: no comparte nada con este modo.

**Límite:** las respuestas son de Vite, así que Erid no puede ponerles cabeceras. Sin más, algo que funcione en desarrollo puede fallar en producción. Por eso `vite.config.ts` envía con `server.headers` la política de producción más el WebSocket de HMR (`connect-src 'self' ws://localhost:<puerto>`) y un nonce (`html.cspNonce`) para lo que Vite inyecta en línea. No hace falta `'unsafe-inline'`: un script o estilo en línea sin nonce se bloquea también en desarrollo. Si la aplicación relaja su política en Java, debe relajar lo mismo en este archivo.

Riesgos propios de desarrollo: otro proceso local que ocupe ese puerto obtendría el puente, y `localStorage` es distinto del de producción por ser otro origen.

## Aplicación en `webview-avaje`

- `Linux.respond` crea los `SoupMessageHeaders` (libsoup 3) y los pasa con `webkit_uri_scheme_response_set_http_headers`, que se queda con su propiedad.
- Se añaden los descriptores FFM a la metadata de Native Image del adaptador. La aplicación no configura nada.
- `ContentSecurity` vive en `webview-api` sin dependencias; `Application` gana dos campos, `contentSecurity` y `devServer`.

## Pruebas en `run-tests.sh`

1. **Bloqueo, en JVM y nativo:** cada intento de la lista contra el servidor local exige 0 peticiones **y** la violación de la directiva esperada, para distinguir el bloqueo de un error de red. Se suman `eval` y script en línea.
2. **Relajación:** un segundo servidor permitido solo en `CONNECT` e `IMAGE` recibe las peticiones; sus scripts y el primer servidor siguen bloqueados.
3. **Entradas peligrosas:** `*`, `https:`, `http://ajeno.com` y orígenes con `;` o espacios lanzan excepción.
4. **Control:** sin la cabecera, las pruebas del punto 1 deben fallar (comprobación manual al implementar).
5. **Desarrollo (fase 2):** arrancar Vite en un puerto fijo; la página carga, el puente y los eventos funcionan, el WebSocket de HMR conecta, la navegación externa sigue bloqueada, y el binario nativo rechaza `devServer`.

## Orden y decisiones aprobadas

Primero la CSP (puntos 1 a 4); después el modo desarrollo. Aprobado:

1. La política por defecto, incluidos `data:` en imágenes y fuentes y `X-Content-Type-Options: nosniff`.
2. Los scripts y los marcos no se pueden relajar en la v0.1.
3. El modo desarrollo carga Vite directamente con `.devServer(URI)` y solo funciona en JVM. La CSP de desarrollo va en `vite.config.ts` (`server.headers`).

## Implementación de la CSP (23-12-2026)

`ContentSecurity` en `webview-api` y cabeceras en `Linux.java`. `run-tests.sh` pasa en JVM y Native Image con las tres formas de cierre: 312 líneas `OK`, ningún fallo. Cubre los bloqueos con su violación, la relajación de `CONNECT` e `IMAGE`, `data:` en imagen y las entradas peligrosas.

- **Orígenes:** `https`/`wss` a un host con nombre o IPv4; `http`/`ws` solo a `localhost` o `127.0.0.1`. No se admite `[::1]`, porque CSP no acepta IPv6 como origen (esto afecta también al modo desarrollo; sin probar).
- **Control sin cabecera:** fallan las comprobaciones de la política y las siete de navegación siguen pasando, así que `onNavigate` bloquea por sí solo. El control se hizo sin el intento de vídeo.
- **Proceso web:** sin la CSP, cargar el vídeo de prueba rompió el proceso web de WebKit en el devShell, que no tiene `appsink` ni `autoaudiosink` de GStreamer, y la ventana dejó de responder. Sin probar con un medio válido. El adaptador no detecta la caída del proceso web.
- Sin probar: relajación de `FONT`, `MEDIA` y `STYLE` en la página (solo la cabecera generada), `allowInlineStyles` en la página, workers y `data:` en fuentes.

## Implementación del modo desarrollo (23-12-2026)

`Application.devServer(URI)` valida el origen; `Erid.run` lo rechaza en Native Image; el adaptador carga ese origen y limita a él la navegación. `run-tests.sh` pasa: 340 líneas `OK`, ningún fallo, incluida una ejecución en JVM con Vite 8.4.5 en el puerto 5179.

- **Comprobado:** la página viene de Vite, comandos y eventos funcionan, Fast Refresh cambia un componente de React conservando su estado y sin recargar, la CSP de Vite bloquea `fetch`, imagen externa, script y estilo sin nonce y `eval`, la navegación externa sigue bloqueada y el binario nativo se niega a abrir la ventana.
- **Control sin las cabeceras de Vite:** fallan las cinco comprobaciones de la política; HMR y el bloqueo de navegación siguen pasando.
- **Uso en la demo:** arrancar Vite y ejecutar en JVM con `ERID_DEV_SERVER=http://localhost:5173`. La variable la lee la demo, no Erid.
- **Ampliado después (369 líneas `OK`, ningún fallo):** todo lo anterior con `localhost` y con `127.0.0.1`, además de HMR de CSS, el aviso de errores de Vite (se muestra con sus estilos y no viola la política) y la recarga de página (cola, `onReady` y política siguen activos).
- Con `127.0.0.1` hay que arrancar Vite con `ERID_VITE_HOST=127.0.0.1`.
