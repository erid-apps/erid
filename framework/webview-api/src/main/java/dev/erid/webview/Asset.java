package dev.erid.webview;

import java.io.IOException;
import java.io.InputStream;

/** Recurso servido al WebView. {@code length} es -1 si no se conoce. */
public record Asset(String contentType, long length, Body body) {
  @FunctionalInterface
  public interface Body {
    InputStream open() throws IOException;
  }
}
