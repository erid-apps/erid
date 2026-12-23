package dev.erid.webview;

/** SPI que implementa el adaptador (hoy, sobre Avaje). La aplicación no la usa. */
public interface WebViewBackend {
  /** Bloquea hasta que se cierra la ventana. */
  void run(Application application);
}
