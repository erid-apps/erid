package dev.erid.webview;

/** Ventana en ejecución. Sus métodos se pueden llamar desde cualquier hilo. */
public interface Window {
  /**
   * Evento Java → JS. {@code json} es el dato ya serializado. Antes de {@code ready()} se guardan
   * hasta 1000 eventos; a partir de ahí se descartan los más antiguos.
   */
  void emit(String event, String json);

  void setTitle(String title);

  void close();

  /**
   * Devuelve true desde que <em>comienza</em> el cierre: al llamar a {@link #close()}, cuando
   * {@code onCloseRequested} permite el del usuario o al apagarse el proceso ({@code SIGTERM},
   * {@code System.exit}). Es antes de que {@link Erid#run} espere a los comandos en curso, y no
   * vuelve a false. Con un veto sigue en false.
   *
   * <p>Un comando de sondeo o vigilancia debe consultarlo en su bucle y terminar: Erid no
   * interrumpe hilos, y un comando sin fin retrasa el cierre hasta agotar el plazo.
   */
  boolean isClosed();
}
