package dev.erid.webview;

/** Ventana en ejecución. Sus métodos se pueden llamar desde cualquier hilo. */
public interface Window {
  /**
   * Evento Java → JS. {@code json} es el dato ya serializado. Antes de {@code ready()} se guardan
   * hasta 1000 eventos; a partir de ahí se descartan los más antiguos.
   */
  void emit(String event, String json);

  void setTitle(String title);

  void close();
}
