package dev.erid.demo;

import com.sun.net.httpserver.HttpServer;
import dev.erid.webview.Application;
import dev.erid.webview.Asset;
import dev.erid.webview.AssetLoader;
import dev.erid.webview.Capability;
import dev.erid.webview.Command;
import dev.erid.webview.CommandException;
import dev.erid.webview.ContentSecurity;
import dev.erid.webview.ContentSecurity.Resource;
import dev.erid.webview.Erid;
import dev.erid.webview.Permissions;
import dev.erid.webview.Window;
import dev.erid.webview.WindowConfig;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Aplicación de prueba. Con ERID_SELF_TEST la interfaz se prueba a sí misma, informa y cierra;
 * además se abre un servidor local que hace de "página ajena" y cuenta las visitas. El valor decide
 * cómo termina: "user" (cierre permitido), "program" ({@code close()} con veto activo), "error"
 * (la comprobación de cierre lanza una excepción) o "return" (como "program", pero saliendo por el
 * mismo camino que una aplicación normal; "return-user" es lo mismo cerrando como el usuario). "stuck" deja al cerrar un comando que no termina a
 * tiempo. "watch" deja solo un comando en bucle que termina al ver {@code isClosed()}.
 * ERID_EXIT_FROM ("ready", "close" o "command"), sin autoprueba, llama a System.exit desde
 * onReady, onCloseRequested o un comando para medir cuánto tarda en salir. ERID_SCENARIO
 * ("sigterm", "crash",
 * "early-crash", "early-crash-dev", "exit", "exit-user", "big", "reload-slow", "reload-stuck" o
 * "crash-stuck" o "foreign-origin"), también sin autoprueba, prepara lo que
 * run-tests.sh comprueba desde fuera; "clipboard" es una prueba a mano del portapapeles. Con
 * ERID_DEV_SERVER carga la interfaz desde Vite; la autoprueba de ese modo es "dev".
 */
public final class Main {

  // selftest.ts busca este mismo texto.
  private static final String CLIPBOARD_SENTINEL = "erid-centinela-portapapeles";
  // Por extensión. El tipo lo pone la aplicación: Erid no lo deduce.
  private static final Map<String, String> TYPES = Map.ofEntries(
      Map.entry("html", "text/html"), Map.entry("css", "text/css"),
      Map.entry("js", "text/javascript"), Map.entry("mjs", "text/javascript"),
      Map.entry("json", "application/json"), Map.entry("wasm", "application/wasm"),
      Map.entry("svg", "image/svg+xml"), Map.entry("png", "image/png"),
      Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
      Map.entry("gif", "image/gif"), Map.entry("webp", "image/webp"),
      Map.entry("ico", "image/x-icon"), Map.entry("woff", "font/woff"),
      Map.entry("woff2", "font/woff2"), Map.entry("ttf", "font/ttf"),
      Map.entry("otf", "font/otf"));

  private static final AtomicInteger foreignHits = new AtomicInteger();
  private static final AtomicInteger allowedHits = new AtomicInteger();
  private static volatile boolean passed;

  // Estado de las pruebas de ventana. closeChecks y titleSeen se escriben en el hilo de la ventana.
  private static final AtomicBoolean userCloseRequested = new AtomicBoolean();
  private static final AtomicInteger closeChecks = new AtomicInteger();
  // La autoprueba empieza vetando; sin ella, cerrar la ventana tiene que funcionar.
  private static volatile String closePolicy;
  private static volatile String titleSeen = "";
  // Lo que onReady debe hacer en el hilo de la ventana a petición de la autoprueba.
  private static final AtomicReference<Runnable> uiAction = new AtomicReference<>();
  private static volatile boolean timedOut;
  private static volatile boolean lingered;
  private static volatile long reportedAt;
  private static volatile long watchEndedAt;
  private static volatile boolean lingerSawClosed;
  private static final AtomicBoolean failNextOnReady = new AtomicBoolean();
  private static final AtomicInteger stuckLoads = new AtomicInteger();
  // Escenario "crash": páginas cargadas y procesos web matados.
  private static final AtomicInteger pages = new AtomicInteger();
  private static final AtomicInteger killed = new AtomicInteger();
  // Escenarios "early-crash": veces que se pidió la página inicial.
  private static final AtomicInteger indexLoads = new AtomicInteger();
  // Escenario "big".
  private static final int BIG_SIZE = 8 << 20;
  private static volatile boolean bigPassed;
  // Escenarios "reload-slow", "reload-stuck" y "crash-stuck": cambiar de página con 8 cargas en curso.
  private static final AtomicInteger heldLoads = new AtomicInteger();
  private static volatile long replacedAt;
  private static volatile long replacedInMillis = -1;

