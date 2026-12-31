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
 * Impide que la página lea el portapapeles: Avaje activa {@code javascript-can-access-clipboard}
 * (en WebKitGTK viene desactivado). Ctrl+C y Ctrl+V no dependen de ese ajuste.
 *
 * <p>Avaje no expone el WebView y solo lo monta en la ventana cuando la primera carga ha terminado,
 * es decir, con sus scripts ya ejecutados. Por eso se engancha a la emisión de {@code load-changed},
 * que llega antes de entregar la primera página.
 */
final class ScriptClipboard {

  private static final Linker LINKER = Linker.nativeLinker();
  private static final SymbolLookup WEBKIT = library("libwebkitgtk-6.0.so.4");
  private static final SymbolLookup GOBJECT = library("libgobject-2.0.so.0");

  private static final MethodHandle VIEW_TYPE =
      function(WEBKIT, "webkit_web_view_get_type", FunctionDescriptor.of(JAVA_LONG));
  private static final MethodHandle SIGNAL_LOOKUP = function(
      GOBJECT, "g_signal_lookup", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG));
  private static final MethodHandle ADD_HOOK = function(GOBJECT, "g_signal_add_emission_hook",
      FunctionDescriptor.of(JAVA_LONG, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
  private static final MethodHandle VALUE_OBJECT =
      function(GOBJECT, "g_value_get_object", FunctionDescriptor.of(ADDRESS, ADDRESS));
  private static final MethodHandle VIEW_SETTINGS =
      function(WEBKIT, "webkit_web_view_get_settings", FunctionDescriptor.of(ADDRESS, ADDRESS));
  private static final MethodHandle SET_CLIPBOARD_ACCESS = function(WEBKIT,
      "webkit_settings_set_javascript_can_access_clipboard",
      FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT));

  private ScriptClipboard() {}

  /** Llamar en el hilo de la interfaz, con el WebView ya creado y antes de navegar. */
  static void block() {
    try {
      var type = (long) VIEW_TYPE.invokeExact();
      int signal;
      try (var arena = Arena.ofConfined()) {
        signal = (int) SIGNAL_LOOKUP.invokeExact(arena.allocateFrom("load-changed"), type);
      }
      if (signal == 0) {
        throw new IllegalStateException("señal desconocida: load-changed");
      }
      var hook = LINKER.upcallStub(
          MethodHandles.lookup().findStatic(ScriptClipboard.class, "loadChanged",
              MethodType.methodType(int.class,
                  MemorySegment.class, int.class, MemorySegment.class, MemorySegment.class)),
          FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, ADDRESS), Arena.global());
      var id = (long) ADD_HOOK.invokeExact(
          signal, 0, hook, MemorySegment.NULL, MemorySegment.NULL);
      if (id == 0) {
        throw new IllegalStateException("no se pudo enganchar a load-changed");
      }
    } catch (Throwable e) {
      // Sin el bloqueo no se abre la ventana.
      throw new IllegalStateException("no se pudo bloquear el portapapeles", e);
    }
  }

  /** Upcall: no puede lanzar. {@code values} apunta a los GValue; el primero es el WebView. */
  private static int loadChanged(
      MemorySegment hint, int count, MemorySegment values, MemorySegment data) {
    try {
      var view = (MemorySegment) VALUE_OBJECT.invokeExact(values);
      var settings = (MemorySegment) VIEW_SETTINGS.invokeExact(view);
      SET_CLIPBOARD_ACCESS.invokeExact(settings, 0);
      // El mismo enganche entrega el WebView antes de la primera página.
      PageGuard.attach(view);
    } catch (Throwable e) {
      System.err.println("erid: no se pudo bloquear el portapapeles: " + e);
    }
    return 1; // TRUE: el enganche sigue puesto.
  }

  private static SymbolLookup library(String name) {
    return SymbolLookup.libraryLookup(name, Arena.global());
  }

  private static MethodHandle function(
      SymbolLookup library, String name, FunctionDescriptor descriptor) {
    return LINKER.downcallHandle(library.findOrThrow(name), descriptor);
  }
}
