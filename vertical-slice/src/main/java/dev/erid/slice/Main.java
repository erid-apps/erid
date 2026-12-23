package dev.erid.slice;

import io.avaje.webview.Webview;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

public final class Main {

  private Main() {}

  public static void main(String[] args) {
    boolean selfTest = System.getenv("ERID_SELF_TEST") != null;
    var view = Webview.builder()
        .title("Erid · vertical slice")
        .width(720)
        .height(520)
        .redirectConsole(true)
        .build();
    try (view) {
      Bridge.install(view);
      if (selfTest) {
        SelfTest.install(view);
      }
      view.setHTML(page());
      view.run();
    }
    if (selfTest) {
      System.exit(SelfTest.passed() ? 0 : 1);
    }
  }

  /** El frontend entero viaja como un recurso: no hay servidor HTTP ni archivos sueltos. */
  private static String page() {
    try (var in = Main.class.getResourceAsStream("/web/index.html")) {
      if (in == null) {
        throw new IllegalStateException("falta web/index.html: compila antes el frontend");
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
