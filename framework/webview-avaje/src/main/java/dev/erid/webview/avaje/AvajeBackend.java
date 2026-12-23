package dev.erid.webview.avaje;

import dev.erid.webview.Application;
import dev.erid.webview.WebViewBackend;
import io.avaje.webview.Webview;
import java.util.concurrent.atomic.AtomicBoolean;

/** Backend de Linux (WebKitGTK 6.0) sobre Avaje Webview. */
public final class AvajeBackend implements WebViewBackend {

  private static final AtomicBoolean STARTED = new AtomicBoolean();

  @Override
  public void run(Application application) {
    if (!"Linux".equals(System.getProperty("os.name"))) {
      throw new UnsupportedOperationException("el backend actual solo admite Linux");
    }
    if (!STARTED.compareAndSet(false, true)) {
      throw new IllegalStateException("la v0.1 admite una sola ventana por proceso");
    }
    var config = application.window();
    Linux.identify(application.id().value());
    var view = Webview.builder()
        .title(config.title())
        .width(config.width())
        .height(config.height())
        .resizable(config.resizable())
        .enableDeveloperTools(config.devTools())
        .redirectConsole(config.devTools())
        .build();
    try (view) {
      var window = new AvajeWindow(view);
      var bridge = new Bridge(application, window);
      view.bind(Bridge.BINDING, bridge::receive);
      // Avaje deja navegar si la comprobación lanza una excepción: esta no puede lanzar.
      view.onNavigate(url -> url != null && url.startsWith(Linux.ORIGIN + "/"));
      // Sin listener, Avaje abriría window.open y target=_blank en el navegador del sistema.
      view.onNewWindow(url -> System.getLogger("erid").log(
          System.Logger.Level.WARNING, "ventana nueva bloqueada: " + url));
      view.onCloseRequested(() -> window.allowClose(application.onCloseRequested()));
      Linux.serve(application.assets());
      view.navigate(Linux.ORIGIN + "/index.html");
      try {
        view.run();
      } finally {
        window.markClosed();
      }
    }
  }
}
