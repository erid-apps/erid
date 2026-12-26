package dev.erid.webview.avaje;

import dev.erid.webview.Asset;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pruebas sin ventana ni bibliotecas nativas: no deben tocar {@code Linux}. Ver run-tests.sh.
 */
public final class AvajeUnitChecks {

  private AvajeUnitChecks() {}

  public static void main(String[] args) {
    json();
    assetPath();
    crashPolicy();
    loadLimiter();
    System.exit(failures == 0 ? 0 : 1);
  }

  // Json no es un analizador general: extrae las cadenas del array que envía el puente.
  private static void json() {
    equal("Json: array de cadenas", List.of("invoke", "1", "eco"),
        Json.stringArray("[\"invoke\",\"1\",\"eco\"]"));
    equal("Json: array vacío", List.of(), Json.stringArray("[]"));
    equal("Json: texto vacío", List.of(), Json.stringArray(""));
    equal("Json: cadena vacía", List.of(""), Json.stringArray("[\"\"]"));
    equal("Json: escapes", List.of("\"\\/\n\t\r\b\f"),
        Json.stringArray("[\"\\\"\\\\\\/\\n\\t\\r\\b\\f\"]"));
    equal("Json: escape unicode y par subrogado", List.of("ñ\uD83D\uDE80"),
        Json.stringArray("[\"\\u00f1\\ud83d\\ude80\"]"));
    equal("Json: JSON dentro de una cadena queda como texto", List.of("{\"a\":[\"b\"]}"),
        Json.stringArray("[\"{\\\"a\\\":[\\\"b\\\"]}\"]"));
    equal("Json: anidado, solo las cadenas y en orden", List.of("a", "b", "c"),
        Json.stringArray("[\"a\",[\"b\",{\"c\":1}]]"));
    equal("Json: números, booleanos y null se ignoran", List.of("x"),
        Json.stringArray("[1,true,null,\"x\",2.5]"));
    var large = "a".repeat(1_000_000);
    equal("Json: cadena de un millón de caracteres", List.of(large),
        Json.stringArray("[\"" + large + "\"]"));
    for (var bad : List.of("[\"sin cerrar", "[\"termina en barra\\", "[\"\\u12", "[\"\\uzzzz\"]")) {
      throwing("Json: mal formado lanza: " + bad, RuntimeException.class, () -> Json.stringArray(bad));
    }

    equal("Json: quote simple", "\"a\"", Json.quote("a"));
    equal("Json: quote comillas y barra", "\"\\\"\\\\\"", Json.quote("\"\\"));
    equal("Json: quote escapa <, control, U+2028 y U+2029",
        "\"\\u003c/script>\\u000a\\u0000\\u2028\\u2029\"",
        Json.quote("</script>\n\0\u2028\u2029"));
    var odd = "ñandú 世界 \uD83D\uDE80 \" \\ </x> \u0001";
    equal("Json: quote y lectura dan el original", List.of(odd),
        Json.stringArray("[" + Json.quote(odd) + "]"));
    throwing("Json: quote de null", NullPointerException.class, () -> Json.quote(null));
  }

  private static void assetPath() {
    path("/index.html", "erid://localhost/index.html");
    path("/assets/a-1_B.2.js", "erid://localhost/assets/a-1_B.2.js");
    path("/a.js", "erid://localhost/a.js?v=1&x=|%zz#frag");
    path("/a.js", "erid://localhost/a.js#?|");
    path("/a..b", "erid://localhost/a..b");
    for (var uri : List.of("erid://localhost", "erid://localhost/", "erid://localhost/a/",
        "erid://localhost//a", "erid://localhost/a//b", "erid://localhost/..",
        "erid://localhost/../a", "erid://localhost/a/../b", "erid://localhost/./a",
        "erid://localhost/.oculto", "erid://localhost/%2e%2e/a", "erid://localhost/a%2fb",
        "erid://localhost/a|b", "erid://localhost/a%20b", "erid://localhost/a b",
        "erid://localhost/a\\b", "erid://localhost/ñ", "erid://localhost:80/a",
        "erid://otro/a", "erid://localhost.ajeno/a", "http://localhost/a", "ERID://localhost/a")) {
      path(null, uri);
    }
    var deep = "/a".repeat(5_000);
    equal("ruta: 5000 segmentos sin desbordar la pila", deep, AssetRules.path("erid://localhost" + deep));
    equal("ruta: 5000 segmentos con traversal al final", null,
        AssetRules.path("erid://localhost" + deep + "/.."));

    equal("contentType nulo", "application/octet-stream",
        AssetRules.contentType(new Asset(null, java.io.InputStream::nullInputStream)));
    equal("contentType en blanco", "application/octet-stream",
        AssetRules.contentType(new Asset(" ", java.io.InputStream::nullInputStream)));
    equal("contentType dado", "text/css",
        AssetRules.contentType(new Asset("text/css", java.io.InputStream::nullInputStream)));
  }

  private static void crashPolicy() {
    long second = 1_000_000_000L;
    var policy = new CrashPolicy();
    equal("caída: la primera recarga", true, policy.shouldReload(-5 * second));
    equal("caída: otra a los 29 s cierra", false, policy.shouldReload(24 * second));
    equal("caída: el plazo no se renueva al cerrar; a los 30 s recarga", true,
        policy.shouldReload(25 * second));
    equal("caída: y otra enseguida cierra", false, policy.shouldReload(26 * second));
  }

