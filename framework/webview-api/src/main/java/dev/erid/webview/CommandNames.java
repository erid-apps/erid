package dev.erid.webview;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Reglas de los nombres de comando de la aplicación (ADR 0003). */
final class CommandNames {

  private static final String RESERVED = "erid:";
  private static final Pattern FORMAT = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]{0,63}");

  private CommandNames() {}

  static void check(String name, Command command) {
    Objects.requireNonNull(name, "nombre de comando nulo");
    Objects.requireNonNull(command, () -> "comando nulo: " + name);
    // Antes del patrón, que ya excluye ':': así el mensaje dice por qué. Sin distinguir mayúsculas.
    if (name.regionMatches(true, 0, RESERVED, 0, RESERVED.length())) {
      throw new IllegalArgumentException("el prefijo erid: está reservado: " + name);
    }
    if (!FORMAT.matcher(name).matches()) {
      throw new IllegalArgumentException("nombre de comando no válido: '" + name + "'");
    }
  }

  /** Valida cada entrada y devuelve una copia inmutable. */
  static Map<String, Command> copy(Map<String, Command> commands) {
    Objects.requireNonNull(commands, "commands").forEach(CommandNames::check);
    return Map.copyOf(commands);
  }
}
