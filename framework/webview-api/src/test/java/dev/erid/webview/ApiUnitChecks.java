package dev.erid.webview;

import dev.erid.webview.ContentSecurity.Resource;
import java.util.List;
import java.util.Objects;

/**
 * Pruebas sin ventana ni bibliotecas nativas. Sin JUnit para no añadir dependencias; el nombre no
 * termina en "Test" para que Surefire no las recoja. Las ejecuta run-tests.sh.
 */
public final class ApiUnitChecks {

  private ApiUnitChecks() {}

  public static void main(String[] args) {
    appId();
    contentSecurity();
    PermissionChecks.run();
    System.exit(failures == 0 ? 0 : 1);
  }

  private static void appId() {
    for (var id : List.of("dev.erid.demo", "a.b", "com.ejemplo.mi-app2", "a.b.c.d.e",
        "a." + "b".repeat(126))) {
      equal("AppId válido: " + shortened(id), id, new AppId(id).value());
    }
    for (var id : List.of("", "demo", "Dev.erid", "dev.Erid", "1dev.erid", "dev.1erid", "-a.b",
        ".dev.erid", "dev.erid.", "dev..erid", "dev.erid demo", "dev/erid", "../a.b", "dev.erid_x",
        "dev.ñandú", "dev.erid\n", "a." + "b".repeat(127))) {
      throwing("AppId rechazado: " + shortened(id), IllegalArgumentException.class,
          () -> new AppId(id));
    }
    throwing("AppId nulo", NullPointerException.class, () -> new AppId(null));
  }

  private static String shortened(String text) {
    var visible = text.replace("\n", "\\n");
    return visible.length() <= 40 ? "'" + visible + "'" : text.length() + " caracteres";
  }

  private static void contentSecurity() {
    var strict = ContentSecurity.strict().header();
    for (var directive : List.of("default-src 'none'", "script-src 'self'", "style-src 'self'",
        "img-src 'self' data:", "font-src 'self' data:", "connect-src 'self'", "frame-src 'none'",
        "object-src 'none'", "base-uri 'none'", "form-action 'none'", "frame-ancestors 'none'")) {
      check("política estricta: " + directive, List.of(strict.split("; ")).contains(directive), strict);
    }
    // El nonce es cosa de Vite en desarrollo: la política de Java no lleva ninguno.
    check("política estricta sin unsafe, comodines ni nonce",
        !strict.contains("unsafe") && !strict.contains("*") && !strict.contains("nonce-"), strict);

    var relaxed = ContentSecurity.strict().allow(Resource.FONT, "https://f.ejemplo.com:443")
        .allow(Resource.MEDIA, "https://m.ejemplo.com").allow(Resource.MEDIA, "https://m.ejemplo.com");
    check("origen añadido solo a font-src",
        relaxed.header().contains("font-src 'self' data: https://f.ejemplo.com:443; "), relaxed.header());
    check("origen repetido aparece una vez",
        relaxed.header().contains("media-src 'self' https://m.ejemplo.com; "), relaxed.header());
    equal("strict() no se altera al derivar otra", strict, ContentSecurity.strict().header());
    check("estilos en línea no abren los scripts",
        ContentSecurity.strict().allowInlineStyles().header().contains("script-src 'self'; "), "");
    for (var origin : List.of("https://a.com:65536", "https://a.com:", "https://a.com/",
        "https://.a.com", "https://a..com", "https://a.com.", " https://a.com", "https://a.com?x=1",
        "https://a.com#x", "javascript:alert(1)", "erid://localhost", "http://127.0.0.2")) {
      throwing("origen rechazado: '" + origin + "'", IllegalArgumentException.class,
          () -> ContentSecurity.strict().allow(Resource.CONNECT, origin));
    }
    throwing("origen nulo", NullPointerException.class,
        () -> ContentSecurity.strict().allow(Resource.CONNECT, null));
    check("puerto 65535 admitido", ContentSecurity.strict()
        .allow(Resource.CONNECT, "https://a.com:65535").header().contains("https://a.com:65535"), "");
  }

  private static int failures;

  static void check(String name, boolean ok, Object seen) {
    System.out.println((ok ? "OK    unit: " : "FALLO unit: ") + name + (ok ? "" : " -> " + seen));
    if (!ok) {
      failures++;
    }
  }

  static void equal(String name, Object expected, Object actual) {
    check(name, Objects.equals(expected, actual), actual);
  }

  static void throwing(String name, Class<? extends Throwable> expected, Runnable action) {
    try {
      action.run();
      check(name, false, "no lanzó");
    } catch (Throwable e) {
      check(name, expected.isInstance(e), e);
    }
  }
}
