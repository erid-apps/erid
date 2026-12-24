package dev.erid.webview;

import java.util.ServiceLoader;

public final class Erid {
  private Erid() {}

  /**
   * Llamar desde el hilo principal. Bloquea hasta que se cierra la ventana.
   *
   * <p><strong>Provisional:</strong> la aplicación debe llamar a {@code System.exit(0)} cuando este
   * método retorne, en lugar de limitarse a salir de {@code main}. Sin ello WebKit puede abortar el
   * proceso (SIGABRT) o dejarlo colgado al destruir su almacén de datos durante la salida. Qué casos
   * fallan depende de la versión de WebKitGTK: con 2.54.3 se observó tras {@code Window.close()};
   * con 2.52.6, también cuando cierra el usuario.
   */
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
