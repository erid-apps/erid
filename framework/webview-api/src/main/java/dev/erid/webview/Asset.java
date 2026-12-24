package dev.erid.webview;

import java.io.IOException;
import java.io.InputStream;

/** Recurso servido al WebView. El cuerpo se lee entero antes de responder. */
public record Asset(String contentType, Body body) {
  @FunctionalInterface
  public interface Body {
    InputStream open() throws IOException;
  }
}
