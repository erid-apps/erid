package dev.erid.webview.avaje;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.CharacterCodingException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Lee el texto del portapapeles con GDK, por partes y sin bloquear (ADR 0003). No pasa por WebKit,
 * así que el único control es el de Erid, ya hecho al llegar aquí.
 *
 * <p>Todo, el plazo incluido, ocurre en el hilo de la interfaz: no hay sincronización. Cada lectura
 * se busca por número. Al contestarla o darla por perdida queda libre el turno, pero su
 * {@code GCancellable} vive hasta el último callback de GIO, que puede tardar o no llegar nunca.
 */
final class ClipboardReader {

  private static final System.Logger LOG = System.getLogger("erid");
  private static final Duration TIMEOUT = Duration.ofSeconds(5);
  private static final long BLOCK = 64 * 1024;
  // GIOErrorEnum (gio/gioenums.h).
  private static final int NOT_FOUND = 1;
  private static final int NOT_SUPPORTED = 15;
  private static final long G_TYPE_STRING = 16 << 2;

  private static final Linker LINKER = Linker.nativeLinker();
  private static final SymbolLookup GTK = library("libgtk-4.so.1");
  private static final SymbolLookup GIO = library("libgio-2.0.so.0");
  private static final SymbolLookup GLIB = library("libglib-2.0.so.0");
  private static final SymbolLookup GOBJECT = library("libgobject-2.0.so.0");

