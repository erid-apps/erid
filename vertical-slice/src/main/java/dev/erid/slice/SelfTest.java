package dev.erid.slice;

import io.avaje.webview.Webview;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Con ERID_SELF_TEST: pulsa los botones reales, imprime lo que se ve y cierra la ventana. */
final class SelfTest {

  private static volatile boolean passed;

  private SelfTest() {}

  static boolean passed() {
    return passed;
  }

  /** Compartido con la referencia Tauri (tauri-ref/src/main.rs). */
  private static final String SCRIPT = load();

  private static String load() {
    try (var in = SelfTest.class.getResourceAsStream("/selftest.js")) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static void run(Webview view) {
    view.evalResult(SCRIPT)
        .orTimeout(20, TimeUnit.SECONDS)
        .whenComplete((result, error) -> {
          var report = error != null ? "FALLO " + error : Json.stringArray(result).getFirst();
          passed = error == null && !report.contains("FALLO");
          System.out.println(report);
          view.dispatch(view::close);
        });
  }
}
