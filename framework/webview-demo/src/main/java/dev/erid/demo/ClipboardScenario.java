package dev.erid.demo;

import dev.erid.webview.Application;
import dev.erid.webview.Capability;
import dev.erid.webview.Erid;
import dev.erid.webview.Permissions;
import dev.erid.webview.Window;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Escenarios de {@code erid:clipboard.readText}. "clipboard-read" concede la capacidad y prueba la
 * lectura; "clipboard-owner" es otro proceso que ocupa el portapapeles, como otra aplicación, y que
 * el primero puede congelar. <b>Escriben en el portapapeles del escritorio.</b>
 */
final class ClipboardScenario {

  private static final String SENTINEL = "erid-centinela-ñ-\uD83D\uDE80";
  private static final int MAX = 1 << 20;
  private static final int LARGE = 200_000;

  private static final AtomicReference<Runnable> UI = new AtomicReference<>();
  private static final AtomicInteger PAGES = new AtomicInteger();
  private static final AtomicBoolean PASSED = new AtomicBoolean();
  private static volatile Process owner;

  private ClipboardScenario() {}

  static void run(String scenario) {
    if (scenario.equals("clipboard-owner")) {
      own(System.getenv("ERID_OWNER"));
    } else {
      read(scenario);
    }
  }

  private static void read(String scenario) {
    Runtime.getRuntime().addShutdownHook(new Thread(ClipboardScenario::stopOwner));
    var watchdog = new AtomicBoolean();
    var application = base(scenario)
        .permissions(Permissions.none().allow(Capability.CLIPBOARD_READ))
        // Número de carga de la página: sobrevive a recargas y a la caída del proceso web.
        .command("phase", _ -> Integer.toString(PAGES.incrementAndGet()))
        .command("owner", call -> {
          var kind = call.argsJson().replace("\"", "");
          stopOwner();
          if (!kind.equals("none")) {
            startOwner(kind);
          }
          // Que llegue el aviso de cambio de dueño a este proceso.
          Thread.sleep(500);
          return null;
        })
        .command("signal", call -> {
          var signal = call.argsJson().replace("\"", "");
          new ProcessBuilder("kill", "-" + signal, Long.toString(owner.pid())).start().waitFor();
          return null;
        })
        // Contenido propio: GDK lo entrega sin pasar por el servidor gráfico.
        .command("local", call -> {
          var kind = call.argsJson().replace("\"", "");
          UI.set(() -> offer(kind));
          return null;
        })
        .command("killWeb", _ -> {
          Thread.sleep(300);
          Main.killWebProcess();
          return null;
        })
        .command("closeSoon", call -> {
          Thread.sleep(500);
          call.window().close();
          return null;
        })
        .command("result", call -> {
          System.out.println(call.argsJson().replaceAll("^\"|\"$", ""));
          return null;
        })
        // La última página anuncia que hasta aquí todo fue bien.
        .command("passed", call -> {
          PASSED.set(call.argsJson().equals("true")
              && Main.check("portapapeles: el log no contiene lo leído",
                  EridLog.count("centinela") == 0, EridLog.count("centinela") + " líneas"));
          return null;
        })
        .onReady(window -> {
          if (watchdog.compareAndSet(false, true)) {
            closeLater(window, 80_000);
          }
          var action = UI.getAndSet(null);
          if (action != null) {
            action.run();
          }
        })
        .build();
    Erid.run(application);
    System.exit(PASSED.get() ? 0 : 1);
  }

  private static void own(String kind) {
    Erid.run(base("clipboard-owner")
        .onReady(window -> {
          offer(kind);
          System.out.println("OWNING");
          System.out.flush();
          // Por si quien lo lanzó muere sin pararlo.
          closeLater(window, 90_000);
        })
        .build());
    System.exit(0);
  }

  /** En el hilo de la ventana. */
  private static void offer(String kind) {
    switch (kind) {
      case "text" -> Gtk.setClipboard(SENTINEL);
      case "empty" -> Gtk.setClipboard("");
      // Varios bloques del lector, por debajo de lo que X11 transfiere de una vez.
      case "large" -> Gtk.setClipboard("a".repeat(LARGE));
      case "max" -> Gtk.setClipboard("a".repeat(MAX));
      case "over" -> Gtk.setClipboard("a".repeat(MAX + 1));
      case "image" -> Gtk.setClipboard("image/png", new byte[] {1, 2, 3});
      // Solo tipo MIME, sin tipo de GDK: así copia WebKit con Ctrl+C.
      case "bytes" -> Gtk.setClipboard("text/plain;charset=utf-8",
          SENTINEL.getBytes(StandardCharsets.UTF_8));
      case "invalid" ->
          Gtk.setClipboard("text/plain;charset=utf-8", new byte[] {'a', (byte) 0xff, 'b'});
      default -> throw new IllegalArgumentException(kind);
    }
  }

  private static Application.Builder base(String scenario) {
    return Application.builder("dev.erid.demo")
        .assets(Main.classpath("/web"))
        .command("config", _ -> "{\"scenario\":\"" + scenario + "\"}")
        .command("firstFrame", _ -> null);
  }

  /** Este mismo programa, en JVM o nativo. */
  private static void startOwner(String kind) throws IOException {
    var info = ProcessHandle.current().info();
    var command = new ArrayList<String>();
    command.add(info.command().orElseThrow());
    command.addAll(java.util.List.of(info.arguments().orElse(new String[0])));
    var builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT);
    builder.environment().put("ERID_SCENARIO", "clipboard-owner");
    builder.environment().put("ERID_OWNER", kind);
    var process = builder.start();
    owner = process;
    var output = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    String line;
    while ((line = output.readLine()) != null) {
      if (line.equals("OWNING")) {
        return;
      }
    }
    throw new IOException("el dueño del portapapeles no arrancó");
  }

  /** SIGKILL: también para uno congelado. */
  private static void stopOwner() {
    var process = owner;
    if (process != null) {
      process.destroyForcibly();
      process.onExit().join();
      owner = null;
    }
  }

  private static void closeLater(Window window, long millis) {
    Thread.ofPlatform().daemon().start(() -> {
      try {
        Thread.sleep(millis);
      } catch (InterruptedException e) {
        return;
      }
      window.close();
    });
  }
}
