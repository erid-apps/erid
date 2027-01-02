package dev.erid.webview;

/** Capacidad nativa que una aplicación puede conceder a su interfaz (ADR 0003). */
public enum Capability {
  /**
   * Leer el texto del portapapeles con el comando {@code erid:clipboard.readText}. Concedida, la
   * vale para cualquier script del origen de la aplicación, en cualquier momento y <b>sin gesto del
   * usuario</b>. No cambia lo que puede hacer la API de portapapeles del navegador.
   */
  CLIPBOARD_READ
}
