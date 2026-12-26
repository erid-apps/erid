package dev.erid.webview.avaje;

import dev.erid.webview.Asset;

/**
 * Reglas de {@code erid://} sin FFM, aparte de {@link Linux} para probarlas sin GTK ni WebKit.
 * {@code Linux.ORIGIN} es una constante: usarla no inicializa esa clase.
 */
final class AssetRules {

  private AssetRules() {}

  static String contentType(Asset asset) {
    var type = asset.contentType();
    return type == null || type.isBlank() ? "application/octet-stream" : type;
  }

  /**
   * La ruta que verá la aplicación, o null si no es válida: sin "..", escapes ni directorios. No usa
   * {@code java.net.URI}, que rechaza caracteres que WebKit sí deja pasar (por ejemplo "|").
   */
  static String path(String uri) {
    if (!uri.startsWith(Linux.ORIGIN + "/")) {
      return null;
    }
    int end = Linux.ORIGIN.length();
    while (end < uri.length() && uri.charAt(end) != '?' && uri.charAt(end) != '#') {
      end++;
    }
    var path = uri.substring(Linux.ORIGIN.length(), end);
    // Con un bucle: una expresión regular desborda la pila en rutas muy largas.
    boolean segmentStart = false;
    for (int i = 0; i < path.length(); i++) {
      char c = path.charAt(i);
      if (c == '/') {
        if (segmentStart) {
          return null;
        }
        segmentStart = true;
        continue;
      }
      boolean allowed = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
          || c == '_' || c == '-' || c == '.' && !segmentStart;
      if (!allowed) {
        return null;
      }
      segmentStart = false;
    }
    return segmentStart ? null : path;
  }
}
