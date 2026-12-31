package dev.erid.webview.avaje;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que la página envía por el puente: un array JSON de cadenas y nada más, con la longitud exacta
 * de cada tipo. Sin recursión y en tiempo lineal: los argumentos pueden ser grandes.
 */
sealed interface Message {

  record Hello() implements Message {}

  record Ready() implements Message {}

  record Invoke(String id, String name, String args) implements Message {}

  /** @param callId el de la llamada, si el mensaje empezaba por {@code "invoke", id}; si no, null */
  record Malformed(String callId) implements Message {}

  /** Un id más largo no se devuelve a la página desde un mensaje mal formado. El SDK usa 36. */
  int MAX_MALFORMED_ID = 128;

  static Message parse(String json) {
    var values = new ArrayList<String>(4);
    if (read(json, values)) {
      var type = values.isEmpty() ? "" : values.getFirst();
      if (values.size() == 1 && type.equals("hello")) {
        return new Hello();
      }
      if (values.size() == 1 && type.equals("ready")) {
        return new Ready();
      }
      if (values.size() == 4 && type.equals("invoke")) {
        return new Invoke(values.get(1), values.get(2), values.get(3));
      }
    }
    boolean call = values.size() >= 2 && values.getFirst().equals("invoke")
        && values.get(1).length() <= MAX_MALFORMED_ID;
    return new Malformed(call ? values.get(1) : null);
  }

  /**
   * Añade a {@code values} las cadenas leídas. Devuelve false si el texto no es un array de cadenas
   * o tiene más de cuatro; lo leído hasta ahí queda en la lista.
   */
  private static boolean read(String json, List<String> values) {
    int i = skip(json, 0);
    if (i == json.length() || json.charAt(i) != '[') {
      return false;
    }
    i = skip(json, i + 1);
    if (i < json.length() && json.charAt(i) == ']') {
      return skip(json, i + 1) == json.length();
    }
    while (values.size() < 4) {
      if (i == json.length() || json.charAt(i) != '"') {
        return false;
      }
      var value = new StringBuilder();
      i = string(json, i + 1, value);
      if (i < 0) {
        return false;
      }
      values.add(value.toString());
      i = skip(json, i);
      if (i == json.length()) {
        return false;
      }
      char next = json.charAt(i);
      if (next == ']') {
        return skip(json, i + 1) == json.length();
      }
      if (next != ',') {
        return false;
      }
      i = skip(json, i + 1);
    }
    return false;
  }

  /** Lee desde después de la comilla. Devuelve la posición tras la de cierre, o -1 si no es válida. */
  private static int string(String json, int i, StringBuilder out) {
    while (i < json.length()) {
      char c = json.charAt(i++);
      if (c == '"') {
        return i;
      }
      if (c < 0x20) {
        return -1;
      }
      if (c != '\\') {
        out.append(c);
        continue;
      }
      if (i == json.length()) {
        return -1;
      }
      switch (json.charAt(i++)) {
        case '"' -> out.append('"');
        case '\\' -> out.append('\\');
        case '/' -> out.append('/');
        case 'b' -> out.append('\b');
        case 'f' -> out.append('\f');
        case 'n' -> out.append('\n');
        case 'r' -> out.append('\r');
        case 't' -> out.append('\t');
        case 'u' -> {
          if (i + 4 > json.length()) {
            return -1;
          }
          int code = 0;
          for (int end = i + 4; i < end; i++) {
            int digit = hex(json.charAt(i));
            if (digit < 0) {
              return -1;
            }
            code = code * 16 + digit;
          }
          out.append((char) code);
        }
        default -> {
          return -1;
        }
      }
    }
    return -1;
  }

  /** Solo ASCII: {@link Character#digit} admite también cifras de otros alfabetos. */
  private static int hex(char c) {
    if (c >= '0' && c <= '9') {
      return c - '0';
    }
    if (c >= 'a' && c <= 'f') {
      return c - 'a' + 10;
    }
    return c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
  }

  /** Los cuatro espacios en blanco de JSON. */
  private static int skip(String json, int i) {
    while (i < json.length() && " \t\n\r".indexOf(json.charAt(i)) >= 0) {
      i++;
    }
    return i;
  }
}
