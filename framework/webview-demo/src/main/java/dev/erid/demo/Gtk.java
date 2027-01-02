package dev.erid.demo;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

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

  /** Pone texto en el portapapeles desde fuera de la página, como otra parte del escritorio. */
  static void setClipboard(String text) {
    try (var arena = Arena.ofConfined()) {
      var display = (MemorySegment) function("gdk_display_get_default",
          FunctionDescriptor.of(ADDRESS)).invokeExact();
      var clipboard = (MemorySegment) function("gdk_display_get_clipboard",
          FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(display);
      function("gdk_clipboard_set_text", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS))
          .invokeExact(clipboard, arena.allocateFrom(text));
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    }
  }

  /** Como otra aplicación que solo ofrece esos bytes con ese tipo. */
  static void setClipboard(String mimeType, byte[] content) {
    try (var arena = Arena.ofConfined()) {
      var display = (MemorySegment) function("gdk_display_get_default",
          FunctionDescriptor.of(ADDRESS)).invokeExact();
      var clipboard = (MemorySegment) function("gdk_display_get_clipboard",
          FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(display);
      var data = arena.allocate(content.length);
      data.copyFrom(MemorySegment.ofArray(content));
      var bytes = (MemorySegment) function("libglib-2.0.so.0", "g_bytes_new",
          FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG)).invokeExact(data, (long) content.length);
      var provider = (MemorySegment) function("gdk_content_provider_new_for_bytes",
          FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
          .invokeExact(arena.allocateFrom(mimeType), bytes);
      var owned = (int) function("gdk_clipboard_set_content",
          FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)).invokeExact(clipboard, provider);
      // El proveedor y el portapapeles se quedan con sus propias referencias.
      function("libgobject-2.0.so.0", "g_object_unref", FunctionDescriptor.ofVoid(ADDRESS))
          .invokeExact(provider);
      function("libglib-2.0.so.0", "g_bytes_unref", FunctionDescriptor.ofVoid(ADDRESS))
          .invokeExact(bytes);
      if (owned == 0) {
        throw new IllegalStateException("no se pudo ocupar el portapapeles");
      }
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    }
  }

  /** Control positivo de la prueba del portapapeles: devuelve a la página el acceso de Avaje. */
  static void allowScriptClipboard(boolean allowed) {
    var window = window();
    try {
      var view = child(window);
      var settings = (MemorySegment) webkit("webkit_web_view_get_settings",
          FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(view);
      webkit("webkit_settings_set_javascript_can_access_clipboard",
          FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT)).invokeExact(settings, allowed ? 1 : 0);
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    } finally {
      release(window);
    }
  }

  /** La orden de edición que ejecutan Ctrl+C ("Copy") y Ctrl+V ("Paste"), sin pasar por la página. */
  static void editingCommand(String command) {
    var window = window();
    try (var arena = Arena.ofConfined()) {
      var view = child(window);
      webkit("webkit_web_view_execute_editing_command",
          FunctionDescriptor.ofVoid(ADDRESS, ADDRESS))
          .invokeExact(view, arena.allocateFrom(command));
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    } finally {
      release(window);
    }
  }

  /**
   * Carga {@code uri} en el marco principal después de quitar el manejador de decide-policy de
   * Avaje, que es el bloqueo de navegación. Solo para probar lo que queda detrás de él.
   */
  static void loadWithoutNavigationBlock(String uri) {
    var window = window();
    try (var arena = Arena.ofConfined()) {
      var view = child(window);
      var type = (long) webkit("webkit_web_view_get_type",
          FunctionDescriptor.of(JAVA_LONG)).invokeExact();
      var signal = (int) function("libgobject-2.0.so.0", "g_signal_lookup",
          FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG))
          .invokeExact(arena.allocateFrom("decide-policy"), type);
      var removed = (int) function("libgobject-2.0.so.0", "g_signal_handlers_disconnect_matched",
          FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS,
              ADDRESS))
          .invokeExact(view, 1 /* G_SIGNAL_MATCH_ID */, signal, 0, MemorySegment.NULL,
              MemorySegment.NULL, MemorySegment.NULL);
      if (removed != 1) {
        throw new IllegalStateException("manejadores de decide-policy quitados: " + removed);
      }
      webkit("webkit_web_view_load_uri", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS))
          .invokeExact(view, arena.allocateFrom(uri));
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    } finally {
      release(window);
    }
  }

  private static MemorySegment child(MemorySegment window) throws Throwable {
    return (MemorySegment) function("gtk_window_get_child",
        FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(window);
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
    return function("libgtk-4.so.1", name, descriptor);
  }

  private static MethodHandle webkit(String name, FunctionDescriptor descriptor) {
    return function("libwebkitgtk-6.0.so.4", name, descriptor);
  }

  private static MethodHandle function(
      String library, String name, FunctionDescriptor descriptor) {
    var symbols = SymbolLookup.libraryLookup(library, Arena.global());
    return Linker.nativeLinker().downcallHandle(symbols.findOrThrow(name), descriptor);
  }
}
