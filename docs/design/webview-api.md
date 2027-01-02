# Propuesta: `webview-api` para Erid v0.1

**Estado:** aprobada (23-12-2026) e implementada para Linux en `framework/` (ver «Implementación»).
**Base:** ADR 0002 y `PROJECT_TRUTH.md` 3.8.

## Módulos

- `webview-api` (paquete `dev.erid.webview`): sin dependencias. Es lo único que ve la aplicación.
- `webview-avaje`: implementa `WebViewBackend` sobre Avaje y se descubre con `ServiceLoader`. Aquí quedan Avaje y el FFM.

## Ejemplo de uso

```java
import dev.erid.webview.*;

public final class Demo {
  public static void main(String[] args) {
    Erid.run(Application.builder("dev.erid.demo")
        .window(new WindowConfig("Demo", 720, 520, true, false))
        .assets(_ -> java.util.Optional.empty())
        .command("greet", call -> "\"Hola\"")
        .command("divide", call -> {
          throw new CommandException("division_by_zero", "no se puede dividir entre cero");
        })
        .onReady(window -> window.emit("ready", "{}"))
        .build());
    // Obligatorio por ahora: sin esto el proceso puede abortar al salir (ver "Salida del proceso").
    System.exit(0);
  }
}
```

## Interfaces Java

### `Erid`

```java
import java.util.ServiceLoader;

public final class Erid {
  private Erid() {}

  /** Llamar desde el hilo principal. Bloquea hasta que se cierra la ventana. */
  public static void run(Application application) {
    ServiceLoader.load(WebViewBackend.class)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("no hay ningún backend de WebView"))
        .run(application);
  }
}
```

### `Application`

```java
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

public record Application(
    AppId id,
    WindowConfig window,
    AssetLoader assets,
    Map<String, Command> commands,
    Consumer<Window> onReady,
    Predicate<Window> onCloseRequested) {

  public static Builder builder(String appId) {
    return new Builder(new AppId(appId));
  }

  public static final class Builder {
    private final AppId id;
    private final Map<String, Command> commands = new HashMap<>();
    private WindowConfig window;
    private AssetLoader assets;
    private Consumer<Window> onReady = _ -> {};
    private Predicate<Window> onCloseRequested = _ -> true;

    private Builder(AppId id) {
      this.id = id;
    }

    public Builder window(WindowConfig window) {
      this.window = window;
      return this;
    }

    public Builder assets(AssetLoader assets) {
      this.assets = assets;
      return this;
    }

    public Builder command(String name, Command command) {
      CommandNames.check(name, command); // ver «Contrato del backend»
      if (commands.putIfAbsent(name, command) != null) {
        throw new IllegalArgumentException("comando repetido: " + name);
      }
      return this;
    }

    /** La interfaz cargó el SDK de Erid. Corre en el hilo de la ventana: no bloquear. */
    public Builder onReady(Consumer<Window> onReady) {
      this.onReady = onReady;
      return this;
    }

    /** Devolver false impide el cierre. Corre en el hilo de la ventana: no bloquear. */
    public Builder onCloseRequested(Predicate<Window> onCloseRequested) {
      this.onCloseRequested = onCloseRequested;
      return this;
    }

    public Application build() {
      return new Application(
          id,
          window != null ? window : WindowConfig.of(id.value()),
          Objects.requireNonNull(assets, "falta assets(...)"),
          commands, // el constructor valida y copia el mapa
          onReady,
          onCloseRequested);
    }
  }
}
```

### `Permissions` y `Capability` (desde `alpha.4`)

```java
public enum Capability { CLIPBOARD_READ }

public final class Permissions {
  public static Permissions none();                       // por defecto
  public Permissions allow(Capability capability);        // devuelve otra; rechaza null
  public boolean allows(Capability capability);
}
```

Se configuran con `Builder.permissions(...)`; `Application` tiene el componente `permissions`. No se conceden ni revocan en ejecución ([ADR 0003](../adr/0003-scoped-permissions.md)).

### `AppId`