  private Main() {}

  public static void main(String[] args) throws IOException {
    EridLog.capture();
    var ending = System.getenv("ERID_SELF_TEST");
    boolean selfTest = ending != null;
    closePolicy = selfTest ? "veto" : "allow";
    var exitFrom = System.getenv("ERID_EXIT_FROM");
    var scenario = System.getenv("ERID_SCENARIO");
    if (scenario != null && scenario.startsWith("clipboard-")) {
      ClipboardScenario.run(scenario);
      return;
    }
    // Dos servidores locales: uno ajeno y otro que la política permite en CONNECT e IMAGE.
    var foreign = selfTest ? testServer(foreignHits) : null;
    var allowed = selfTest ? testServer(allowedHits) : null;
    var policy = ContentSecurity.strict();
    boolean policyApiPassed = true;
    if (selfTest) {
      policyApiPassed = PolicyChecks.run();
      policy = policy.allow(Resource.CONNECT, origin(allowed)).allow(Resource.IMAGE, origin(allowed));
    }
    var devServer = System.getenv("ERID_DEV_SERVER");
    var config = selfTest
        ? "{\"foreign\":\"" + origin(foreign) + "/\",\"allowed\":\"" + origin(allowed)
            + "/\",\"devServer\":" + (devServer == null ? "null" : "\"" + devServer + "\"") + "}"
        : scenario != null ? "{\"scenario\":\"" + scenario + "\"}" : "null";
    var watchdog = new AtomicInteger();

    var application = Application.builder("dev.erid.demo")
        .window(new WindowConfig("Erid · demo", 720, 520, true, selfTest))
        .assets("early-crash".equals(scenario) ? slowStart(classpath("/web"))
            : selfTest ? withTestAssets(classpath("/web")) : classpath("/web"))
        .contentSecurity(policy)
        // Solo para la prueba a mano: ERID_CLIPBOARD_READ=1 con el escenario "clipboard".
        .permissions("clipboard".equals(scenario) && "1".equals(System.getenv("ERID_CLIPBOARD_READ"))
            ? Permissions.none().allow(Capability.CLIPBOARD_READ) : Permissions.none())
        .command("config", _ -> config)
        .command("eridLog", call ->
            Long.toString(EridLog.count(call.argsJson().replace("\"", ""))))
        // Escenario "foreign-origin".
        .command("slowForeign", _ -> ForeignOrigin.slow())
        .command("leaveOrigin", call -> ui(() -> ForeignOrigin.leave(call.window())))
        .command("foreignMark", _ -> {
          ForeignOrigin.MARKED.set(true);
          return null;
        })
        // framework/measure.py cronometra hasta esta línea.
        .command("firstFrame", _ -> {
          System.out.println("READY");
          System.out.flush();
          if ("command".equals(exitFrom)) {
            exitNow();
          }
          return null;
        })
        // Un comando que no termina a tiempo cuando llega SIGTERM.
        .command("longTask", _ -> {
          System.out.println("LONG");
          System.out.flush();
          Thread.sleep(20_000);
          return null;
        })
        // Cuántos de los 60 assets grandes llegaron enteros, y la memoria máxima del proceso.
        .command("bigDone", call -> {
          bigPassed = check("60 assets de 8 MB a la vez", call.argsJson().equals("60"),
              call.argsJson() + " de 60");
          Files.readAllLines(Path.of("/proc/self/status")).stream()
              .filter(line -> line.startsWith("VmHWM"))
              .forEach(line -> System.out.println("PICO " + line.replaceAll("\\s+", " ")));
          call.window().close();
          return null;
        })
        // Devuelve el número de página, contando desde 1.
        .command("page", _ -> Integer.toString(pages.incrementAndGet()))
        // Espera a que las 8 cargas estén dentro del AssetLoader y entonces cambia de página.
        .command("replacePage", _ -> {
          while (heldLoads.get() < 8) {
            Thread.sleep(10);
          }
          replacedAt = System.nanoTime();
          if ("crash-stuck".equals(scenario)) {
            killWebProcess();
          }
          return null;
        })
        // Portapapeles: la página pide la acción y luego llama a ready(), y onReady la ejecuta.
        .command("seedClipboard", _ -> ui(() -> Gtk.setClipboard(CLIPBOARD_SENTINEL)))
        .command("scriptClipboard",
            call -> ui(() -> Gtk.allowScriptClipboard(call.argsJson().equals("true"))))
        .command("editing",
            call -> ui(() -> Gtk.editingCommand(call.argsJson().replace("\"", ""))))
        // El evento se entrega evaluando JavaScript, que WebKit trata como un gesto del usuario.
        .command("gesture", call -> {
          call.window().emit("gesture", "null");
          return null;
        })
        // Escenario "clipboard": deja en el terminal lo que el script consiguió leer.
        .command("print", call -> {
          System.out.println(call.argsJson());
          return null;
        })
        .command("echo", Command.Invocation::argsJson)
        .command("nothing", _ -> null)
        .command("notJson", _ -> "esto no es JSON")
        .command("foreignHits", _ -> Integer.toString(foreignHits.get()))
        .command("allowedHits", _ -> Integer.toString(allowedHits.get()))
        .command("expected", _ -> {
          throw new CommandException("division_by_zero", "no se puede dividir entre cero");
        })
        .command("unexpected", _ -> {
          throw new IllegalStateException("detalle-secreto");
        })
        .command("emitBeforeReady", call -> {
          call.window().emit("early", "\"antes de ready\"");
          return null;
        })
        .command("progress", call -> {
          for (int i = 1; i <= 50; i++) {
            call.window().emit("progress", Integer.toString(i));
          }
          return "\"fin\"";
        })
        .command("report", call -> {
          reportedAt = System.nanoTime();
          var report = call.argsJson();
          passed = !report.contains("FALLO");
          System.out.println(report.substring(1, report.length() - 1).replace("\\n", "\n"));
          if (!ending.equals("user") && !ending.equals("error") && !ending.equals("return-user")) {
            call.window().close();
          } else {
            closePolicy = ending.equals("error") ? "throw" : "allow";
            userCloseRequested.set(true);
          }
          return null;
        })
        // Modo desarrollo: cambia archivos que la página tiene cargados, para probar HMR.
        .command("editProbe", call -> {
          var directory = Path.of(System.getenv("ERID_PROBE"));
          var broken = "\n<<<\n";
          switch (call.argsJson()) {
            case "\"label\"" -> edit(directory.resolve("Probe.tsx"), "rev 1", "rev 2");
            case "\"style\"" -> edit(directory.resolve("probe.css"), "1, 2, 3", "4, 5, 6");
            case "\"break\"" -> Files.writeString(
                directory.resolve("Probe.tsx"), broken, StandardOpenOption.APPEND);
            case "\"repair\"" -> edit(directory.resolve("Probe.tsx"), broken, "");
            default -> throw new CommandException("unknown_step", call.argsJson());
          }
          return null;
        })
        // Sigue en marcha cuando la ventana ya se ha cerrado.
        .command("linger", call -> {
          if (ending.equals("watch")) {
            return null;
          }
          Thread.sleep(ending.equals("stuck") ? 30_000 : 1_500);
          lingerSawClosed = call.window().isClosed();
          call.window().setTitle("tarde");
          call.window().emit("late", "null");
          lingered = true;
          return null;
        })
        .command("isClosed", call -> Boolean.toString(call.window().isClosed()))
        // Como un sondeo o una vigilancia: solo termina si la ventana avisa de que se cierra.
        .command("watch", call -> {
          while (!call.window().isClosed()) {
            Thread.sleep(20);
          }
          watchEndedAt = System.nanoTime();
          return null;
        })
        .command("nullTitle", call -> {
          try {
            call.window().setTitle(null);
            return "false";
          } catch (NullPointerException e) {
            return "true";
          }
        })
        .command("nullCode", _ -> {
          throw new CommandException(null, "detalle-secreto");
        })
        .command("failNextOnReady", _ -> {
          failNextOnReady.set(true);
          return null;
        })
        .command("setTitle", call -> {
          call.window().setTitle("Erid · título cambiado");
          return null;
        })
        .command("requestUserClose", _ -> {
          userCloseRequested.set(true);
          return null;
        })
        .command("windowState", _ ->
            "{\"title\":\"" + titleSeen + "\",\"closeChecks\":" + closeChecks.get() + "}")
        .command("slow", _ -> {
          Thread.sleep(300);
          return "\"tarde\"";
        })
        .command("flood", call -> {
          for (int i = 1; i <= 1500; i++) {
            call.window().emit("flood", Integer.toString(i));
          }
          return null;
        })
        .onCloseRequested(_ -> {
          closeChecks.incrementAndGet();
          if ("close".equals(exitFrom)) {
            exitNow();
          }
          if (closePolicy.equals("throw")) {
            throw new IllegalStateException("fallo provocado en onCloseRequested");
          }
          return closePolicy.equals("allow");
        })
        .onReady(window -> {
          if (failNextOnReady.getAndSet(false)) {
            throw new IllegalStateException("detalle-secreto");
          }
          // En "exit-user" no: un mensaje a la página justo antes de cerrar oculta el aborto al salir.
          if (!"exit-user".equals(scenario)) {
            window.emit("welcome", "{\"desde\":\"onReady\"}");
          }
          if ("crash".equals(scenario)) {
            crash(window, pages.incrementAndGet());
          } else if ("exit".equals(scenario)) {
            // Desde otro hilo y con la página ya quieta, como un comando real. Llamado aquí mismo,
            // el proceso no abortaba aunque faltara System.exit.
            Thread.ofVirtual().start(() -> {
              pause(1_000);
              window.close();
            });
          } else if ("exit-user".equals(scenario) && pages.incrementAndGet() == 2) {
            // La página llama a ready() otra vez al cabo de un segundo: entonces se cierra.
            closePolicy = "allow";
            Gtk.userClose();
          } else if (replacesPage(scenario)) {
            if (replacedAt == 0) {
              closeAfterTimeout(window);
            } else {
              replacedInMillis = (System.nanoTime() - replacedAt) / 1_000_000;
              window.close();
            }
          } else if (scenario != null && scenario.startsWith("early-crash")) {
            pages.incrementAndGet();
            window.close();
          }
          if (selfTest && watchdog.getAndIncrement() == 0) {
            closeAfterTimeout(window);
          }
          if ("foreign-origin".equals(scenario)) {
            if (ForeignOrigin.READY.getAndIncrement() == 0) {
              closeAfterTimeout(window);
            }
            var action = uiAction.getAndSet(null);
            if (action != null) {
              action.run();
            }
          }
          if ("ready".equals(exitFrom)) {
            exitNow();
          } else if ("close".equals(exitFrom)) {
            Gtk.userClose();
          }
          if (selfTest) {
            var action = uiAction.getAndSet(null);
            if (action != null) {
              action.run();
            }
            titleSeen = Gtk.title();
            if (userCloseRequested.getAndSet(false)) {
              Gtk.userClose();
            }
          }
        });
    if (devServer != null) {
      application.devServer(URI.create(devServer));
    } else if ("early-crash-dev".equals(scenario)) {
      application.devServer(URI.create(slowDevServer()));
    }
    Erid.run(application.build());

    if (replacesPage(scenario)) {
      // Con el tope compartido entre páginas tardaría 10 s, o 30 s y sin llegar a cargar.
      boolean ok = !timedOut && replacedInMillis >= 0 && replacedInMillis < 3_000;
      System.exit(check("la página nueva no espera a las cargas de la anterior (" + scenario + ")",
          ok, replacedInMillis + " ms") ? 0 : 1);
    }
    if ("foreign-origin".equals(scenario)) {
      System.exit(ForeignOrigin.passed() ? 0 : 1);
    }
    if ("big".equals(scenario)) {
      System.exit(bigPassed ? 0 : 1);
    }
    if (scenario != null && scenario.startsWith("early-crash")) {
      boolean ok = indexLoads.get() == 2 && killed.get() == 1 && pages.get() == 1;
      System.exit(check("caída antes de la primera página: se vuelve a pedir y carga", ok,
          indexLoads.get() + " peticiones, " + killed.get() + " caídas, " + pages.get() + " cargas")
          ? 0 : 1);
    }
    if ("crash".equals(scenario)) {
      // Se cargó, se recargó una vez y la segunda caída cerró la ventana.
      boolean ok = !timedOut && pages.get() == 2 && killed.get() == 2;
      System.exit(check("caída del proceso web: recarga una vez y a la segunda cierra", ok,
          pages.get() + " páginas, " + killed.get() + " caídas" + (timedOut ? ", sin cerrar" : ""))
          ? 0 : 1);
    }

    if (foreign != null) {
      foreign.stop(0);
      allowed.stop(0);
      System.out.println("peticiones al servidor ajeno: " + foreignHits.get());
      // Con "program" close() no consulta: queda la única consulta del cierre vetado.
      int expectedChecks = switch (ending) {
        case "dev" -> 0;
        case "program", "return", "stuck", "watch" -> 1;
        // "user", "error" y "return-user": el veto y después el cierre definitivo.
        default -> 2;
      };
      boolean closedWell = !timedOut && closeChecks.get() == expectedChecks;
      System.out.println((closedWell ? "OK    " : "FALLO ") + "cierre '" + ending + "' -> "
          + closeChecks.get() + " consultas");
      boolean waited = true;
      if (!ending.equals("dev")) {
        long millis = (System.nanoTime() - reportedAt) / 1_000_000;
        long watched = (watchEndedAt - reportedAt) / 1_000_000;
        waited = check("isClosed() termina un comando en bucle", watchEndedAt != 0 && watched < 1_000,
            watchEndedAt == 0 ? "no terminó" : watched + " ms");
        waited &= switch (ending) {
          case "watch" -> check("con solo el bucle, el cierre no agota el plazo", millis < 2_000,
              millis + " ms");
          case "stuck" -> check("el cierre no espera más de 5 s",
              !lingered && millis >= 4_900 && millis < 9_000, millis + " ms");
          default -> check("el cierre espera al comando en curso, que ve isClosed()",
              lingered && lingerSawClosed, millis + " ms");
        };
        // El proceso tiene que salir limpio con esa carga sin terminar (lo verifica run-tests.sh).
        waited &= check("se cierra con un asset aún en carga", stuckLoads.get() == 1,
            stuckLoads.get() + " pendiente");
      }
      boolean success =
          passed && policyApiPassed && closedWell && waited && foreignHits.get() == 0;
      // Los modos "return*" siguen hasta la salida normal de abajo: es lo que se prueba.
      if (!success || !ending.startsWith("return")) {
        System.exit(success ? 0 : 1);
      }
    }
    // Solo para el control negativo de los escenarios "exit": sin la mitigación deben fallar.
    if (scenario != null && scenario.startsWith("exit") && System.getenv("ERID_SKIP_EXIT") != null) {
      System.out.println("sin System.exit");
      return;
    }
    // Provisional: sin esto, en la JVM el proceso puede abortar al salir (ver Erid.run).
    System.exit(0);
  }

