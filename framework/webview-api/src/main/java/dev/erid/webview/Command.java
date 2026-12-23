package dev.erid.webview;

/** Se ejecuta en un hilo virtual: puede bloquear. */
@FunctionalInterface
public interface Command {
  /** @return el resultado en JSON; la promesa de JavaScript se resuelve con él */
  String handle(Invocation call) throws Exception;

  record Invocation(String argsJson, Window window) {}
}