```java
import java.util.regex.Pattern;

/** Identificador en formato de dominio inverso. Separa los datos de cada aplicación. */
public record AppId(String value) {
  private static final Pattern FORMAT = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+");

  public AppId {
    if (value.length() > 128 || !FORMAT.matcher(value).matches()) {
      throw new IllegalArgumentException("identificador de aplicación no válido: " + value);
    }
  }
}
```

### `WindowConfig`

```java
public record WindowConfig(String title, int width, int height, boolean resizable, boolean devTools) {
  public static WindowConfig of(String title) {
    return new WindowConfig(title, 800, 600, true, false);
  }
}
```

### `Window`

```java
/** Ventana en ejecución. Sus métodos se pueden llamar desde cualquier hilo. */
public interface Window {
  /** Evento Java → JS. {@code json} es el dato ya serializado. */
  void emit(String event, String json);

  void setTitle(String title);

  void close();

  boolean isClosed();
}
```

### `AssetLoader`

```java
import java.io.IOException;
import java.util.Optional;

@FunctionalInterface
public interface AssetLoader {
  /**
   * @param path ruta absoluta ya validada por Erid (sin "..", escapes ni consulta)
   * @return vacío si no existe; el WebView recibe un 404
   */
  Optional<Asset> load(String path) throws IOException;
}
```

`load` y la lectura de `Asset.Body` corren en un **hilo virtual por petición**, no en el hilo de la interfaz: un asset lento no detiene la ventana ni los comandos. Consecuencias:

- La implementación debe ser segura entre hilos: WebKit pide varios assets a la vez.
- **Tope interno de 8 cargas a la vez por página**, sin API para cambiarlo. El hueco se ocupa antes de llamar a `load` y se libera en el hilo de la interfaz tras responder o descartar. Las demás esperan mientras la cola avance: el **503** llega si pasan **30 s sin que se libere ningún hueco**. Un `AssetLoader` que no retorna retiene 1 de los 8; con 8 así, los demás assets de esa página responden 503.
- **Al cambiar de página** (navegación, recarga o caída del proceso web) empieza una generación con 8 huecos libres. Se detecta con `load-changed` (`WEBKIT_LOAD_STARTED`), que llega antes que la petición del documento; `fetch`, el hash y `pushState` no la disparan. Las que esperaban en la anterior no llegan a llamar a `load`.
- Las cargas de la página anterior que no retornan conservan su hilo y su memoria hasta que terminen o salga el proceso, y varias recargas las acumulan.
- **Límite: peticiones canceladas en la misma página** (`AbortController`, un elemento retirado). `WebKitURISchemeRequest` de WebKitGTK 6.0 no ofrece señal ni consulta de cancelación: se cargan igual y ocupan hueco.
- El tope acota los cuerpos en el heap de Java de la página actual, no la memoria total: WebKit guarda una copia nativa de cada respuesta hasta leerla.
- Si la ventana se cierra durante una carga, el resultado se descarta. Erid no interrumpe el hilo ni lo espera, y el proceso puede salir sin que termine.
- Una carga que no termina deja su petición pendiente en la página.
- El cuerpo se lee entero en memoria antes de responder.

El adaptador toma una referencia del `WebKitURISchemeRequest` (`g_object_ref`) en el hilo de la interfaz, carga en el hilo virtual y vuelve con `dispatch` para responder y soltarla (`g_object_unref`). Con la ventana cerrándose no responde; terminado el bucle de GTK, la tarea no se ejecuta y la referencia dura hasta que sale el proceso.

### `Asset`

```java
import java.io.IOException;
import java.io.InputStream;

/** Recurso servido al WebView. El cuerpo se lee entero antes de responder. */
public record Asset(String contentType, Body body) {
  @FunctionalInterface
  public interface Body {
    InputStream open() throws IOException;
  }
}
```

`contentType` lo pone la aplicación: Erid no lo deduce de la extensión, y si es nulo o está en blanco usa `application/octet-stream`. Se envía como cabecera `Content-Type` junto con `nosniff`, así que un script o una hoja de estilos con un tipo que no le corresponde no se ejecuta ni se aplica.