  private static final MethodHandle DISPLAY = function(GTK, "gdk_display_get_default", ADDRESS);
  private static final MethodHandle CLIPBOARD =
      function(GTK, "gdk_display_get_clipboard", ADDRESS, ADDRESS);
  private static final MethodHandle FORMATS =
      function(GTK, "gdk_clipboard_get_formats", ADDRESS, ADDRESS);
  private static final MethodHandle HAS_TYPE = function(
      GTK, "gdk_content_formats_contain_gtype", JAVA_INT, ADDRESS, JAVA_LONG);
  private static final MethodHandle HAS_MIME = function(
      GTK, "gdk_content_formats_contain_mime_type", JAVA_INT, ADDRESS, ADDRESS);
  private static final MethodHandle READ = procedure(GTK, "gdk_clipboard_read_async",
      ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle READ_FINISH = function(
      GTK, "gdk_clipboard_read_finish", ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle CANCELLABLE = function(GIO, "g_cancellable_new", ADDRESS);
  private static final MethodHandle CANCEL = procedure(GIO, "g_cancellable_cancel", ADDRESS);
  private static final MethodHandle BYTES_READ = procedure(GIO, "g_input_stream_read_bytes_async",
      ADDRESS, JAVA_LONG, JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle BYTES_FINISH = function(
      GIO, "g_input_stream_read_bytes_finish", ADDRESS, ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle CLOSE = procedure(
      GIO, "g_input_stream_close_async", ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle IO_ERROR = function(GIO, "g_io_error_quark", JAVA_INT);
  private static final MethodHandle MATCHES =
      function(GLIB, "g_error_matches", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT);
  private static final MethodHandle ERROR_FREE = procedure(GLIB, "g_error_free", ADDRESS);
  private static final MethodHandle BYTES_DATA =
      function(GLIB, "g_bytes_get_data", ADDRESS, ADDRESS, ADDRESS);
  private static final MethodHandle BYTES_UNREF = procedure(GLIB, "g_bytes_unref", ADDRESS);
  private static final MethodHandle UNREF = procedure(GOBJECT, "g_object_unref", ADDRESS);

  // gdk_clipboard_read_async puede usarlos después de volver: viven lo que el proceso.
  private static final MemorySegment MIME_TYPES = mimeTypes();

  private static final class Read {
    final long key;
    final String id;
    final ClipboardText text = new ClipboardText();
    MemorySegment cancellable;
    MemorySegment stream;
    boolean done;

    Read(long key, String id) {
      this.key = key;
      this.id = id;
    }
  }

  /** Lecturas a las que GIO todavía debe el último callback. */
  private static final Map<Long, Read> PENDING = new HashMap<>();
  private static AvajeWindow window;
  private static MemorySegment opened;
  private static MemorySegment received;
  private static Read current;
  private static long last;

  private ClipboardReader() {}

  /** Empieza una lectura para la llamada {@code id}; la contestará más tarde. */
  static void read(AvajeWindow target, String id) {
    window = target;
    if (current != null) {
      fail(id, "clipboard_busy", "ya hay una lectura en curso");
      return;
    }
    var read = new Read(++last, id);
    try {
      callbacks();
      var display = (MemorySegment) DISPLAY.invokeExact();
      var clipboard = display.address() == 0
          ? MemorySegment.NULL : (MemorySegment) CLIPBOARD.invokeExact(display);
      if (clipboard.address() == 0) {
        unavailable(id);
        return;
      }
      if (!offersText(clipboard)) {
        noText(id);
        return;
      }
      read.cancellable = (MemorySegment) CANCELLABLE.invokeExact();
      PENDING.put(read.key, read);
      current = read;
      READ.invokeExact(clipboard, MIME_TYPES, 0, read.cancellable, opened,
          MemorySegment.ofAddress(read.key));
      Thread.ofVirtual().name("erid-clipboard-timeout").start(() -> expireLater(read.key));
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "no se pudo leer el portapapeles", e);
      PENDING.remove(read.key);
      current = null;
      unavailable(id);
    }
  }

  /**
   * Hay que mirarlo antes: en X11, pedir texto a quien solo ofrece otra cosa no da error, sino un
   * flujo vacío. Un dueño externo anuncia sus tipos y GDK les añade los de Java que sabe obtener;
   * el contenido propio puede tener solo uno de los dos.
   */
  private static boolean offersText(MemorySegment clipboard) throws Throwable {
    var formats = (MemorySegment) FORMATS.invokeExact(clipboard);
    return (int) HAS_TYPE.invokeExact(formats, G_TYPE_STRING) != 0
        || (int) HAS_MIME.invokeExact(formats, MIME_TYPES.getAtIndex(ADDRESS, 0)) != 0
        || (int) HAS_MIME.invokeExact(formats, MIME_TYPES.getAtIndex(ADDRESS, 1)) != 0;
  }

  /** La página que pidió la lectura deja de existir o la ventana se cierra: no se contesta. */
  static void discard() {
    if (current != null) {
      var read = current;
      settle(read);
      cancel(read);
    }
  }

  private static void expireLater(long key) {
    try {
      Thread.sleep(TIMEOUT);
    } catch (InterruptedException e) {
      return;
    }
    // Con la ventana cerrada la tarea no llega a ejecutarse.
    window.dispatch(() -> {
      var read = PENDING.get(key);
      if (read != null && !read.done) {
        settle(read);
        cancel(read);
        unavailable(read.id);
      }
    });
  }

  /** Upcall: primer paso, con el flujo abierto. No puede lanzar. */
  private static void opened(MemorySegment clipboard, MemorySegment result, MemorySegment data) {
    Read read = null;
    try (var arena = Arena.ofConfined()) {
      read = PENDING.get(data.address());
      if (read == null) {
        return;
      }
      var error = arena.allocate(ADDRESS);
      // El tipo elegido no se pide: la cadena sería de GDK y no hace falta.
      var stream = (MemorySegment) READ_FINISH.invokeExact(
          clipboard, result, MemorySegment.NULL, error);
      if (stream.address() == 0) {
        failed(read, error.get(ADDRESS, 0));
        return;
      }
      read.stream = stream;
      next(read);
    } catch (Throwable e) {
      crashed(read, e);
    }
  }

  /** Upcall: un bloque leído, o el final. No puede lanzar. */
  private static void received(MemorySegment stream, MemorySegment result, MemorySegment data) {
    Read read = null;
    try (var arena = Arena.ofConfined()) {
      read = PENDING.get(data.address());
      if (read == null) {
        return;
      }
      var error = arena.allocate(ADDRESS);
      var bytes = (MemorySegment) BYTES_FINISH.invokeExact(stream, result, error);
      if (bytes.address() == 0) {
        failed(read, error.get(ADDRESS, 0));
        return;
      }
      byte[] block;
      try {
        var size = arena.allocate(JAVA_LONG);
        var start = (MemorySegment) BYTES_DATA.invokeExact(bytes, size);
        long length = size.get(JAVA_LONG, 0);
        // Con longitud 0 el puntero puede ser NULL.
        block = length == 0 ? new byte[0] : start.reinterpret(length).toArray(JAVA_BYTE);
      } finally {
        BYTES_UNREF.invokeExact(bytes);
      }
      if (read.done) {
        release(read);
      } else if (block.length == 0) {
        complete(read);
      } else if (read.text.add(block)) {
        next(read);
      } else {
        settle(read);
        fail(read.id, "clipboard_too_large", "el texto supera 1 MiB");
        release(read);
      }
    } catch (Throwable e) {
      crashed(read, e);
    }
  }

  private static void next(Read read) throws Throwable {
    if (read.done) {
      release(read);
    } else {
      BYTES_READ.invokeExact(read.stream, BLOCK, 0, read.cancellable, received,
          MemorySegment.ofAddress(read.key));
    }
  }

  private static void complete(Read read) throws Throwable {
    settle(read);
    try {
      window.reply("result", read.id, Json.quote(read.text.decode()));
    } catch (CharacterCodingException e) {
      fail(read.id, "clipboard_invalid_text", "el texto no es UTF-8 válido");
    }
    release(read);
  }

  /** GIO devolvió un error: fue su último callback. */
  private static void failed(Read read, MemorySegment error) throws Throwable {
    boolean noText = false;
    if (error.address() != 0) {
      var domain = (int) IO_ERROR.invokeExact();
      noText = (int) MATCHES.invokeExact(error, domain, NOT_SUPPORTED) != 0
          || (int) MATCHES.invokeExact(error, domain, NOT_FOUND) != 0;
      ERROR_FREE.invokeExact(error);
    }
    if (!read.done) {
      settle(read);
      if (noText) {
        noText(read.id);
      } else {
        unavailable(read.id);
      }
    }
    release(read);
  }

  private static void settle(Read read) {
    read.done = true;
    if (current == read) {
      current = null;
    }
  }

  /** Solo cuando GIO ya no va a llamar más por esta lectura. */
  private static void release(Read read) throws Throwable {
    PENDING.remove(read.key);
    if (read.stream != null) {
      // GIO retiene el flujo mientras lo cierra.
      CLOSE.invokeExact(
          read.stream, 0, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL);
      UNREF.invokeExact(read.stream);
    }
    UNREF.invokeExact(read.cancellable);
  }

  private static void cancel(Read read) {
    try {
      CANCEL.invokeExact(read.cancellable);
    } catch (Throwable e) {
      LOG.log(System.Logger.Level.ERROR, "g_cancellable_cancel", e);
    }
  }

  /** Fallo de Java dentro de un callback: nada puede cruzar a código nativo. */
  private static void crashed(Read read, Throwable failure) {
    try {
      LOG.log(System.Logger.Level.ERROR, "falló la lectura del portapapeles", failure);
      if (read != null && !read.done) {
        settle(read);
        unavailable(read.id);
      }
      if (read != null && PENDING.containsKey(read.key)) {
        release(read);
      }
    } catch (Throwable ignored) {
      // Sin forma de informar.
    }
  }

  private static void noText(String id) {
    fail(id, "clipboard_no_text", "no hay texto en el portapapeles");
  }

  private static void unavailable(String id) {
    fail(id, "clipboard_unavailable", "no se pudo leer el portapapeles");
  }

  /** En el log, solo el código: nunca contenido ni tamaño del portapapeles. */
  private static void fail(String id, String code, String message) {
    LOG.log(System.Logger.Level.WARNING, "portapapeles: " + code);
    window.reply("error", id, code, message);
  }

  private static void callbacks() throws ReflectiveOperationException {
    if (opened != null) {
      return;
    }
    var descriptor = FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS);
    var type = MethodType.methodType(
        void.class, MemorySegment.class, MemorySegment.class, MemorySegment.class);
    // findStatic con argumentos constantes en cada sitio: así Native Image registra el método.
    received = LINKER.upcallStub(
        MethodHandles.lookup().findStatic(ClipboardReader.class, "received", type),
        descriptor, Arena.global());
    opened = LINKER.upcallStub(
        MethodHandles.lookup().findStatic(ClipboardReader.class, "opened", type),
        descriptor, Arena.global());
  }

  private static MemorySegment mimeTypes() {
    var arena = Arena.global();
    var types = arena.allocate(ADDRESS, 3);
    types.setAtIndex(ADDRESS, 0, arena.allocateFrom("text/plain;charset=utf-8"));
    types.setAtIndex(ADDRESS, 1, arena.allocateFrom("text/plain"));
    types.setAtIndex(ADDRESS, 2, MemorySegment.NULL);
    return types;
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
