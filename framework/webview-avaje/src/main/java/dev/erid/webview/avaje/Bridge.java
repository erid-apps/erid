package dev.erid.webview.avaje;

import dev.erid.webview.Application;
import dev.erid.webview.Command;
import dev.erid.webview.CommandException;
import java.util.List;

/**
 * Único binding. Avaje lo ejecuta en el hilo de la interfaz, así que responde al momento y cada
 * comando corre en un hilo virtual.
 */
final class Bridge {

  static final String BINDING = "__eridPost";
  private static final System.Logger LOG = System.getLogger("erid");

  private final Application application;
  private final AvajeWindow window;

  Bridge(Application application, AvajeWindow window) {
    this.application = application;
    this.window = window;
  }

  String receive(String json) {
    var message = Json.stringArray(json);
    switch (message.getFirst()) {
      case "hello" -> window.pageLoading();
      case "ready" -> {
        window.pageReady();
        application.onReady().accept(window);
      }
      case "invoke" -> start(message.subList(1, message.size()));
      default -> LOG.log(System.Logger.Level.WARNING, "mensaje desconocido");
    }
    return "null";
  }

  private void start(List<String> call) {
    var id = call.get(0);
    var name = call.get(1);
    var args = call.get(2);
    var command = application.commands().get(name);
    if (command == null) {
      window.reply("error", id, "unknown_command", "comando no registrado: " + name);
      return;
    }
    Thread.ofVirtual().name("erid-command-" + name).start(() -> run(command, name, id, args));
  }

  private void run(Command command, String name, String id, String args) {
    try {
      var result = command.handle(new Command.Invocation(args, window));
      window.reply("result", id, result == null ? "null" : result);
    } catch (CommandException e) {
      window.reply("error", id, e.code(), String.valueOf(e.getMessage()));
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "el comando " + name + " falló", e);
      window.reply("error", id, "internal", "error interno");
    }
  }
}
