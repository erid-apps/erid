package dev.erid.webview.avaje;

import dev.erid.webview.Window;
import io.avaje.webview.Webview;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Los envíos a JavaScript pasan por una cola propia: {@code dispatch} de Avaje ejecuta al momento
 * si ya está en el hilo de la interfaz y podría adelantarse a envíos anteriores.
 */
final class AvajeWindow implements Window {

  /** Tope de eventos sin entregar: una interfaz que nunca llama a ready() no agota la memoria. */
  static final int MAX_WAITING_EVENTS = 1000;

  private final Webview view;
  private final BooleanSupplier trusted;
  private final BooleanSupplier noDocument;
  private final Runnable discard;
  private final ArrayDeque<String> outbox = new ArrayDeque<>();
  private final ArrayDeque<String> waitingForReady = new ArrayDeque<>();
  private boolean overflowReported;
  private boolean ready;
  // volatile: isClosed() lo lee sin bloqueo desde cualquier hilo.
  private volatile boolean closed;

  /**
   * @param trusted si la página cargada es de la aplicación; se consulta en el hilo de la interfaz
   * @param noDocument si no hay documento cargado; se consulta en el mismo hilo
   * @param discard abandona lo que la página tenga a medias; se llama en el hilo de la interfaz
   */
  AvajeWindow(
      Webview view, BooleanSupplier trusted, BooleanSupplier noDocument, Runnable discard) {
    this.view = view;
    this.trusted = trusted;
    this.noDocument = noDocument;
    this.discard = discard;
  }

  /** En el hilo de la interfaz. */
  boolean trusted() {
    return trusted.getAsBoolean();
  }

  @Override
  public synchronized void emit(String event, String json) {
    var script = script("event", event, json);
    if (ready) {
      send(script);
    } else if (!closed) {
      if (waitingForReady.size() == MAX_WAITING_EVENTS) {
        waitingForReady.removeFirst();
        if (!overflowReported) {
          overflowReported = true;
          System.getLogger("erid").log(System.Logger.Level.WARNING,
              "cola llena antes de ready(): se descartan los eventos más antiguos");
        }
      }
      waitingForReady.add(script);
    }
  }

  @Override
  public synchronized void setTitle(String title) {
    // Aquí, para que el fallo aparezca en quien llama y no en el hilo de la interfaz.
    Objects.requireNonNull(title, "title");
    if (!closed) {
      dispatch(() -> view.setTitle(title));
    }
  }

  @Override
  public synchronized void close() {
    if (!closed) {
      closed = true;
      dispatch(() -> {
        discard.run();
        view.close();
      });
    }
  }

  @Override
  public boolean isClosed() {
    return closed;
  }

  /** Respuesta a una llamada: no espera a ready(). */
  void reply(String... parts) {
    send(script(parts));
  }

  /** Empieza otra carga: lo pedido por la página anterior ya no le interesa a nadie. */
  void loadStarted() {
    discard.run();
  }

  /** En el hilo de la interfaz. */
  void pageLoading() {
    discard.run();
    synchronized (this) {
      ready = false;
    }
  }

  synchronized void pageReady() {
    ready = true;
    waitingForReady.forEach(this::send);
    waitingForReady.clear();
  }

  boolean allowClose(Predicate<Window> check) {
    boolean allowed = true;
    try {
      allowed = check.test(this);
    } catch (Throwable e) {
      // Avaje cierra la ventana si la comprobación falla; hay que darla por cerrada igual.
      System.getLogger("erid").log(System.Logger.Level.ERROR, "onCloseRequested falló", e);
    }
    if (allowed) {
      markClosed();
    }
    return allowed;
  }

  /** En el hilo de la interfaz. */
  void markClosed() {
    synchronized (this) {
      closed = true;
    }
    discard.run();
  }

  /** Cada dato viaja como cadena escapada; el SDK la interpreta, nunca se ejecuta como código. */
  private static String script(String... parts) {
    var out = new StringBuilder("window.__eridReceive(");
    for (var part : parts) {
      out.append(Json.quote(part)).append(',');
    }
    return out.append(')').toString();
  }

  private synchronized void send(String script) {
    if (!closed) {
      outbox.add(script);
      dispatch(this::drain);
    }
  }

  private void drain() {
    while (true) {
      String script;
      synchronized (this) {
        script = closed ? null : outbox.poll();
      }
      if (script == null) {
        return;
      }
      // Justo antes de evaluar: lo que no tiene a quién ir se descarta, no vuelve a la cola.
      if (!trusted()) {
        // Sin documento es lo esperable tras una caída del proceso web: no es otro origen.
        if (noDocument.getAsBoolean()) {
          System.getLogger("erid").log(System.Logger.Level.DEBUG,
              "respuesta o evento descartado: no hay documento cargado");
        } else {
          System.getLogger("erid").log(System.Logger.Level.WARNING,
              "respuesta o evento descartado: origen no válido");
        }
        continue;
      }
      // Uno a uno: si un envío falla, los siguientes salen igual.
      safely(() -> view.eval(script));
    }
  }

  /**
   * Ejecuta en el hilo de la interfaz. Terminado el bucle, la tarea no llega a ejecutarse. La tarea
   * no puede lanzar hacia fuera: se ejecuta desde código nativo.
   */
  void dispatch(Runnable task) {
    view.dispatch(() -> safely(task));
  }

  /** Como {@link #dispatch}, pero en otra vuelta del bucle aunque ya se esté en su hilo. */
  void dispatchLater(Runnable task) {
    Thread.ofVirtual().start(() -> dispatch(task));
  }

  private static void safely(Runnable task) {
    try {
      task.run();
    } catch (Throwable e) {
      System.getLogger("erid").log(System.Logger.Level.ERROR, "falló una tarea de la ventana", e);
    }
  }
}