### `Command`

```java
/** Se ejecuta en un hilo virtual: puede bloquear. */
@FunctionalInterface
public interface Command {
  /** @return el resultado en JSON; la promesa de JavaScript se resuelve con él */
  String handle(Invocation call) throws Exception;

  record Invocation(String argsJson, Window window) {}
}
```

### `CommandException`

```java
/**
 * Error previsto: su código y mensaje llegan a JavaScript. Cualquier otra excepción se registra
 * en Java y JavaScript solo recibe {@code internal}.
 */
public final class CommandException extends Exception {
  private static final long serialVersionUID = 1L;

  private final String code;

  public CommandException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
```

### `WebViewBackend`

```java
/** SPI que implementa el adaptador (hoy, sobre Avaje). La aplicación no la usa. */
public interface WebViewBackend {
  /** Bloquea hasta que se cierra la ventana. */
  void run(Application application);
}
```

## SDK de JavaScript

```ts
export class EridError extends Error { code: string }
export function invoke<T>(command: string, args?: unknown): Promise<T>;
export function on<T>(event: string, handler: (data: T) => void): () => void; // devuelve la baja
export function ready(): void; // llamar después de registrar los on(...)
export function readClipboardText(): Promise<string>; // necesita Capability.CLIPBOARD_READ
```

## Contrato del backend

- `run` se llama en el hilo principal; la ventana se crea en ese hilo.
- El origen lo elige el backend. La aplicación usa rutas relativas y arranca en `/index.html`.
- Antes de llamar a `AssetLoader`, el backend valida la ruta. La validación no se delega a la aplicación.
- Se bloquea la navegación fuera del origen propio: el puente no debe quedar al alcance de páginas ajenas.
- Los datos viajan a JavaScript como cadena escapada y se leen con `JSON.parse`; nunca se concatenan como código.
- Nombres de comando: `[A-Za-z][A-Za-z0-9_.-]{0,63}`, sin nulos ni repetidos; el prefijo `erid:` está reservado, sin distinguir mayúsculas. Se validan en `Builder.command` y en el constructor de `Application`, que copia el mapa.
- Un mensaje de la página es un array JSON de cadenas: `["hello"]`, `["ready"]` o `["invoke", id, nombre, args]`, con esa longitud exacta. Solo se admiten los cuatro espacios en blanco de JSON. `args` no tiene tope propio.
- Mensaje mal formado: si empieza por `"invoke", id` y el `id` mide como mucho 128 unidades UTF-16, la llamada se rechaza como `internal`; si no, no hay respuesta.
- Cada rechazo escribe una línea `WARNING`, sin el contenido del mensaje. El nombre de un comando desconocido se sanea (controles, caracteres de formato, separadores de línea y subrogados sueltos) y se recorta a 64 puntos de código, en el log y en la respuesta.
- Antes de atender un mensaje y antes de evaluar una respuesta o un evento, el backend exige que el documento principal sea del origen de la aplicación; si no, lo descarta y lo registra. Toda solicitud de permiso de WebKit se deniega ([ADR 0003](../adr/0003-scoped-permissions.md), puntos 5 y 6).
- Códigos reservados: `unknown_command`, `internal`, `permission_denied` y los que empiezan por `clipboard_`.
- `erid:clipboard.readText` lee texto del portapapeles (hasta 1 MiB, plazo de 5 s, una a la vez) solo con `Capability.CLIPBOARD_READ`, que vale sin gesto del usuario. Códigos y límites observados en [ADR 0003](../adr/0003-scoped-permissions.md), punto 8.
- Contra un dueño del portapapeles que no responde, el plazo libera el turno, pero lo de esa lectura sigue en memoria hasta que GIO llama a su callback: repetir lecturas acumula una cada 5 s.
- Los eventos emitidos antes de `ready()` se guardan y se entregan al llamarlo.
- Las respuestas que lleguen con la ventana cerrada se descartan.

## Decisiones aprobadas (23-12-2026)

