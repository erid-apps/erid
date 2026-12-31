package dev.erid.webview;

import static dev.erid.webview.ApiUnitChecks.check;
import static dev.erid.webview.ApiUnitChecks.equal;
import static dev.erid.webview.ApiUnitChecks.throwing;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Nombres de comando (ADR 0003), por el Builder y por el constructor público. */
final class PermissionChecks {

  private static final Command NOTHING = _ -> null;

  private PermissionChecks() {}

  static void run() {
    for (var name : List.of("a", "Z", "echo", "a.b-c_d9", "erid", "erid.x", "a".repeat(64))) {
      equal("nombre válido por Builder: " + name, true,
          builder().command(name, NOTHING).build().commands().containsKey(name));
      equal("nombre válido por constructor: " + name, true,
          direct(Map.of(name, NOTHING)).commands().containsKey(name));
    }
    for (var name : Arrays.asList("", "1a", ".a", "-a", "_a", "a b", "a:b", "a/b", "a\n", "a\u0000",
        "ñ", "aé", "a".repeat(65), "erid:x", "ERID:x", "Erid:clipboard.readText")) {
      var shown = name.replace("\n", "\\n").replace("\0", "\\0");
      throwing("nombre rechazado por Builder: '" + shown + "'", IllegalArgumentException.class,
          () -> builder().command(name, NOTHING));
      throwing("nombre rechazado por constructor: '" + shown + "'", IllegalArgumentException.class,
          () -> direct(Map.of(name, NOTHING)));
    }
    reserved("Builder", () -> builder().command("Erid:x", NOTHING));
    reserved("constructor", () -> direct(Map.of("erid:x", NOTHING)));

    var nullName = new HashMap<String, Command>();
    nullName.put(null, NOTHING);
    var nullCommand = new HashMap<String, Command>();
    nullCommand.put("a", null);
    throwing("nombre nulo por Builder", NullPointerException.class,
        () -> builder().command(null, NOTHING));
    throwing("comando nulo por Builder", NullPointerException.class,
        () -> builder().command("a", null));
    throwing("nombre nulo por constructor", NullPointerException.class, () -> direct(nullName));
    throwing("comando nulo por constructor", NullPointerException.class, () -> direct(nullCommand));
    throwing("mapa nulo por constructor", NullPointerException.class, () -> direct(null));
    throwing("nombre repetido", IllegalArgumentException.class,
        () -> builder().command("a", NOTHING).command("a", NOTHING));
    equal("mayúsculas y minúsculas son comandos distintos", 2,
        builder().command("a", NOTHING).command("A", NOTHING).build().commands().size());

    var mutable = new HashMap<String, Command>();
    mutable.put("a", NOTHING);
    var application = direct(mutable);
    mutable.put("erid:x", NOTHING);
    equal("el constructor copia el mapa", List.of("a"), List.copyOf(application.commands().keySet()));
    throwing("el mapa de Application es inmutable", UnsupportedOperationException.class,
        () -> application.commands().put("b", NOTHING));
  }

  private static void reserved(String path, Runnable action) {
    try {
      action.run();
      check("mensaje de prefijo reservado por " + path, false, "no lanzó");
    } catch (IllegalArgumentException e) {
      check("mensaje de prefijo reservado por " + path, e.getMessage().contains("reservado"),
          e.getMessage());
    }
  }

  private static Application.Builder builder() {
    return Application.builder("dev.erid.demo").assets(_ -> Optional.empty());
  }

  private static Application direct(Map<String, Command> commands) {
    var base = builder().build();
    return new Application(base.id(), base.window(), base.assets(), base.contentSecurity(),
        base.devServer(), commands, base.onReady(), base.onCloseRequested());
  }
}
