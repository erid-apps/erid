package dev.erid.webview.avaje;

import static dev.erid.webview.avaje.AvajeUnitChecks.check;
import static dev.erid.webview.avaje.AvajeUnitChecks.equal;

import dev.erid.webview.Capability;
import dev.erid.webview.Permissions;
import java.nio.charset.CharacterCodingException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Parser del puente, decisión y saneado del log (ADR 0003). */
final class PermissionChecks {

  private PermissionChecks() {}

  static void run() {
    parser();
    decision();
    capability();
    clipboardText();
    clean();
    origin();
  }

  private static void origin() {
    var own = "erid://localhost";
    for (var uri : List.of(own, own + "/", own + "/index.html", own + "?a=|&b={^}", own + "#x y\\",
        "ERID://LocalHost/index.html", own + "/\\@otro")) {
      check("origen propio: " + uri, Origin.matches(uri, own), uri);
    }
    for (var uri : Arrays.asList(null, "", "erid:", "erid://", "erid:///index.html", "file:///etc/x",
        "about:blank", "data:text/html,x", "blob:" + own + "/a", "javascript:1", "://localhost",
        "http://localhost/", "erid://localhost:80/", "erid://localhost./", "erid://localhost.ajeno/",
        "erid://ajeno/", "erid://a@localhost/", "erid://localhost@ajeno/", "erid://localhost\\@ajeno",
        "erid://localhost\\ajeno/", "erid://localhost /", " erid://localhost/", "erid://localhost\t/",
        "erid://localhost\u0000/", "erid://loc\u00e1lhost/", "erid://%6cocalhost/")) {
      check("origen ajeno: " + uri, !Origin.matches(uri, own), uri);
    }
    check("sin documento: URI nula o vacía", Origin.absent(null) && Origin.absent(""), "ausente");
    for (var uri : List.of(" ", "about:blank", "data:text/html,x", "erid://ajeno/", own)) {
      check("con documento: " + uri, !Origin.absent(uri), uri);
    }
    var dev = "http://localhost:5173";
    check("origen de desarrollo", Origin.matches(dev + "/src/a.tsx?v=1", dev), dev);
    check("origen de desarrollo en el puerto 80",
        Origin.matches("http://127.0.0.1/", "http://127.0.0.1"), "127.0.0.1");
    for (var uri : List.of("http://127.0.0.1:5173/", "http://localhost:5174/", "http://localhost/",
        "https://localhost:5173/", "http://localhost:51730/", own + "/")) {
      check("origen ajeno en desarrollo: " + uri, !Origin.matches(uri, dev), uri);
    }
  }

  private static void parser() {
    parsed("[\"hello\"]", new Message.Hello());
    parsed("[\"ready\"]", new Message.Ready());
    parsed("[\"invoke\",\"1\",\"eco\",\"null\"]", new Message.Invoke("1", "eco", "null"));
    parsed(" \t\n\r[ \"invoke\" , \"1\" , \"\" , \"\" ] \r\n",
        new Message.Invoke("1", "", ""));
    parsed("[\"invoke\",\"1\",\"a\",\"\\\"\\\\\\/\\n\\t\\r\\b\\f\"]",
        new Message.Invoke("1", "a", "\"\\/\n\t\r\b\f"));
    parsed("[\"invoke\",\"1\",\"a\",\"\\u00f1\\uD83D\\uDE80\"]",
        new Message.Invoke("1", "a", "ñ\uD83D\uDE80"));
    parsed("[\"invoke\",\"1\",\"a\",\"\\ud800\"]", new Message.Invoke("1", "a", "\uD800"));

    for (var text : List.of("", " ", "[]", "[", "]", "{}", "\"hello\"", "null", "[1]", "[null]",
        "[[\"hello\"]]", "[\"hola\"]", "[\"hello\",\"x\"]", "[\"ready\",\"x\"]", "[\"hello\",]",
        "[\"hello\"]x", "[\"hello\"][", "[\"hello\"", "[\"hello", "[,\"hello\"]", "[\"invoke\"]",
        "[\"invoke\",5,\"a\",\"b\"]", "[\"otro\",\"1\",\"a\",\"b\"]", "\u000b[\"hello\"]",
        "\u00a0[\"hello\"]", "[\"he\\llo\"]", "[\"he\u0001llo\"]", "[\"\\u+12a\"]",
        "[\"\\u12\"]", "[\"\\u\uff11234\"]", "[\"termina en barra\\")) {
      parsed(text, new Message.Malformed(null));
    }
    for (var rest : List.of("]", ",\"a\"]", ",\"a\",\"b\",\"c\"]", ",null,\"b\"]", ",5,\"b\"]",
        ",\"a\",{}]", ",\"a\",\"b\",]", ",\"a\",\"b\"]x", ",\"a\",\"b\"", ",\"a\",\"\\x\"]")) {
      parsed("[\"invoke\",\"7\"" + rest, new Message.Malformed("7"));
    }
    var longest = "i".repeat(Message.MAX_MALFORMED_ID);
    parsed("[\"invoke\",\"" + longest + "\"]", new Message.Malformed(longest));
    parsed("[\"invoke\",\"" + longest + "i\"]", new Message.Malformed(null));

    var large = "a".repeat(1 << 20);
    parsed("[\"invoke\",\"1\",\"a\",\"" + large + "\"]", new Message.Invoke("1", "a", large));
    var escaped = "\\n".repeat(1 << 19);
    parsed("[\"invoke\",\"1\",\"a\",\"" + escaped + "\"]",
        new Message.Invoke("1", "a", "\n".repeat(1 << 19)));
    parsed("[".repeat(1 << 20), new Message.Malformed(null));
    parsed("[\"invoke\",\"1\"" + ",\"x\"".repeat(1 << 18) + "]", new Message.Malformed("1"));
  }

