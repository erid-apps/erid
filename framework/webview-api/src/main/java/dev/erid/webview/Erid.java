package dev.erid.webview;

import java.util.ServiceLoader;

public final class Erid {
  private Erid() {}

  /** Llamar desde el hilo principal. Bloquea hasta que se cierra la ventana. */
  public static void run(Application application) {
    ServiceLoader.load(WebViewBackend.class)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("no hay ningún backend de WebView"))
        .run(application);
  }
}
