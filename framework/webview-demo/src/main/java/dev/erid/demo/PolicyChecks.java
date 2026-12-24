package dev.erid.demo;

import dev.erid.webview.ContentSecurity;
import dev.erid.webview.ContentSecurity.Resource;
import java.util.ArrayList;
import java.util.List;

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
    return ok;
  }

  private static boolean check(String name, boolean ok, String detail) {
    System.out.println((ok ? "OK    " : "FALLO ") + name + (ok ? "" : " -> " + detail));
    return ok;
  }
}
