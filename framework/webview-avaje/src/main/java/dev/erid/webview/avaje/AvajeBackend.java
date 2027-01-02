package dev.erid.webview.avaje;

import dev.erid.webview.Application;
import dev.erid.webview.WebViewBackend;
import io.avaje.webview.Webview;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Backend de Linux (WebKitGTK 6.0) sobre Avaje Webview. */
public final class AvajeBackend implements WebViewBackend {

  private static final AtomicBoolean STARTED = new AtomicBoolean();
  private static final Duration COMMANDS_LIMIT = Duration.ofSeconds(5);
  private static final Duration GTK_LIMIT = Duration.ofSeconds(5);
  // Para que, con comandos en curso, run() llegue a avisar antes de que el gancho suelte la JVM.
  private static final Duration HOOK_MARGIN = Duration.ofSeconds(1);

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
    var devServer = application.devServer().orElse(null);
    var origin = devServer == null ? Linux.ORIGIN : devServer.toString();
    var loopEnded = new CountDownLatch(1);
    var finished = new CountDownLatch(1);
    var view = Webview.builder()
        .title(config.title())
        .width(config.width())
        .height(config.height())
        .resizable(config.resizable())
        .enableDeveloperTools(config.devTools())
        .redirectConsole(config.devTools())
        .build();
    try (view) {
      var window =
          new AvajeWindow(view, PageGuard::trusted, PageGuard::noDocument, ClipboardReader::discard);
      var bridge = new Bridge(application, window);
      view.bind(Bridge.BINDING, bridge::receive);
      // Avaje deja navegar si la comprobación lanza una excepción: esta no puede lanzar.
      view.onNavigate(url -> url != null && url.startsWith(origin + "/"));
      // Sin listener, Avaje abriría window.open y target=_blank en el navegador del sistema.
      view.onNewWindow(url -> System.getLogger("erid").log(
          System.Logger.Level.WARNING, "ventana nueva bloqueada: " + url));
      view.onCloseRequested(() -> window.allowClose(application.onCloseRequested()));
      var start = origin + (devServer == null ? "/index.html" : "/");
      if (devServer == null) {
        Linux.serve(application.assets(), application.contentSecurity().header(), window);
      } else {
        System.getLogger("erid").log(
            System.Logger.Level.WARNING, "modo desarrollo: la interfaz se carga desde " + origin);
      }
      PageGuard.expect(origin);
      ScriptClipboard.block();
      view.navigate(start);
      WebProcess.watch(view.nativeWindowPointer(), window, start);
      var onShutdown = closeBeforeExit(window, loopEnded, finished);
      try {
        view.run();
      } finally {
        window.markClosed();
        loopEnded.countDown();
        // Para que la ventana desaparezca de la pantalla mientras se espera. No atender aquí al
        // bucle de GTK: hacerlo tras cerrar hace que WebKit aborte al salir el proceso.
        Linux.flushDisplay();
        bridge.awaitCommands(COMMANDS_LIMIT);
        removeShutdownHook(onShutdown);
      }
    } finally {
      // Por si algo falló antes de entrar en el bucle.
      loopEnded.countDown();
      finished.countDown();
    }
  }

  /**
   * Con SIGTERM o System.exit la JVM saldría con GTK todavía dibujando y el proceso podría caer
   * dentro del controlador gráfico: primero se cierra la ventana y se espera al bucle de GTK.
   */
  private static Thread closeBeforeExit(
      AvajeWindow window, CountDownLatch loopEnded, CountDownLatch finished) {
    var hook = new Thread(() -> {
      window.close();
      try {
        // En secuencia: si el bucle no termina (System.exit desde onReady u onCloseRequested lo
        // deja bloqueado), nadie llegará a esperar a los comandos y no se suma otro plazo.
        if (loopEnded.await(GTK_LIMIT.toSeconds(), TimeUnit.SECONDS)) {
          finished.await(COMMANDS_LIMIT.plus(HOOK_MARGIN).toSeconds(), TimeUnit.SECONDS);
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    });
    Runtime.getRuntime().addShutdownHook(hook);
    return hook;
  }

  private static void removeShutdownHook(Thread hook) {
    try {
      Runtime.getRuntime().removeShutdownHook(hook);
    } catch (IllegalStateException e) {
      // La JVM ya se está apagando: el gancho está en marcha.
    }
  }
}
