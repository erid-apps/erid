package dev.erid.webview.avaje;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Lo que Erid vigila del WebView (ADR 0003): deniega toda solicitud de permiso de WebKit y dice si
 * el documento principal es del origen de la aplicación. Recibe el WebView antes de la primera
 * página; hasta entonces no se fía de ninguna. Todo en el hilo de la interfaz.
 */
final class PageGuard {

  private static final System.Logger LOG = System.getLogger("erid");
  private static final Linker LINKER = Linker.nativeLinker();
  private static final SymbolLookup WEBKIT = library("libwebkitgtk-6.0.so.4");
  private static final SymbolLookup GOBJECT = library("libgobject-2.0.so.0");

  private static final MethodHandle GET_URI = function(
      WEBKIT, "webkit_web_view_get_uri", FunctionDescriptor.of(ADDRESS, ADDRESS));
  private static final MethodHandle DENY = function(
      WEBKIT, "webkit_permission_request_deny", FunctionDescriptor.ofVoid(ADDRESS));
  private static final MethodHandle TYPE_NAME = function(
      GOBJECT, "g_type_name_from_instance", FunctionDescriptor.of(ADDRESS, ADDRESS));
  private static final MethodHandle CONNECT = function(GOBJECT, "g_signal_connect_data",
      FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT));

  private static String origin;
  private static MemorySegment view;
  private static boolean failed;

  private PageGuard() {}

  /** Antes de que exista el WebView. */
  static void expect(String expected) {
    origin = expected;
  }

  /**
   * Con cada carga; solo la primera hace algo. Si no se puede conectar la señal, no se guarda el
   * WebView y {@link #trusted} sigue en false. No puede lanzar: se llama desde código nativo.
   */
  static void attach(MemorySegment candidate) {
    if (view != null || failed) {
      return;
    }
    try (var arena = Arena.ofConfined()) {
      var handler = LINKER.upcallStub(
          MethodHandles.lookup().findStatic(PageGuard.class, "permissionRequest",
              MethodType.methodType(
                  int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)),
          FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS), Arena.global());
      // Sin G_CONNECT_AFTER: antes del manejador por defecto de WebKit.
      var id = (long) CONNECT.invokeExact(candidate, arena.allocateFrom("permission-request"),
          handler, MemorySegment.NULL, MemorySegment.NULL, 0);
      if (id == 0) {
        throw new IllegalStateException("señal desconocida: permission-request");
      }
      view = candidate;
    } catch (Throwable e) {
      failed = true;
      LOG.log(System.Logger.Level.ERROR,
          "no se pudo vigilar el WebView: se ignoran todos los mensajes de la página", e);
    }
  }

  /** Si el documento principal es del origen de la aplicación. No identifica el marco emisor. */
  static boolean trusted() {
    if (view == null) {
      return false;
    }
    try {
      var uri = (MemorySegment) GET_URI.invokeExact(view);
      return uri.address() != 0
          && Origin.matches(uri.reinterpret(Long.MAX_VALUE).getString(0), origin);
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "no se pudo comprobar el origen", e);
      return false;
    }
  }

  /** Solo distingue el aviso de un descarte: ante un fallo devuelve false. */
  static boolean noDocument() {
    if (view == null) {
      return false;
    }
    try {
      var uri = (MemorySegment) GET_URI.invokeExact(view);
      return Origin.absent(
          uri.address() == 0 ? null : uri.reinterpret(Long.MAX_VALUE).getString(0));
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "no se pudo comprobar el origen", e);
      return false;
    }
  }

  /** Upcall: deniega y devuelve TRUE. No toma referencia a la solicitud ni puede lanzar. */
  private static int permissionRequest(
      MemorySegment webView, MemorySegment request, MemorySegment data) {
    try {
      if (request.address() != 0) {
        DENY.invokeExact(request);
        // La cadena es de GLib: no se libera.
        var name = (MemorySegment) TYPE_NAME.invokeExact(request);
        LOG.log(System.Logger.Level.WARNING, "permiso denegado: "
            + (name.address() == 0 ? "tipo desconocido"
                : name.reinterpret(Long.MAX_VALUE).getString(0)));
      }
    } catch (Throwable e) {
      try {
        System.err.println("erid: fallo al denegar un permiso: " + e);
      } catch (Throwable ignored) {
        // Nada puede cruzar a código nativo.
      }
    }
    return 1;
  }

  private static SymbolLookup library(String name) {
    return SymbolLookup.libraryLookup(name, Arena.global());
  }

  private static MethodHandle function(
      SymbolLookup library, String name, FunctionDescriptor descriptor) {
    return LINKER.downcallHandle(library.findOrThrow(name), descriptor);
  }
}
