package dev.erid.webview;

/**
 * Se ejecuta en un hilo virtual: puede bloquear. Al cerrarse la ventana, {@link Erid#run} espera
 * hasta 5 s a los comandos en curso. Para salir desde un comando, usar {@code window().close()}:
 * {@code System.exit} dentro de un comando retrasa la salida esos 5 s.
 */
@FunctionalInterface
public interface Command {
  /** @return el resultado en JSON; la promesa de JavaScript se resuelve con él */
  String handle(Invocation call) throws Exception;

  record Invocation(String argsJson, Window window) {}
}
