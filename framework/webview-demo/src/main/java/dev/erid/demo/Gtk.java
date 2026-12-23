package dev.erid.demo;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

/**
 * Solo para la autoprueba: actúa sobre la ventana desde fuera de Erid, como lo haría el
 * escritorio. Llamar en el hilo de la ventana (por ejemplo, desde onReady).
 */
final class Gtk {

  private Gtk() {}

  /** Lo mismo que pulsar el botón de cerrar: emite close-request. */
  static void userClose() {
    var window = window();
    try {
      function("gtk_window_close", FunctionDescriptor.ofVoid(ADDRESS)).invokeExact(window);
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    } finally {
      release(window);
    }
  }

  static String title() {
    var window = window();
    try {
      var title = (MemorySegment) function("gtk_window_get_title",
          FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(window);
      return title.reinterpret(Long.MAX_VALUE).getString(0);
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    } finally {
      release(window);
    }
  }

  /** Devuelve una referencia propia: hay que soltarla o GTK no llega a destruir la ventana. */
  private static MemorySegment window() {
    try {
      var list = (MemorySegment) function("gtk_window_get_toplevels",
          FunctionDescriptor.of(ADDRESS)).invokeExact();
      return (MemorySegment) function("g_list_model_get_item",
          FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT)).invokeExact(list, 0);
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    }
  }

  private static void release(MemorySegment object) {
    try {
      function("g_object_unref", FunctionDescriptor.ofVoid(ADDRESS)).invokeExact(object);
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    }
  }

  private static MethodHandle function(String name, FunctionDescriptor descriptor) {
    var gtk = SymbolLookup.libraryLookup("libgtk-4.so.1", Arena.global());
    return Linker.nativeLinker().downcallHandle(gtk.findOrThrow(name), descriptor);
  }
}
