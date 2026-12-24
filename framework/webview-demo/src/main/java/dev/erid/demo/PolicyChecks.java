package dev.erid.demo;

import dev.erid.webview.Application;
import dev.erid.webview.Asset;
import dev.erid.webview.ContentSecurity;
import dev.erid.webview.ContentSecurity.Resource;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Comprobaciones de la política que no necesitan ventana. */
final class PolicyChecks {

  private PolicyChecks() {}

  static boolean run() {
    var strict = "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
        + "font-src 'self' data:; media-src 'self'; connect-src 'self'; worker-src 'self'; "
        + "frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; "
        + "frame-ancestors 'none'";
    boolean ok = check("política por defecto", strict.equals(ContentSecurity.strict().header()), "");

    var accepted = new ArrayList<String>();
    for (var origin : List.of("*", "https:", "data:", "'unsafe-eval'", "https://*.ejemplo.com",
        "http://ajeno.com", "ws://ajeno.com", "http://localhost.ajeno.com", "http://[::1]:80",
        "https://a.com; script-src *", "https://a.com https://b.com", "https://a.com,b.com",
        "https://a.com/ruta", "https://a.com:99999", "https://usuario@a.com", "https://a.com\n",
        "HTTPS://a.com", "")) {
      try {
        ContentSecurity.strict().allow(Resource.CONNECT, origin);
        accepted.add(origin);
      } catch (IllegalArgumentException expected) {
        // Rechazado, como debe.
      }
    }
    ok &= check("orígenes peligrosos rechazados", accepted.isEmpty(), "aceptados: " + accepted);

    var base = ContentSecurity.strict();
    var relaxed = base.allow(Resource.CONNECT, "wss://eventos.ejemplo.com:8443")
        .allow(Resource.STYLE, "https://css.ejemplo.com")
        .allow(Resource.CONNECT, "http://localhost:3000")
        .allowInlineStyles();
    ok &= check("relajación solo en su directiva",
        relaxed.header().equals(strict
            .replace("style-src 'self'", "style-src 'self' 'unsafe-inline' https://css.ejemplo.com")
            .replace("connect-src 'self'",
                "connect-src 'self' wss://eventos.ejemplo.com:8443 http://localhost:3000"))
            && base.header().equals(strict),
        relaxed.header());

    var wrong = new ArrayList<String>();
    for (var uri : List.of("https://localhost:5173", "http://[::1]:5173", "http://0.0.0.0:5173",
        "http://ejemplo.com:5173", "http://localhost.ejemplo.com:5173", "http://localhost",
        "http://localhost:0", "http://localhost:65536", "http://localhost:5173/app",
        "http://localhost:5173?a=1", "http://localhost:5173#a", "http://u@localhost:5173",
        "http://localhost@ejemplo.com:5173", "file:///tmp/a", "localhost:5173")) {
      try {
        devServer(uri);
        wrong.add(uri);
      } catch (IllegalArgumentException expected) {
        // Rechazado, como debe.
      }
    }
    ok &= check("devServer ajenos o ambiguos rechazados", wrong.isEmpty(), "aceptados: " + wrong);
    var normalized = List.of(devServer("http://localhost:5173/"), devServer("http://127.0.0.1:80"));
    ok &= check("devServer queda en su origen exacto",
        normalized.equals(List.of("http://localhost:5173", "http://127.0.0.1")), normalized.toString());
    return ok;
  }

  private static String devServer(String uri) {
    return Application.builder("dev.erid.demo")
        .assets(_ -> Optional.<Asset>empty())
        .devServer(URI.create(uri))
        .build()
        .devServer()
        .orElseThrow()
        .toString();
  }

  private static boolean check(String name, boolean ok, String detail) {
    System.out.println((ok ? "OK    " : "FALLO ") + name + (ok ? "" : " -> " + detail));
    return ok;
  }
}
