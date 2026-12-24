package dev.erid.webview;

import java.util.ServiceLoader;

public final class Erid {
  private Erid() {}

  /** Llamar desde el hilo principal. Bloquea hasta que se cierra la ventana. */
  public static void run(Application application) {
    // Un binario distribuido no puede dar acceso al puente a una página ajena a él.
    if (application.devServer().isPresent()
        && System.getProperty("org.graalvm.nativeimage.imagecode") != null) {
      throw new IllegalStateException("devServer solo está permitido en la JVM");
    }
    ServiceLoader.load(WebViewBackend.class)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("no hay ningún backend de WebView"))
        .run(application);
  }
}
