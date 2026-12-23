package dev.erid.slice;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.URI;
import java.util.Map;

/**
 * Sirve el frontend desde los recursos de Java bajo {@code erid://localhost/}, registrando el
 * esquema en el contexto web por defecto de WebKitGTK 6.0 (el que usa Avaje).
 */
final class Assets {

  static final String START = "erid://localhost/index.html";

  private static final Map<String, String> TYPES = Map.of(
      "html", "text/html", "js", "text/javascript", "css", "text/css", "json", "application/json",
      "svg", "image/svg+xml", "png", "image/png", "woff2", "font/woff2");

  private static final Linker LINKER = Linker.nativeLinker();
  private static final SymbolLookup WEBKIT = library("libwebkitgtk-6.0.so.4");
  private static final SymbolLookup GLIB = library("libglib-2.0.so.0");
  private static final SymbolLookup GIO = library("libgio-2.0.so.0");
  private static final SymbolLookup GOBJECT = library("libgobject-2.0.so.0");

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
  private static final MethodHandle FINISH =
      procedure(WEBKIT, "webkit_uri_scheme_request_finish_with_response", ADDRESS, ADDRESS);
  private static final MethodHandle UNREF = procedure(GOBJECT, "g_object_unref", ADDRESS);

  private Assets() {}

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

  /** Llamar en el hilo de la interfaz, con GTK ya iniciado y antes de navegar. */
  static void register() {
    try {
      var arena = Arena.global();
      var scheme = arena.allocateFrom("erid");
      var context = (MemorySegment)
          function(WEBKIT, "webkit_web_context_get_default", ADDRESS).invokeExact();
      var callback = LINKER.upcallStub(
          MethodHandles.lookup().findStatic(Assets.class, "serve",
              MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class)),
          FunctionDescriptor.ofVoid(ADDRESS, ADDRESS), arena);
      procedure(WEBKIT, "webkit_web_context_register_uri_scheme",
              ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
          .invokeExact(context, scheme, callback, MemorySegment.NULL, MemorySegment.NULL);
    } catch (Throwable e) {
      throw new IllegalStateException("no se pudo registrar el esquema erid://", e);
    }
  }

  /** Upcall de WebKit. No puede dejar escapar excepciones: cerrarían el proceso. */
  private static void serve(MemorySegment request, MemorySegment userData) {
    try {
      var uri = ((MemorySegment) GET_URI.invokeExact(request))
          .reinterpret(Long.MAX_VALUE).getString(0);
      var path = URI.create(uri).getRawPath();
      var body = read(URI.create(uri).getHost(), path);
      var type = body == null ? "text/plain" : TYPES.get(extension(path));
      respond(request, body == null ? 404 : 200, type, body == null ? new byte[0] : body);
    } catch (Throwable e) {
      System.err.println("erid://: " + e);
    }
  }

  /** Solo archivos de web/ con extensión conocida; nada de "..", escapes ni directorios. */
  private static byte[] read(String host, String path) throws IOException {
    if (!"localhost".equals(host) || !path.matches("(/[A-Za-z0-9_-][A-Za-z0-9._-]*)+")
        || !TYPES.containsKey(extension(path))) {
      return null;
    }
    try (var in = Assets.class.getResourceAsStream("/web" + path)) {
      return in == null ? null : in.readAllBytes();
    }
  }

  private static String extension(String path) {
    return path.substring(path.lastIndexOf('.') + 1);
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
      FINISH.invokeExact(request, response);
      UNREF.invokeExact(response);
      UNREF.invokeExact(stream);
      BYTES_UNREF.invokeExact(bytes);
    }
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
