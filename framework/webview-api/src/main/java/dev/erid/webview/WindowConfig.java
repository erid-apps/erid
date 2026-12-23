package dev.erid.webview;

public record WindowConfig(String title, int width, int height, boolean resizable, boolean devTools) {
  public static WindowConfig of(String title) {
    return new WindowConfig(title, 800, 600, true, false);
  }
}