  private static void decision() {
    var commands = Set.of("eco");
    equal("decisión: hello", new Dispatch.Load(), decide(new Message.Hello(), commands));
    equal("decisión: ready repetida", List.of(new Dispatch.Ready(), new Dispatch.Ready()),
        List.of(decide(new Message.Ready(), commands), decide(new Message.Ready(), commands)));
    equal("decisión: comando registrado", new Dispatch.Run("1", "eco", "x"),
        decide(new Message.Invoke("1", "eco", "x"), commands));
    for (var name : List.of("Eco", "nada", "", "erid:inventado", "erid:eco", "ERID:clipboard.readText",
        "erid:clipboard.readtext")) {
      // Ni aunque un erid:* se colara entre los de la aplicación.
      var action = decide(new Message.Invoke("1", name, "x"), Set.of("eco", "erid:eco"));
      equal("decisión: desconocido '" + name + "'", new Dispatch.Reject("1", "unknown_command",
          "comando no registrado: " + name, "comando no registrado: " + name), action);
    }
    equal("decisión: llamada mal formada",
        new Dispatch.Reject("7", "internal", "error interno", "llamada mal formada"),
        decide(new Message.Malformed("7"), commands));
    equal("decisión: mensaje mal formado, sin respuesta",
        new Dispatch.Reject(null, null, null, "mensaje mal formado"),
        decide(new Message.Malformed(null), commands));
    var hostile = (Dispatch.Reject)
        decide(new Message.Invoke("1", "a\nFALSO " + "x".repeat(500), ""), commands);
    check("decisión: el nombre llega saneado al log y al mensaje",
        hostile.log().indexOf('\n') < 0 && hostile.message().equals(hostile.log())
            && hostile.log().length() < 100, hostile.log().length());
  }

  private static void capability() {
    var read = new Message.Invoke("1", "erid:clipboard.readText", "null");
    var granted = Permissions.none().allow(Capability.CLIPBOARD_READ);
    equal("capacidad: sin conceder es permission_denied", new Dispatch.Reject("1",
        "permission_denied", "permiso no concedido",
        "permiso no concedido: erid:clipboard.readText"), decide(read, Set.of()));
    equal("capacidad: concedida", new Dispatch.ReadClipboard("1"),
        Dispatch.decide(read, Set.of(), granted));
    equal("capacidad: ni un comando propio con ese nombre la sustituye",
        "permission_denied",
        ((Dispatch.Reject) decide(read, Set.of("erid:clipboard.readText"))).code());
    equal("capacidad: concedida no abre otros erid:*", "unknown_command", ((Dispatch.Reject)
        Dispatch.decide(new Message.Invoke("1", "erid:otro", ""), Set.of(), granted)).code());
  }

  private static void clipboardText() {
    var max = new ClipboardText();
    check("portapapeles: justo el tope cabe", max.add(new byte[ClipboardText.MAX_BYTES]), "");
    check("portapapeles: un byte más no", !max.add(new byte[1]), "");
    check("portapapeles: de una vez, un byte más tampoco",
        !new ClipboardText().add(new byte[ClipboardText.MAX_BYTES + 1]), "");
    equal("portapapeles: vacío", "", decoded());
    equal("portapapeles: carácter partido entre bloques", "ñ\uD83D\uDE80",
        decoded(new byte[] {(byte) 0xc3}, new byte[] {(byte) 0xb1, (byte) 0xf0, (byte) 0x9f},
            new byte[] {(byte) 0x9a, (byte) 0x80}));
    for (var bad : List.of(new byte[] {(byte) 0xff}, new byte[] {(byte) 0xc3},
        new byte[] {(byte) 0xc0, (byte) 0xaf}, new byte[] {(byte) 0xed, (byte) 0xa0, (byte) 0x80})) {
      equal("portapapeles: UTF-8 no válido " + Arrays.toString(bad), null, decoded(bad));
    }
  }

  /** El texto, o null si no es UTF-8 válido. */
  private static String decoded(byte[]... blocks) {
    var text = new ClipboardText();
    for (var block : blocks) {
      text.add(block);
    }
    try {
      return text.decode();
    } catch (CharacterCodingException e) {
      return null;
    }
  }

  private static void clean() {
    equal("saneado: texto normal", "eco ñ \uD83D\uDE80", Dispatch.clean("eco ñ \uD83D\uDE80"));
    for (var bad : List.of("\n", "\r", "\t", "\0", "\u001b", "\u007f", "\u0085", "\u009b",
        "\u2028", "\u2029", "\u061c", "\u200b", "\u200e", "\u202e", "\u2066", "\u2067", "\u2068",
        "\u2069", "\ufeff", "\uD800", "\uDC00")) {
      equal("saneado: U+" + Integer.toHexString(bad.charAt(0)), "a\ufffdb",
          Dispatch.clean("a" + bad + "b"));
    }
    equal("saneado: 64 caben", "a".repeat(64), Dispatch.clean("a".repeat(64)));
    equal("saneado: 65 se recortan", "a".repeat(64) + "…", Dispatch.clean("a".repeat(65)));
    equal("saneado: el recorte no parte un par", "a".repeat(63) + "\uD83D\uDE80…",
        Dispatch.clean("a".repeat(63) + "\uD83D\uDE80b"));
  }

  private static Dispatch.Action decide(Message message, Set<String> commands) {
    return Dispatch.decide(message, commands, Permissions.none());
  }

  private static void parsed(String text, Message expected) {
    var shown = text.length() > 60 ? text.length() + " caracteres" : text.replaceAll("\\p{C}", "·");
    var seen = Message.parse(text);
    check("parser: " + shown, expected.equals(seen), seen.getClass().getSimpleName());
  }
}
