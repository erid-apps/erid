package dev.erid.webview.avaje;

import java.time.Duration;

/** Cuántas veces se recarga tras caer el proceso web. Sin FFM. Se usa desde el hilo de la interfaz. */
final class CrashPolicy {

  static final Duration COOLDOWN = Duration.ofSeconds(30);

  private boolean reloaded;
  private long reloadedAt;

  /**
   * @param now {@link System#nanoTime()} de la caída
   * @return true para recargar; false si cayó antes de {@link #COOLDOWN} desde la última recarga
   */
  boolean shouldReload(long now) {
    if (reloaded && now - reloadedAt < COOLDOWN.toNanos()) {
      return false;
    }
    reloaded = true;
    reloadedAt = now;
    return true;
  }
}
