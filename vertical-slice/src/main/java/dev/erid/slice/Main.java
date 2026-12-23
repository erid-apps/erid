package dev.erid.slice;

import io.avaje.webview.Webview;

public final class Main {

  private Main() {}

  public static void main(String[] args) {
    boolean selfTest = System.getenv("ERID_SELF_TEST") != null;
    Assets.identify("dev.erid.slice");
    var view = Webview.builder()
        .title("Erid · vertical slice")
        .width(720)
        .height(520)
        .redirectConsole(true)
        .build();
    try (view) {
      Bridge.install(view, selfTest ? () -> SelfTest.run(view) : () -> {});
      Assets.register();
      view.navigate(Assets.START);
      view.run();
    }
    if (selfTest) {
      System.exit(SelfTest.passed() ? 0 : 1);
    }
  }
}
