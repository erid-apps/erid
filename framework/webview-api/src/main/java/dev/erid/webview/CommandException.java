package dev.erid.webview;

import java.util.Objects;

/**
 * Error previsto: su código y mensaje llegan a JavaScript. Cualquier otra excepción se registra
 * en Java y JavaScript solo recibe {@code internal}.
 *
 * <p>Los códigos {@code unknown_command}, {@code permission_denied}, {@code internal} y los que
 * empiezan por {@code clipboard_} son de Erid: no conviene usarlos aquí.
 */
public final class CommandException extends Exception {
  private static final long serialVersionUID = 1L;

  private final String code;

  public CommandException(String code, String message) {
    super(message);
    this.code = Objects.requireNonNull(code, "code");
  }

  public String code() {
    return code;
  }
}
