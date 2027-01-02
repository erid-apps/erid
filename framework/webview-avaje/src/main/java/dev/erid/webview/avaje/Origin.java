package dev.erid.webview.avaje;

/** Origen de la URI del documento principal (ADR 0003). Sin GTK ni estado. */
final class Origin {

  private Origin() {}

  /** WebKit deja la URI nula o vacía mientras no hay documento, como entre una caída y la recarga. */
  static boolean absent(String uri) {
    return uri == null || uri.isEmpty();
  }

  /**
   * Si el esquema, el host y el puerto de {@code uri} son los de {@code expected}, que va en
   * minúsculas. No interpreta la URI entera: la ruta y la consulta pueden traer caracteres que
   * {@link java.net.URI} rechazaría. Ante cualquier duda devuelve false.
   */
  static boolean matches(String uri, String expected) {
    if (uri == null) {
      return false;
    }
    int scheme = uri.indexOf("://");
    if (scheme <= 0) {
      return false;
    }
    int end = scheme + 3;
    while (end < uri.length() && "/?#".indexOf(uri.charAt(end)) < 0) {
      end++;
    }
    if (end == scheme + 3) {
      return false;
    }
    var origin = new StringBuilder(end);
    for (int i = 0; i < end; i++) {
      char c = uri.charAt(i);
      // Espacios, controles, no ASCII, '\' y usuario: nada de eso está en un origen propio.
      if (c <= ' ' || c >= 0x7f || c == '\\' || c == '@') {
        return false;
      }
      origin.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
    }
    return expected.contentEquals(origin);
  }
}
