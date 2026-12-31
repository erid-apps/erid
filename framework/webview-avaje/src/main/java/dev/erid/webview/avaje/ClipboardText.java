package dev.erid.webview.avaje;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Lo que va llegando del portapapeles: con tope, y UTF-8 estricto sobre el total. Sin GTK. */
final class ClipboardText {

  static final int MAX_BYTES = 1 << 20;

  private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

  /** False si con este bloque se pasa el tope: no se guarda nada de él y no se trunca. */
  boolean add(byte[] block) {
    if (block.length > MAX_BYTES - bytes.size()) {
      return false;
    }
    bytes.writeBytes(block);
    return true;
  }

  /** @throws CharacterCodingException si no es UTF-8 válido: no se sustituye ningún carácter */
  String decode() throws CharacterCodingException {
    return StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes.toByteArray()))
        .toString();
  }
}
