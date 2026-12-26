package dev.erid.webview.avaje;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import dev.erid.webview.Asset;
import dev.erid.webview.AssetLoader;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;

/**
 * Lo específico de WebKitGTK por FFM: nombre de la aplicación y esquema {@code erid://} en el
 * contexto web por defecto (el que usa Avaje).
 */
final class Linux {

  static final String ORIGIN = "erid://localhost";

  private static AssetLoader assets;
  private static String contentSecurityPolicy;
  private static AvajeWindow window;

  // Cada carga tiene su cuerpo entero en memoria hasta responder: el tope la acota.
  private static final Duration LOAD_PATIENCE = Duration.ofSeconds(30);
  private static final LoadLimiter LOADS = new LoadLimiter(8, LOAD_PATIENCE);

  private static final Linker LINKER = Linker.nativeLinker();
  private static final SymbolLookup WEBKIT = library("libwebkitgtk-6.0.so.4");
  private static final SymbolLookup GLIB = library("libglib-2.0.so.0");
  private static final SymbolLookup GIO = library("libgio-2.0.so.0");
  private static final SymbolLookup GOBJECT = library("libgobject-2.0.so.0");
  private static final SymbolLookup SOUP = library("libsoup-3.0.so.0");
  private static final int SOUP_MESSAGE_HEADERS_RESPONSE = 1;

