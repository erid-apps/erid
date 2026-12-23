package dev.erid.webview.avaje;

import java.util.ArrayList;
import java.util.List;

/** Lo mínimo de JSON que usa el puente: un array de cadenas de entrada y cadenas de salida (los datos de la aplicación viajan sin interpretar). */
final class Json {

  private Json() {}

  static List<String> stringArray(String json) {
    var values = new ArrayList<String>();
    int i = 0;
    while ((i = json.indexOf('"', i)) >= 0) {
      var value = new StringBuilder();
      for (i++; json.charAt(i) != '"'; i++) {
        char c = json.charAt(i);
        if (c == '\\') {
          c = json.charAt(++i);
          switch (c) {
            case 'n' -> c = '\n';
            case 't' -> c = '\t';
            case 'r' -> c = '\r';
            case 'b' -> c = '\b';
            case 'f' -> c = '\f';
            case 'u' -> {
              c = (char) Integer.parseInt(json.substring(i + 1, i + 5), 16);
              i += 4;
            }
            default -> {}
          }
        }
        value.append(c);
      }
      values.add(value.toString());
      i++;
    }
    return values;
  }

  static String quote(String value) {
    var out = new StringBuilder("\"");
    for (char c : value.toCharArray()) {
      if (c == '"' || c == '\\') {
        out.append('\\').append(c);
      } else if (c < 0x20 || c == 0x2028 || c == 0x2029 || c == '<') {
        out.append(String.format("\\u%04x", (int) c));
      } else {
        out.append(c);
      }
    }
    return out.append('"').toString();
  }
}
