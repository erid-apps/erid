package dev.erid.webview;

import java.util.regex.Pattern;

/** Identificador en formato de dominio inverso. Separa los datos de cada aplicación. */
public record AppId(String value) {
  private static final Pattern FORMAT = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+");

  public AppId {
    if (value.length() > 128 || !FORMAT.matcher(value).matches()) {
      throw new IllegalArgumentException("identificador de aplicación no válido: " + value);
    }
  }
}