  private static final MethodHandle GET_URI =
      function(WEBKIT, "webkit_uri_scheme_request_get_uri", ADDRESS, ADDRESS);
  private static final MethodHandle BYTES_NEW =
      function(GLIB, "g_bytes_new", ADDRESS, ADDRESS, JAVA_LONG);
  private static final MethodHandle BYTES_UNREF = procedure(GLIB, "g_bytes_unref", ADDRESS);
  private static final MethodHandle STREAM_NEW =
      function(GIO, "g_memory_input_stream_new_from_bytes", ADDRESS, ADDRESS);
  private static final MethodHandle RESPONSE_NEW =
      function(WEBKIT, "webkit_uri_scheme_response_new", ADDRESS, ADDRESS, JAVA_LONG);
  private static final MethodHandle SET_STATUS =
      procedure(WEBKIT, "webkit_uri_scheme_response_set_status", ADDRESS, JAVA_INT, ADDRESS);
  private static final MethodHandle SET_TYPE =
      procedure(WEBKIT, "webkit_uri_scheme_response_set_content_type", ADDRESS, ADDRESS);
  private static final MethodHandle HEADERS_NEW =
      function(SOUP, "soup_message_headers_new", ADDRESS, JAVA_INT);
  private static final MethodHandle HEADERS_APPEND =
      procedure(SOUP, "soup_message_headers_append", ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle SET_HEADERS =
      procedure(WEBKIT, "webkit_uri_scheme_response_set_http_headers", ADDRESS, ADDRESS);
  private static final MethodHandle FINISH =
      procedure(WEBKIT, "webkit_uri_scheme_request_finish_with_response", ADDRESS, ADDRESS);
  private static final MethodHandle REF = function(GOBJECT, "g_object_ref", ADDRESS, ADDRESS);
  private static final MethodHandle UNREF = procedure(GOBJECT, "g_object_unref", ADDRESS);

  private Linux() {}

  /**
   * Nombra la aplicación para GLib. Sin esto WebKit guarda localStorage en la carpeta común
   * "webkitgtk", compartida con otras aplicaciones. Llamar antes de crear la ventana.
   */
  static void identify(String appId) {
    try (var arena = Arena.ofConfined()) {
      procedure(GLIB, "g_set_prgname", ADDRESS).invokeExact(arena.allocateFrom(appId));
    } catch (Throwable e) {
      throw new IllegalStateException("no se pudo nombrar la aplicación", e);
    }
  }

  /** Envía al compositor lo pendiente, sin despachar ningún evento. En el hilo de la interfaz. */
  static void flushDisplay() {
    try {
      var gtk = library("libgtk-4.so.1");
      var display = (MemorySegment)
          function(gtk, "gdk_display_get_default", ADDRESS).invokeExact();
      procedure(gtk, "gdk_display_flush", ADDRESS).invokeExact(display);
    } catch (Throwable e) {
      System.getLogger("erid").log(System.Logger.Level.ERROR, "gdk_display_flush", e);
    }
  }

  /** La página cambia: las cargas nuevas no esperan detrás de las de la anterior. */
  static void newPage() {
    LOADS.advance();
  }

  /** Llamar en el hilo de la interfaz, con GTK ya iniciado y antes de navegar. */
  static void serve(AssetLoader loader, String policy, AvajeWindow target) {
    assets = loader;
    contentSecurityPolicy = policy;
    window = target;
    try {
      var arena = Arena.global();
      var scheme = arena.allocateFrom("erid");
      var context = (MemorySegment)
          function(WEBKIT, "webkit_web_context_get_default", ADDRESS).invokeExact();
      var callback = LINKER.upcallStub(
          MethodHandles.lookup().findStatic(Linux.class, "request",
              MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class)),
          FunctionDescriptor.ofVoid(ADDRESS, ADDRESS), arena);
      procedure(WEBKIT, "webkit_web_context_register_uri_scheme",
              ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
          .invokeExact(context, scheme, callback, MemorySegment.NULL, MemorySegment.NULL);
    } catch (Throwable e) {
      throw new IllegalStateException("no se pudo registrar el esquema erid://", e);
    }
  }

  /** Lo que se va a responder, ya leído: preparado fuera del hilo de la interfaz. */
  private record Reply(int status, String type, byte[] body) {
    static Reply empty(int status) {
      return new Reply(status, "text/plain", new byte[0]);
    }
  }

  /**
   * Upcall de WebKit, en el hilo de la interfaz. La carga va en un hilo virtual y la respuesta vuelve
   * a este hilo. La referencia propia mantiene viva la petición entre medias, aunque la página la
   * cancele; la suelta {@link #finish}. No puede dejar escapar nada (cerraría el proceso).
   */
  private static void request(MemorySegment request, MemorySegment userData) {
    boolean referenced = false;
    try {
      var ticket = LOADS.ticket();
      var uri = ((MemorySegment) GET_URI.invokeExact(request))
          .reinterpret(Long.MAX_VALUE).getString(0);
      var kept = (MemorySegment) REF.invokeExact(request);
      referenced = true;
      Thread.ofVirtual().name("erid-asset").start(() -> serveOffThread(uri, kept, ticket));
    } catch (Throwable e) {
      System.getLogger("erid").log(System.Logger.Level.ERROR, "no se pudo servir un asset", e);
      send(request, Reply.empty(500));
      if (referenced) {
        unref(request);
      }
    }
  }

  /**
   * En un hilo virtual. El hueco se toma antes de llamar a {@link AssetLoader} y se devuelve cuando la
   * respuesta ya se ha entregado o descartado en el hilo de la interfaz.
   */
  private static void serveOffThread(
      String uri, MemorySegment request, LoadLimiter.Ticket ticket) {
    Reply reply;
    try {
      var outcome = ticket.acquire();
      if (outcome == LoadLimiter.Outcome.TIMEOUT) {
        System.getLogger("erid").log(System.Logger.Level.ERROR, "ningún hueco libre en "
            + LOAD_PATIENCE.toSeconds() + " s para cargar un asset: " + uri);
      }
      // Sin página que lo lea (cerrando, o ya se navegó) no se llega a pedir a la aplicación.
      reply = outcome == LoadLimiter.Outcome.ACQUIRED && !window.isClosed() && !ticket.stale()
          ? load(uri)
          : Reply.empty(503);
    } catch (InterruptedException e) {
      reply = Reply.empty(503);
    }
    var answer = reply;
    boolean queued = false;
    try {
      window.dispatch(() -> finish(request, answer, ticket));
      queued = true;
    } finally {
      // Con la ventana cerrándose el bucle puede haber terminado y finish no llegar a ejecutarse.
      if (!queued || window.isClosed()) {
        ticket.release();
      }
    }
  }

  /** En un hilo virtual. Siempre devuelve algo: cualquier fallo, también un {@link Error}, es 500. */
  private static Reply load(String uri) {
    try {
      var path = AssetRules.path(uri);
      var asset = path == null ? null : assets.load(path).orElse(null);
      if (asset == null) {
        return Reply.empty(404);
      }
      try (var in = asset.body().open()) {
        return new Reply(200, AssetRules.contentType(asset), in.readAllBytes());
      }
    } catch (Throwable e) {
      System.getLogger("erid").log(System.Logger.Level.ERROR, "no se pudo servir un asset", e);
      return Reply.empty(500);
    }
  }

  /**
   * En el hilo de la interfaz. Con la ventana cerrándose ya no hay página que espere: no se responde,
   * solo se suelta la petición. Si el bucle ya terminó, esto no llega a ejecutarse.
   */
  private static void finish(
      MemorySegment request, Reply reply, LoadLimiter.Ticket ticket) {
    try {
      if (!window.isClosed()) {
        send(request, reply);
      }
    } finally {
      unref(request);
      ticket.release();
    }
  }

  /** Una petición sin respuesta dejaría la página esperando: si falla, se intenta con 500. */
  private static void send(MemorySegment request, Reply reply) {
    try {
      respond(request, reply.status(), reply.type(), reply.body());
    } catch (Throwable e) {
      System.getLogger("erid").log(System.Logger.Level.ERROR, "no se pudo responder un asset", e);
      try {
        respond(request, 500, "text/plain", new byte[0]);
      } catch (Throwable again) {
        System.getLogger("erid").log(System.Logger.Level.ERROR, "tampoco se pudo responder", again);
      }
    }
  }

  private static void unref(MemorySegment object) {
    try {
      UNREF.invokeExact(object);
    } catch (Throwable e) {
      System.getLogger("erid").log(System.Logger.Level.ERROR, "g_object_unref", e);
    }
  }

  private static void respond(MemorySegment request, int status, String type, byte[] body)
      throws Throwable {
    try (var arena = Arena.ofConfined()) {
      var data = arena.allocate(Math.max(1, body.length));
      data.copyFrom(MemorySegment.ofArray(body));
      // g_bytes_new copia los datos: la memoria de la arena puede liberarse al salir.
      var bytes = (MemorySegment) BYTES_NEW.invokeExact(data, (long) body.length);
      var stream = (MemorySegment) STREAM_NEW.invokeExact(bytes);
      var response = (MemorySegment) RESPONSE_NEW.invokeExact(stream, (long) body.length);
      SET_STATUS.invokeExact(response, status, MemorySegment.NULL);
      SET_TYPE.invokeExact(response, arena.allocateFrom(type));
      // Van en todas las respuestas, también las de error. WebKit se queda con las cabeceras.
      var headers = (MemorySegment) HEADERS_NEW.invokeExact(SOUP_MESSAGE_HEADERS_RESPONSE);
      header(arena, headers, "Content-Security-Policy", contentSecurityPolicy);
      header(arena, headers, "X-Content-Type-Options", "nosniff");
      // Además de SET_TYPE: con nosniff, WebKit mira el tipo de un <script> clásico en la cabecera
      // (el de un módulo, en el de la respuesta). Sin ella no se ejecuta.
      header(arena, headers, "Content-Type", type);
      SET_HEADERS.invokeExact(response, headers);
      FINISH.invokeExact(request, response);
      UNREF.invokeExact(response);
      UNREF.invokeExact(stream);
      BYTES_UNREF.invokeExact(bytes);
    }
  }

  private static void header(Arena arena, MemorySegment headers, String name, String value)
      throws Throwable {
    HEADERS_APPEND.invokeExact(headers, arena.allocateFrom(name), arena.allocateFrom(value));
  }

  private static SymbolLookup library(String name) {
    return SymbolLookup.libraryLookup(name, Arena.global());
  }

  private static MethodHandle function(
      SymbolLookup library, String name, MemoryLayout result, MemoryLayout... args) {
    return LINKER.downcallHandle(library.findOrThrow(name), FunctionDescriptor.of(result, args));
  }

  private static MethodHandle procedure(SymbolLookup library, String name, MemoryLayout... args) {
    return LINKER.downcallHandle(library.findOrThrow(name), FunctionDescriptor.ofVoid(args));
  }
}
