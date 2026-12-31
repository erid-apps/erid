package dev.erid.webview.avaje;

import dev.erid.webview.Application;
import dev.erid.webview.Command;
import dev.erid.webview.CommandException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Único binding. Avaje lo ejecuta en el hilo de la interfaz, así que responde al momento y cada
 * comando corre en un hilo virtual.
 */
final class Bridge {

  static final String BINDING = "__eridPost";
  private static final System.Logger LOG = System.getLogger("erid");

  private final Application application;
  private final AvajeWindow window;
  private final AtomicInteger running = new AtomicInteger();

  Bridge(Application application, AvajeWindow window) {
    this.application = application;
    this.window = window;
  }

  /**
   * No puede lanzar: Avaje enviaría la traza de Java a JavaScript. Todo fallo se registra aquí y,
   * si era una llamada con identificador, esta se rechaza como {@code internal}.
   */
  String receive(String json) {
    String call = null;
    try {
      // Antes de leer nada. Avaje evalúa igualmente su respuesta al binding (ADR 0003).
      if (!window.trusted()) {
        LOG.log(System.Logger.Level.WARNING, "mensaje ignorado: origen no válido");
        return "null";
      }
      switch (Dispatch.decide(
          Message.parse(json), application.commands().keySet(), application.permissions())) {
        case Dispatch.Load() -> window.pageLoading();
        case Dispatch.Ready() -> {
          window.pageReady();
          application.onReady().accept(window);
        }
        case Dispatch.Run(var id, var name, var args) -> {
          call = id;
          start(id, name, args);
        }
        case Dispatch.ReadClipboard(var id) -> {
          call = id;
          ClipboardReader.read(window, id);
        }
        case Dispatch.Reject(var id, var code, var text, var log) -> {
          LOG.log(System.Logger.Level.WARNING, log);
          if (id != null) {
            window.reply("error", id, code, text);
          }
        }
      }
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "falló un mensaje de la interfaz", e);
      if (call != null) {
        window.reply("error", call, "internal", "error interno");
      }
    }
    return "null";
  }

  private void start(String id, String name, String args) {
    var command = application.commands().get(name);
    running.incrementAndGet();
    Thread.ofVirtual().name("erid-command-" + name).start(() -> {
      try {
        run(command, name, id, args);
      } finally {
        running.decrementAndGet();
      }
    });
  }

  /**
   * Espera a los comandos en curso, que son hilos virtuales y morirían a medias con el proceso.
   */
  void awaitCommands(Duration limit) {
    long deadline = System.nanoTime() + limit.toNanos();
    while (running.get() > 0) {
      if (System.nanoTime() - deadline >= 0) {
        // A stderr y no al logger: con SIGTERM, java.util.logging puede haberse apagado ya.
        System.err.println("erid: se cierra con " + running.get()
            + " comando(s) sin terminar tras " + limit.toSeconds() + " s");
        return;
      }
      try {
        Thread.sleep(10);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }

  private void run(Command command, String name, String id, String args) {
    try {
      try {
        var result = command.handle(new Command.Invocation(args, window));
        window.reply("result", id, result == null ? "null" : result);
      } catch (CommandException e) {
        window.reply("error", id, e.code(), Objects.requireNonNullElse(e.getMessage(), ""));
      }
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "el comando " + name + " falló", e);
      window.reply("error", id, "internal", "error interno");
    }
  }
}