  private static void loadLimiter() {
    var clock = new AtomicLong();
    var limiter = new LoadLimiter(2, Duration.ofSeconds(30), clock::get);
    var first = limiter.ticket();
    var second = limiter.ticket();
    equal("cargas: hay hueco", LoadLimiter.Outcome.ACQUIRED, outcome(acquiring(first)));
    equal("cargas: y otro", LoadLimiter.Outcome.ACQUIRED, outcome(acquiring(second)));

    // Cola de 4 sobre 2 huecos ocupados: se libera uno cada 20 s, 80 s en total.
    var held = new java.util.ArrayDeque<>(List.of(first, second));
    var queue = new java.util.ArrayList<LoadLimiter.Ticket>();
    var results = new java.util.ArrayList<CompletableFuture<LoadLimiter.Outcome>>();
    for (int i = 0; i < 4; i++) {
      queue.add(limiter.ticket());
      results.add(acquiring(queue.get(i)));
    }
    for (int waiting = 4; waiting > 0; waiting--) {
      awaitWaiting(limiter, waiting);
      clock.addAndGet(20 * SECOND);
      limiter.recheck();
      awaitWaiting(limiter, waiting);
      held.poll().release();
      awaitWaiting(limiter, waiting - 1);
      // Entra una cualquiera de las que esperan.
      var next = CompletableFuture.anyOf(results.toArray(CompletableFuture[]::new));
      next.completeOnTimeout(null, 2, TimeUnit.SECONDS).join();
      for (int i = 0; i < results.size(); i++) {
        if (results.get(i).isDone()) {
          if (outcome(results.get(i)) == LoadLimiter.Outcome.ACQUIRED) {
            held.add(queue.get(i));
          }
          queue.remove(i);
          results.remove(i);
          break;
        }
      }
    }
    check("cargas: una cola que avanza no caduca aunque dure 80 s",
        queue.isEmpty() && held.size() == 2, "en cola " + queue.size() + ", con hueco " + held.size());

    var starved = acquiring(limiter.ticket());
    awaitWaiting(limiter, 1);
    clock.addAndGet(29 * SECOND);
    limiter.recheck();
    awaitWaiting(limiter, 1);
    check("cargas: a los 29 s sin avances sigue esperando", !starved.isDone(), starved);
    clock.addAndGet(2 * SECOND);
    limiter.recheck();
    equal("cargas: a los 30 s sin avances caduca", LoadLimiter.Outcome.TIMEOUT, outcome(starved));

    var queued = limiter.ticket();
    var waiting = acquiring(queued);
    awaitWaiting(limiter, 1);
    limiter.advance();
    equal("cargas: quien esperaba en la generación anterior queda obsoleto",
        LoadLimiter.Outcome.STALE, outcome(waiting));
    var fresh = List.of(limiter.ticket(), limiter.ticket());
    check("cargas: las retenidas de la generación 1 no ocupan la 2",
        fresh.stream().allMatch(t -> outcome(acquiring(t)) == LoadLimiter.Outcome.ACQUIRED), "");

    for (var old : held) {
      check("cargas: la generación anterior se reconoce", old.stale(), "");
      old.release();
    }
    fresh.get(0).release();
    fresh.get(0).release();
    queued.release();
    // En la generación 2: los dos huecos libres y ni uno más.
    equal("cargas: soltar dos veces no crea huecos: entra uno",
        LoadLimiter.Outcome.ACQUIRED, outcome(acquiring(limiter.ticket())));
    var extra = acquiring(limiter.ticket());
    awaitWaiting(limiter, 1);
    check("cargas: y el siguiente espera", !extra.isDone(), extra);
    limiter.advance();

    clock.addAndGet(300 * SECOND);
    var idle = new LoadLimiter(1, Duration.ofSeconds(30), clock::get);
    var holder = idle.ticket();
    outcome(acquiring(holder));
    clock.addAndGet(300 * SECOND);
    var late = acquiring(idle.ticket());
    awaitWaiting(idle, 1);
    check("cargas: tras un rato inactivo no se caduca de entrada", !late.isDone(), late);
    holder.release();
    equal("cargas: y entra al liberarse", LoadLimiter.Outcome.ACQUIRED, outcome(late));
  }

  private static final long SECOND = 1_000_000_000L;

  private static CompletableFuture<LoadLimiter.Outcome> acquiring(LoadLimiter.Ticket ticket) {
    var result = new CompletableFuture<LoadLimiter.Outcome>();
    Thread.ofVirtual().start(() -> {
      try {
        result.complete(ticket.acquire());
      } catch (InterruptedException e) {
        result.completeExceptionally(e);
      }
    });
    return result;
  }

  /** null si no termina: así una prueba rota falla en lugar de colgarse. */
  private static LoadLimiter.Outcome outcome(CompletableFuture<LoadLimiter.Outcome> result) {
    try {
      return result.get(2, TimeUnit.SECONDS);
    } catch (Exception e) {
      return null;
    }
  }

  private static void awaitWaiting(LoadLimiter limiter, int count) {
    long deadline = System.nanoTime() + 2 * SECOND;
    while (limiter.waiting() != count && System.nanoTime() < deadline) {
      Thread.onSpinWait();
    }
  }

  private static void path(String expected, String uri) {
    equal("ruta: " + uri + (expected == null ? " rechazada" : ""), expected, AssetRules.path(uri));
  }

  private static int failures;

  private static void check(String name, boolean ok, Object seen) {
    System.out.println((ok ? "OK    unit: " : "FALLO unit: ") + name + (ok ? "" : " -> " + seen));
    if (!ok) {
      failures++;
    }
  }

  private static void equal(String name, Object expected, Object actual) {
    check(name, Objects.equals(expected, actual), actual);
  }

  private static void throwing(String name, Class<? extends Throwable> expected, Runnable action) {
    try {
      action.run();
      check(name, false, "no lanzó");
    } catch (Throwable e) {
      check(name, expected.isInstance(e), e);
    }
  }
}
