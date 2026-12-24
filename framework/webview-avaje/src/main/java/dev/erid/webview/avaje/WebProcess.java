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
 * Caída de {@code WebKitWebProcess}: sin esto la ventana quedaría inservible y nadie se enteraría.
 * A la primera se recarga la página; si vuelve a caer enseguida, se cierra la ventana.
 *
 * <p>Avaje no expone el WebView y lo mete en la ventana al cargar la primera página: se espera a
 * {@code notify::child}. Todo ocurre en el hilo de la interfaz.
 */
final class WebProcess {

  private static final Linker LINKER = Linker.nativeLinker();
  private static final CrashPolicy POLICY = new CrashPolicy();
  private static final String[] REASONS = {"fallo", "límite de memoria", "terminado por la API"};

  private static AvajeWindow window;
  private static MemorySegment webView;
  private static String startUri;

  private WebProcess() {}

  /**
   * Antes de {@code run()}. {@code gtkWindow} es la ventana nativa y {@code start} la página inicial.
   */
  static void watch(MemorySegment gtkWindow, AvajeWindow target, String start) {
    window = target;
    startUri = start;
    try {
      // findStatic con argumentos constantes en cada sitio: así Native Image registra el método.
      connect(gtkWindow, "notify::child", MethodHandles.lookup().findStatic(WebProcess.class,
              "childChanged", MethodType.methodType(
                  void.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)),
          FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS));
    } catch (Throwable e) {
      throw new IllegalStateException("no se pudo vigilar el proceso web", e);
    }
  }

  /** Upcall: no puede lanzar. */
  private static void childChanged(MemorySegment gtkWindow, MemorySegment property, MemorySegment data) {
    try {
      var gtk = SymbolLookup.libraryLookup("libgtk-4.so.1", Arena.global());
      var child = (MemorySegment) function(gtk, "gtk_window_get_child",
          FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(gtkWindow);
      if (child.address() != 0 && webView == null) {
        webView = child;
        connect(child, "web-process-terminated", MethodHandles.lookup().findStatic(WebProcess.class,
                "terminated", MethodType.methodType(
                    void.class, MemorySegment.class, int.class, MemorySegment.class)),
            FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT, ADDRESS));
      }
    } catch (Throwable e) {
      System.err.println("erid: no se pudo vigilar el proceso web: " + e);
    }
  }

  /** Upcall de {@code web-process-terminated}: no puede lanzar. */
  private static void terminated(MemorySegment view, int reason, MemorySegment data) {
    try {
      if (window.isClosed()) {
        return;
      }
      var cause = reason >= 0 && reason < REASONS.length ? REASONS[reason] : "motivo " + reason;
      if (POLICY.shouldReload(System.nanoTime())) {
        System.err.println("erid: el proceso web terminó (" + cause + "); se recarga la página");
        // Los eventos se guardan hasta que la página nueva llame a ready().
        window.pageLoading();
        // Fuera de la emisión de la señal: no se toca la vista mientras WebKit la está avisando.
        window.dispatchLater(WebProcess::reload);
      } else {
        System.err.println("erid: el proceso web volvió a terminar (" + cause + ") antes de "
            + CrashPolicy.COOLDOWN.toSeconds() + " s; se cierra la ventana");
        window.dispatchLater(window::close);
      }
    } catch (Throwable e) {
      System.err.println("erid: fallo al tratar la caída del proceso web: " + e);
    }
  }

  private static void reload() {
    if (window.isClosed()) {
      return;
    }
    try {
      var webkit = SymbolLookup.libraryLookup("libwebkitgtk-6.0.so.4", Arena.global());
      var uri = (MemorySegment) function(webkit, "webkit_web_view_get_uri",
          FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(webView);
      if (uri.address() == 0 || uri.reinterpret(Long.MAX_VALUE).getString(0).isEmpty()) {
        // Cayó antes de terminar la primera carga: no hay nada que recargar.
        try (var arena = Arena.ofConfined()) {
          function(webkit, "webkit_web_view_load_uri", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS))
              .invokeExact(webView, arena.allocateFrom(startUri));
        }
      } else {
        function(webkit, "webkit_web_view_reload", FunctionDescriptor.ofVoid(ADDRESS))
            .invokeExact(webView);
      }
    } catch (Throwable e) {
      System.err.println("erid: no se pudo recargar, se cierra la ventana: " + e);
      window.close();
    }
  }

  private static void connect(MemorySegment instance, String signal, MethodHandle handler,
      FunctionDescriptor descriptor) throws Throwable {
    var callback = LINKER.upcallStub(handler, descriptor, Arena.global());
    var gobject = SymbolLookup.libraryLookup("libgobject-2.0.so.0", Arena.global());
    var signalConnect = function(gobject, "g_signal_connect_data", FunctionDescriptor.of(
        JAVA_LONG, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT));
    try (var arena = Arena.ofConfined()) {
      var id = (long) signalConnect.invokeExact(instance, arena.allocateFrom(signal), callback,
          MemorySegment.NULL, MemorySegment.NULL, 0);
      if (id == 0) {
        throw new IllegalStateException("señal desconocida: " + signal);
      }
    }
  }

  private static MethodHandle function(
      SymbolLookup library, String name, FunctionDescriptor descriptor) {
    return LINKER.downcallHandle(library.findOrThrow(name), descriptor);
  }
}
