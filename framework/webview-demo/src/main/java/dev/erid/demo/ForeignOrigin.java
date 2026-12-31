package dev.erid.demo;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.erid.webview.Window;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Escenario "foreign-origin": quita el bloqueo de navegación de Avaje y carga en la ventana una
 * página de otro origen, que usa el puente. Es lo que tiene que parar el control de origen.
 */
final class ForeignOrigin {

  // Sin CSP: es un servidor local de la prueba. __eridPost lo inyecta Avaje en cualquier página.
  private static final String PAGE = """
      <script>
      (async () => {
        const received = [];
        window.__eridReceive = (...parts) => received.push(parts[0]);
        let answered = 0;
        const post = (...message) => window.__eridPost(...message).then(() => answered++);
        post("hello");
        post("ready");
        post("invoke", "f1", "foreignMark", "null");
        post("no es un mensaje");
        await fetch("/loaded");
        await new Promise((resolve) => setTimeout(resolve, 1500));
        await fetch("/report?" + answered + "," + received.length);
      })();
      </script>""";

  static final CountDownLatch LOADED = new CountDownLatch(1);
  static final AtomicBoolean MARKED = new AtomicBoolean();
  static final AtomicInteger READY = new AtomicInteger();
  private static volatile Window window;
  private static volatile boolean passed;

  private ForeignOrigin() {}

  /** En el hilo de la ventana (desde onReady). */
  static void leave(Window target) {
    window = target;
    try {
      var server = HttpServer.create(
          new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
      server.setExecutor(task -> Thread.ofVirtual().start(task));
      server.createContext("/", ForeignOrigin::serve);
      server.start();
      Gtk.loadWithoutNavigationBlock("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void serve(HttpExchange exchange) throws IOException {
    var uri = exchange.getRequestURI();
    var body = new byte[0];
    if (uri.getPath().equals("/")) {
      body = PAGE.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "text/html");
    } else if (uri.getPath().equals("/loaded")) {
      // La ventana sigue "lista" por la página anterior: sin el control, esto se evaluaría.
      window.emit("fromJava", "null");
      LOADED.countDown();
    }
    exchange.sendResponseHeaders(200, body.length == 0 ? -1 : body.length);
    try (var out = exchange.getResponseBody()) {
      out.write(body);
    }
    if (uri.getPath().equals("/report")) {
      report(uri.getQuery());
    }
  }

  private static void report(String seen) {
    var parts = seen.split(",");
    var ignored = EridLog.count("mensaje ignorado: origen no válido");
    var dropped = EridLog.count("descartado: origen no válido");
    // Que Avaje responda prueba que los cuatro mensajes llegaron a Java.
    // Puede haber alguno más de la página propia: al navegar, get_uri ya muestra el destino.
    boolean ok = Main.check("origen ajeno: los mensajes llegan a Java",
        parts[0].equals("4") && ignored >= 4, parts[0] + " respondidos, " + ignored + " ignorados");
    ok &= Main.check("origen ajeno: ni onReady ni comandos",
        READY.get() == 1 && !MARKED.get(), READY.get() + " onReady, comando " + MARKED.get());
    ok &= Main.check("origen ajeno: no se evalúan respuestas ni eventos",
        parts[1].equals("0") && dropped >= 2, parts[1] + " recibidos, " + dropped + " descartados");
    passed = ok;
    window.close();
  }

  /** El comando pedido antes de salir responde cuando ya está la otra página. */
  static String slow() throws InterruptedException {
    LOADED.await(20, TimeUnit.SECONDS);
    return "\"tarde\"";
  }

  static boolean passed() {
    return passed;
  }
}