  private static String ui(Runnable action) {
    uiAction.set(action);
    return null;
  }

  private static boolean replacesPage(String scenario) {
    return scenario != null && (scenario.startsWith("reload-") || scenario.equals("crash-stuck"));
  }

  static boolean check(String name, boolean ok, String seen) {
    System.out.println((ok ? "OK    " : "FALLO ") + name + " -> " + seen);
    return ok;
  }

  private static void exitNow() {
    System.out.println("EXIT " + System.currentTimeMillis());
    System.out.flush();
    System.exit(0);
  }

  private static void edit(Path file, String from, String to) throws IOException {
    Files.writeString(file, Files.readString(file).replace(from, to));
  }

  /** Mata el proceso web de la página recién cargada. */
  private static void crash(Window window, int page) {
    if (page == 1) {
      closeAfterTimeout(window);
    }
    Thread.ofVirtual().start(() -> {
      try {
        // En la segunda página se deja que terminen las cargas que sobrevivieron a la primera.
        Thread.sleep(page == 1 ? 0 : 1_500);
      } catch (InterruptedException e) {
        return;
      }
      killWebProcess();
    });
  }

  static void killWebProcess() {
    var processes = ProcessHandle.current().descendants().filter(Main::isWebProcess).toList();
    if (!processes.isEmpty()) {
      killed.incrementAndGet();
      processes.forEach(ProcessHandle::destroyForcibly);
    }
  }