1. **El origen lo elige el backend.** En Linux, `erid://localhost`; en Windows probablemente sea un host `https` virtual.
2. **JSON como `String`**, sin dependencias en `webview-api`. Un módulo serializador aparte se evaluará después.
3. **Una sola ventana** en la v0.1.
4. **Los eventos anteriores a `ready()` se guardan en cola** y se entregan cuando la interfaz llama a `ready()`.

## Implementación

Código en `framework/` (`webview-api`, `webview-avaje`, `webview-demo`, SDK en `framework/js/erid.ts`). Autoprueba: `./vertical-slice/env.sh framework/run-tests.sh`, 25 comprobaciones que pasan en JVM y Native Image con las tres formas de cierre (usuario, `close()` y comprobación que lanza una excepción).

- El build de cada aplicación debe pasar a `native-image` `--exclude-config .*avaje-webview.*\.jar /META-INF/native-image/.*`: GraalVM no admite esa opción desde una biblioteca. Dejará de hacer falta cuando Avaje corrija su metadata. **Desde `1.0-RC2` (30-12-2026) ya no hace falta** y no debe pasarse.
- `onReady` se invoca en cada llamada a `ready()`, también tras recargar la página.
- Solo se navega dentro de `erid://localhost/`. Quedan bloqueados también los marcos ajenos, `about:srcdoc` incluido, y las ventanas nuevas.
- El bloqueo de navegación no cubre `fetch`, imágenes ni scripts externos; de eso se encarga la CSP ([`csp-and-dev-mode.md`](csp-and-dev-mode.md)).
- La cola previa a `ready()` admite 1000 eventos; al llenarse descarta los más antiguos y lo registra una vez.
- `onCloseRequested` veta o permite el cierre del usuario; `close()` no lo consulta; si lanza una excepción, la ventana se cierra.
- Tras recargar vuelve a haber cola y `onReady` se invoca de nuevo. Un evento emitido durante la recarga, antes de que cargue la página nueva, puede perderse.
- `setTitle` está comprobado sobre la ventana GTK.
- Ante `SIGTERM` o `System.exit`, el adaptador cierra la ventana y espera al bucle de GTK (hasta 5 s) antes de salir. Sin esto el proceso podía caer en el controlador de NVIDIA: 1 de 6 intentos antes, 0 de 60 después, en nativo. En JVM, 24 de 24 salieron con código 143 (24-12-2026). Pendiente en el slice; la prueba no está en `run-tests.sh`.
- Medición nativa en la misma sesión (`framework/results.json`): `webview-demo` 640 ms, 299 MiB de PSS y 22,28 MB; slice 691 ms, 312 MiB y 20,25 MB. La variación entre sesiones es grande y no son la misma aplicación: el slice redibuja cada 100 ms y la demo incluye el código del servidor HTTP de pruebas.
- Maven se usa aquí por continuidad con el slice; el build del repositorio sigue pendiente (`PROJECT_TRUTH.md` 12.2).

## Fuera de la v0.1

Rangos HTTP, varias ventanas, menús, diálogos, cancelación y plazos de comandos, y ACL por varias ventanas o varios orígenes.

Los permisos acotados de `alpha.3` están en [ADR 0003](../adr/0003-scoped-permissions.md): nombres, parser, errores, logs, permisos de WebKit y control de origen y capacidades (`alpha.4`) implementados.

## Sin probar

- Un origen con el identificador como host (`erid://<appId>/`), que aislaría los datos también por origen.
- macOS y Windows (ADR 0002).

## Salida del proceso (provisional)

La aplicación debe llamar a `System.exit(0)` después de `Erid.run`, **cierre quien cierre la ventana**. Sin ello el proceso puede abortar o quedarse colgado al salir: `WebKit::WebsiteDataStore` se destruye desde los manejadores de `exit` de libc. Qué casos fallan depende, según lo observado, de la versión de WebKitGTK:

| Sin `System.exit(0)` | 2.54.3 (NixOS) | 2.52.6 (Ubuntu 24.04, auditoría) |
|---|---|---|
| Cierre con `Window.close()`, JVM | 8 de 8 abortan | falla |
| Cierre por el usuario, JVM | 8 de 8 abortan | 10 abortos y 2 cuelgues en 12 |

