package dev.erid.demo;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Guarda lo que Erid escribe en su log, para comprobar lo que desde la página no se ve. */
final class EridLog {

  private static final List<String> LINES = new CopyOnWriteArrayList<>();
  // Referencia fuerte: java.util.logging puede recoger un Logger sin ella, con su Handler.
  private static final Logger LOGGER = Logger.getLogger("erid");

  private EridLog() {}

  static void capture() {
    LOGGER.addHandler(new Handler() {
      @Override
      public void publish(LogRecord record) {
        LINES.add(record.getMessage());
      }

      @Override
      public void flush() {}

      @Override
      public void close() {}
    });
  }

  static long count(String text) {
    return LINES.stream().filter(line -> line != null && line.contains(text)).count();
  }
}
