package dev.erid.webview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Política de seguridad de contenido de la aplicación. Parte de la más estricta y solo se relaja
 * por tipo de recurso y origen exacto; scripts y marcos no se pueden relajar. Inmutable.
 */
public final class ContentSecurity {

  /** Lo que se puede permitir desde fuera de la aplicación. */
  public enum Resource {
    CONNECT, IMAGE, FONT, MEDIA, STYLE
  }

  // https y wss a cualquier host; http y ws solo a la propia máquina. Sin comodines, rutas ni
  // separadores. CSP no admite direcciones IPv6 como origen.
  private static final Pattern ORIGIN = Pattern.compile(
      "((https|wss)://[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*|(http|ws)://(localhost|127\\.0\\.0\\.1))"
          + "(:[0-9]{1,5})?");

  private final Map<Resource, Set<String>> allowed;
  private final boolean inlineStyles;

  private ContentSecurity(Map<Resource, Set<String>> allowed, boolean inlineStyles) {
    this.allowed = allowed;
    this.inlineStyles = inlineStyles;
  }

  public static ContentSecurity strict() {
    return new ContentSecurity(new EnumMap<>(Resource.class), false);
  }

  /**
   * @param origin {@code esquema://host[:puerto]}, por ejemplo {@code https://api.ejemplo.com}
   * @throws IllegalArgumentException si no es un origen exacto y seguro
   */
  public ContentSecurity allow(Resource resource, String origin) {
    if (!ORIGIN.matcher(origin).matches() || port(origin) > 65535) {
      throw new IllegalArgumentException("origen no permitido en la política: " + origin);
    }
    var copy = new EnumMap<Resource, Set<String>>(Resource.class);
    allowed.forEach((key, value) -> copy.put(key, new LinkedHashSet<>(value)));
    copy.computeIfAbsent(resource, _ -> new LinkedHashSet<>()).add(origin);
    return new ContentSecurity(copy, inlineStyles);
  }

  /** Permite atributos {@code style} y elementos {@code <style>}, que algunas bibliotecas usan. */
  public ContentSecurity allowInlineStyles() {
    return new ContentSecurity(allowed, true);
  }

  /** Valor de la cabecera {@code Content-Security-Policy}. */
  public String header() {
    var directives = new ArrayList<String>();
    directives.add("default-src 'none'");
    directives.add("script-src 'self'");
    directives.add(directive("style-src", Resource.STYLE,
        inlineStyles ? List.of("'self'", "'unsafe-inline'") : List.of("'self'")));
    directives.add(directive("img-src", Resource.IMAGE, List.of("'self'", "data:")));
    directives.add(directive("font-src", Resource.FONT, List.of("'self'", "data:")));
    directives.add(directive("media-src", Resource.MEDIA, List.of("'self'")));
    directives.add(directive("connect-src", Resource.CONNECT, List.of("'self'")));
    Collections.addAll(directives, "worker-src 'self'", "frame-src 'none'", "object-src 'none'",
        "base-uri 'none'", "form-action 'none'", "frame-ancestors 'none'");
    return String.join("; ", directives);
  }

  private String directive(String name, Resource resource, List<String> base) {
    var sources = new ArrayList<>(base);
    sources.addAll(allowed.getOrDefault(resource, Set.of()));
    return name + " " + String.join(" ", sources);
  }

  private static int port(String origin) {
    int colon = origin.lastIndexOf(':');
    return colon > origin.indexOf("://") ? Integer.parseInt(origin.substring(colon + 1)) : 0;
  }
}
