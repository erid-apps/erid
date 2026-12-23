package dev.erid.demo;

import com.sun.net.httpserver.HttpServer;
import dev.erid.webview.Application;
import dev.erid.webview.Asset;
import dev.erid.webview.AssetLoader;
import dev.erid.webview.Command;
import dev.erid.webview.CommandException;
import dev.erid.webview.Erid;
import dev.erid.webview.Window;
import dev.erid.webview.WindowConfig;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Aplicación de prueba. Con ERID_SELF_TEST la interfaz se prueba a sí misma, informa y cierra;
 * además se abre un servidor local que hace de "página ajena" y cuenta las visitas.
 */
public final class Main {

  private static final Map<String, String> TYPES = Map.of(
      "html", "text/html", "js", "text/javascript", "css", "text/css");

  private static final AtomicInteger foreignHits = new AtomicInteger();
  private static volatile boolean passed;

  private Main() {}

  public static void main(String[] args) throws IOException {
    boolean selfTest = System.getenv("ERID_SELF_TEST") != null;
    var foreign = selfTest ? foreignServer() : null;
    var foreignUrl = foreign == null ? "" : "http://127.0.0.1:" + foreign.getAddress().getPort() + "/";
    var watchdog = new AtomicInteger();

    Erid.run(Application.builder("dev.erid.demo")
        .window(new WindowConfig("Erid · demo", 720, 520, true, selfTest))
        .assets(classpath("/web"))
        .command("config", _ -> selfTest ? "\"" + foreignUrl + "\"" : "null")
        .command("echo", Command.Invocation::argsJson)
        .command("nothing", _ -> null)
        .command("notJson", _ -> "esto no es JSON")
        .command("foreignHits", _ -> Integer.toString(foreignHits.get()))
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
          var report = call.argsJson();
          passed = !report.contains("FALLO");
          System.out.println(report.substring(1, report.length() - 1).replace("\\n", "\n"));
          call.window().close();
          return null;
        })
        .onReady(window -> {
          window.emit("welcome", "{\"desde\":\"onReady\"}");
          if (selfTest && watchdog.getAndIncrement() == 0) {
            closeAfterTimeout(window);
          }
        })
        .build());

    if (foreign != null) {
      foreign.stop(0);
      System.out.println("peticiones al servidor ajeno: " + foreignHits.get());
      System.exit(passed && foreignHits.get() == 0 ? 0 : 1);
    }
  }

  private static void closeAfterTimeout(Window window) {
    Thread.ofPlatform().daemon().start(() -> {
      try {
        Thread.sleep(25_000);
      } catch (InterruptedException e) {
        return;
      }
      System.out.println("FALLO la autoprueba no terminó");
      window.close();
    });
  }

  private static HttpServer foreignServer() throws IOException {
    var server = HttpServer.create(
        new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    server.createContext("/", exchange -> {
      foreignHits.incrementAndGet();
      var body = "<h1>página ajena</h1>".getBytes();
      exchange.getResponseHeaders().add("Content-Type", "text/html");
      exchange.sendResponseHeaders(200, body.length);
      try (var out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    server.start();
    return server;
  }

  /** Recursos bajo {@code root}; solo extensiones conocidas, así no se sirven directorios. */
  private static AssetLoader classpath(String root) {
    return path -> {
      var type = TYPES.get(path.substring(path.lastIndexOf('.') + 1));
      URL url = type == null ? null : Main.class.getResource(root + path);
      return Optional.ofNullable(url).map(found -> new Asset(type, -1, found::openStream));
    };
  }
}