En 2.52.6 el aborto sin la llamada es **muy frecuente pero intermitente**: en la segunda auditoría no salió limpia ninguna de 24, y en la cuarta salió limpia 1 de 8. Con ella todas salieron bien (24 de 24). **Corrección (quinta auditoría):** antes se daba 0 de 8 al cierre por el usuario en 2.54.3; la demo emitía `welcome` justo antes de cerrar y eso ocultaba el aborto. En Native Image con 2.54.3 no se reprodujo (8 intentos por caso), con ese mismo mensaje y sin repetir después. Queda por resolver dentro del adaptador para que la aplicación no tenga que hacerlo.

**Cómo se prueba:** los modos `return` y `return-user` de la autoprueba **no bastan** para detectar este fallo: dejan assets cargándose, cuyas referencias impiden la destrucción que aborta, y salen con 0 aunque falte la llamada. Para eso están `ERID_SCENARIO=exit` y `exit-user`, sin nada pendiente ni mensajes a la página justo antes de cerrar (un `emit` reciente también oculta el aborto). La CI comprueba que sin la llamada fallan (`framework/exit-control.sh`).

La mitigación es frágil: atender al bucle de GTK (`g_main_context_iteration`) después de cerrar la ventana hace que el proceso aborte aunque se llame a `System.exit`. Por eso el adaptador solo vacía la cola hacia el compositor (`gdk_display_flush`) antes de esperar a los comandos.

## Comandos en curso al cerrar

`Erid.run` espera hasta 5 s a los comandos que sigan en marcha; si vence el plazo, escribe un aviso en `stderr` y continúa. También con `SIGTERM`: el proceso sale con código 143 a los ~5 s. Mientras espera, sus llamadas a `Window` no hacen nada. `System.exit` dentro de un comando retrasa la salida esos 5 s; para salir desde un comando, `window().close()`.

`Window.isClosed()` devuelve `true` desde que comienza el cierre: al llamar a `close()`, cuando `onCloseRequested` permite el del usuario o al apagarse el proceso (`SIGTERM`, `System.exit`). Ocurre antes de la espera de 5 s, y no vuelve a `false`. Un comando de sondeo o vigilancia debe consultarlo y terminar:

```java
while (!call.window().isClosed()) {
  // una vuelta del sondeo, con esperas cortas
}
```

Erid no interrumpe hilos, para no cortar un guardado a medias.

`System.exit` dentro de `onReady` u `onCloseRequested` bloquea el hilo de la ventana: la salida se retrasa unos 5 s (el plazo del bucle de GTK) y **no se espera a los comandos en curso**. Antes del 24-12-2026 eran unos 10 s. Para cerrar, `window.close()` o devolver `true`.

## Caída del proceso web

La página vive en `WebKitWebProcess`. Si ese proceso termina (fallo o falta de memoria), el adaptador lo detecta con la señal `web-process-terminated`, sin API nueva:

1. Escribe el motivo en `stderr`.
2. La primera vez **recarga la página** (si cayó antes de terminar la primera carga, navega a la página inicial). Los eventos se guardan hasta que la página nueva llama a `ready()`, y `onReady` se invoca otra vez.
3. Si vuelve a caer antes de **30 s** desde la última recarga, **cierra la ventana** como `close()`, sin consultar `onCloseRequested`. `Erid.run` retorna con normalidad: la aplicación no puede distinguirlo de un cierre por `close()`. Distinguirlo (o avisar de ello) queda aplazado a la v0.2.

Con la ventana ya cerrándose no hace nada. Las cargas de assets en curso se responden o se descartan como siempre.

**Límites:** el estado de la página que no se haya guardado (memoria de JavaScript) se pierde. `localStorage` se conserva. Los comandos en curso siguen en Java, pero su respuesta ya no llega a nadie. La vigilancia empieza cuando Avaje coloca el WebView en la ventana, con la primera carga. No cubre una página colgada que no termina, ni la caída del proceso de red.
