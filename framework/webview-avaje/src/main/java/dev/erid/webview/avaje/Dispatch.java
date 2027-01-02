package dev.erid.webview.avaje;

import dev.erid.webview.Capability;
import dev.erid.webview.Permissions;
import java.util.Set;

/** Qué hacer con un mensaje de la página (ADR 0003). Sin GTK ni estado. */
final class Dispatch {

  /** El único comando {@code erid:*} que existe. */
  static final String READ_CLIPBOARD = "erid:clipboard.readText";

  private static final int MAX_LOGGED = 64;

  private Dispatch() {}

  sealed interface Action {}

  record Load() implements Action {}

  record Ready() implements Action {}

  record Run(String id, String name, String args) implements Action {}

  record ReadClipboard(String id) implements Action {}

  /**
   * @param id la llamada que hay que rechazar, o null si no hay a quién responder (entonces
   *     {@code code} y {@code message} también son null)
   * @param log una línea ya saneada
   */
  record Reject(String id, String code, String message, String log) implements Action {}

  static Action decide(Message message, Set<String> commands, Permissions permissions) {
    return switch (message) {
      case Message.Hello() -> new Load();
      case Message.Ready() -> new Ready();
      case Message.Invoke(var id, var name, var args) -> {
        // Los erid:* son de Erid: nunca se buscan entre los de la aplicación. La capacidad se
        // comprueba en cada llamada.
        if (name.equals(READ_CLIPBOARD)) {
          if (permissions.allows(Capability.CLIPBOARD_READ)) {
            yield new ReadClipboard(id);
          }
          yield new Reject(id, "permission_denied", "permiso no concedido",
              "permiso no concedido: " + READ_CLIPBOARD);
        }
        if (!name.startsWith("erid:") && commands.contains(name)) {
          yield new Run(id, name, args);
        }
        var text = "comando no registrado: " + clean(name);
        yield new Reject(id, "unknown_command", text, text);
      }
      case Message.Malformed(var id) -> id == null
          ? new Reject(null, null, null, "mensaje mal formado")
          : new Reject(id, "internal", "error interno", "llamada mal formada");
    };
  }

  /**
   * Texto de la página apto para una línea de log: sin controles, separadores de línea, caracteres
   * de formato (incluidas las marcas de dirección) ni subrogados sueltos, y recortado.
   */
  static String clean(String text) {
    var out = new StringBuilder();
    int count = 0;
    for (int i = 0; i < text.length(); ) {
      if (count++ == MAX_LOGGED) {
        return out.append('…').toString();
      }
      int code = text.codePointAt(i);
      i += Character.charCount(code);
      boolean unsafe = Character.isISOControl(code) || switch (Character.getType(code)) {
        case Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
            Character.SURROGATE -> true;
        default -> false;
      };
      out.appendCodePoint(unsafe ? '\uFFFD' : code);
    }
    return out.toString();
  }
}
