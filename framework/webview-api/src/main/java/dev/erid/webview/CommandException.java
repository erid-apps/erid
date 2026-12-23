package dev.erid.webview;

/**
 * Error previsto: su código y mensaje llegan a JavaScript. Cualquier otra excepción se registra
 * en Java y JavaScript solo recibe {@code internal}.
 */
public final class CommandException extends Exception {
  private static final long serialVersionUID = 1L;

  private final String code;

  public CommandException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