  /** La página inicial tarda 2 s; la primera vez el proceso web muere a los 0,7 s. */
  private static void startPage() {
    if (indexLoads.incrementAndGet() == 1) {
      Thread.ofVirtual().start(() -> {
        pause(700);
        killWebProcess();
        // Sin página no hay Window con que cerrar: si no vuelve a cargar, se sale.
        pause(15_000);
        System.out.println("FALLO la página no llegó a cargar: " + indexLoads.get() + " peticiones");
        System.exit(1);
      });
    }
    pause(2_000);
  }

  private static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /**
   * Autoprueba. Delante de la interfaz mete un {@code <script>} clásico que, con la primera carga sin
   * terminar, anota si "paste" y "copy" funcionan: no hay gesto del usuario, así que solo con acceso
   * concedido. Y sirve bajo {@code /types/} un archivo de cada extensión, para mirar sus cabeceras.
   */
  private static AssetLoader withTestAssets(AssetLoader assets) {
    return path -> {
      if (path.equals("/clipboard-probe.js")) {
        return Optional.of(script("window.pasteAtLoad = document.execCommand('paste');"
            + "const t = document.body.appendChild(document.createElement('textarea'));"
            + "t.value = 'escrito-sin-gesto'; t.select();"
            + "window.copyAtLoad = document.execCommand('copy'); t.remove()"));
      }
      if (path.startsWith("/types/")) {
        var extension = path.substring(path.lastIndexOf('.') + 1);
        // Cada script deja su marca: el de tipo desconocido no debe llegar a ponerla.
        var body = ("window['ran_" + extension + "'] = true").getBytes(StandardCharsets.UTF_8);
        return Optional.of(
            new Asset(TYPES.get(extension), () -> new ByteArrayInputStream(body)));
      }
      var asset = assets.load(path);
      if (!path.equals("/index.html") || asset.isEmpty()) {
        return asset;
      }
      try (var body = asset.get().body().open()) {
        // En <body>: el script clásico se ejecuta al momento y necesita document.body.
        var html = new String(body.readAllBytes(), StandardCharsets.UTF_8)
            .replace("<body>", "<body><script src=\"/clipboard-probe.js\"></script>");
        return Optional.of(new Asset("text/html",
            () -> new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8))));
      }
    };
  }

  private static Asset script(String code) {
    return new Asset("text/javascript",
        () -> new ByteArrayInputStream(code.getBytes(StandardCharsets.UTF_8)));
  }

  private static AssetLoader slowStart(AssetLoader assets) {
    return path -> {
      if (path.equals("/index.html")) {
        startPage();
      }
      return assets.load(path);
    };
  }

  /** Hace de servidor de Vite con la misma demora; la página solo avisa de que cargó. */
  private static String slowDevServer() throws IOException {
    var server = HttpServer.create(
        new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    server.setExecutor(task -> Thread.ofVirtual().start(task));
    server.createContext("/", exchange -> {
      if (!exchange.getRequestURI().getPath().equals("/")) {
        exchange.sendResponseHeaders(404, -1);
        exchange.close();
        return;
      }
      startPage();
      var body = "<script>window.__eridPost('hello');window.__eridPost('ready')</script>".getBytes();
      exchange.getResponseHeaders().add("Content-Type", "text/html");
      exchange.sendResponseHeaders(200, body.length);
      try (var out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    server.start();
    return origin(server);
  }

  private static boolean isWebProcess(ProcessHandle process) {
    try {
      // El núcleo recorta el nombre a 15 caracteres.
      return Files.readString(Path.of("/proc/" + process.pid() + "/comm")).startsWith("WebKitWebProces");
    } catch (IOException e) {
      return false;
    }
  }

  private static void closeAfterTimeout(Window window) {
    Thread.ofPlatform().daemon().start(() -> {
      try {
        Thread.sleep(45_000);
      } catch (InterruptedException e) {
        return;
      }
      timedOut = true;
      System.out.println("FALLO la autoprueba no terminó");
      window.close();
    });
  }

  private static HttpServer testServer(AtomicInteger hits) throws IOException {
    var server = HttpServer.create(
        new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    server.createContext("/", exchange -> {
      hits.incrementAndGet();
      var body = "<h1>página ajena</h1>".getBytes();
      exchange.getResponseHeaders().add("Content-Type", "text/html");
      // Sin esto CORS impediría leer la respuesta aunque la política permita pedirla.
      exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "erid://localhost");
      exchange.sendResponseHeaders(200, body.length);
      try (var out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    server.start();
    return server;
  }

  private static String origin(HttpServer server) {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  private static void sleep(long millis) throws IOException {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IOException(e);
    }
  }

  /** Recursos bajo {@code root}; solo extensiones conocidas, así no se sirven directorios. */
  static AssetLoader classpath(String root) {
    return path -> {
      // Casos que solo provoca la autoprueba.
      if (path.equals("/big.bin")) {
        return Optional.of(new Asset(null, () -> new ByteArrayInputStream(new byte[BIG_SIZE])));
      }
      // Cargas que ocupan un hueco: una tarda 10 s y la otra no termina mientras dura la prueba.
      if (path.equals("/ten.bin") || path.equals("/hang.bin")) {
        heldLoads.incrementAndGet();
        sleep(path.equals("/ten.bin") ? 10_000 : 60_000);
        return Optional.empty();
      }
      if (path.equals("/stuck.bin")) {
        stuckLoads.incrementAndGet();
        sleep(30_000);
        return Optional.empty();
      }
      if (path.equals("/slow.bin")) {
        sleep(1_000);
        return Optional.of(new Asset(null, () -> new ByteArrayInputStream(new byte[] {1})));
      }
      if (path.equals("/boom.js")) {
        throw new AssertionError("fallo provocado en AssetLoader");
      }
      if (path.equals("/sin-tipo.bin")) {
        return Optional.of(new Asset(null, () -> new ByteArrayInputStream(new byte[] {1})));
      }
      var type = TYPES.get(path.substring(path.lastIndexOf('.') + 1));
      URL url = type == null ? null : Main.class.getResource(root + path);
      return Optional.ofNullable(url).map(found -> new Asset(type, found::openStream));
    };
  }
}
