package dev.erid.slice;

import io.avaje.webview.Webview;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Puente asíncrono. Avaje ejecuta los bindings en el hilo de la interfaz, así que el único
 * binding responde al momento y el comando corre en un hilo virtual.
 */
final class Bridge {

  /** Solo se puede invocar lo registrado aquí. */
  private static final Map<String, Function<List<String>, String>> COMMANDS = Map.of(
      "ready", _ -> ready(),
      "greet", args -> "Hola, " + args.getFirst() + ", desde Java " + Runtime.version().feature(),
      "divide", Bridge::divide,
      "slow", Bridge::slow);

  private Bridge() {}

  /** onReady se ejecuta cuando la interfaz ha pintado su primer fotograma. */
  static void install(Webview view, Runnable onReady) {
    view.bind("eridInvoke", json -> {
      var request = Json.stringArray(json);
      var id = request.get(0);
      var command = request.get(1);
      var args = request.subList(2, request.size());
      Thread.ofVirtual().start(() -> {
        run(view, id, command, args);
        if (command.equals("ready")) {
          onReady.run();
        }
      });
      return "null";
    });
  }

  private static void run(Webview view, String id, String command, List<String> args) {
    boolean ok = false;
    String value;
    try {
      var handler = COMMANDS.get(command);
      if (handler == null) {
        throw new IllegalArgumentException("comando no registrado: " + command);
      }
      value = handler.apply(args);
      ok = true;
    } catch (RuntimeException e) {
      value = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
    view.eval("window.__eridSettle(" + Json.quote(id) + "," + ok + "," + Json.quote(value) + ")");
  }

  /** La interfaz avisa de su primer fotograma; scripts/measure.py cronometra hasta esta línea. */
  private static String ready() {
    System.out.println("READY");
    System.out.flush();
    return "";
  }

  private static String divide(List<String> args) {
    int divisor = Integer.parseInt(args.get(1));
    if (divisor == 0) {
      throw new ArithmeticException("no se puede dividir entre cero");
    }
    return Integer.toString(Integer.parseInt(args.get(0)) / divisor);
  }

  private static String slow(List<String> args) {
    try {
      Thread.sleep(Long.parseLong(args.getFirst()));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return "terminado";
  }
}
