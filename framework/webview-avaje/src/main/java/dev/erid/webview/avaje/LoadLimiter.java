package dev.erid.webview.avaje;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

/**
 * Tope de cargas simultáneas por <em>generación</em>: una por página. Al navegar se abre una nueva
 * con todos sus huecos, para que la página no espere detrás de cargas de la anterior. Sin FFM.
 *
 * <p>Quien espera se rinde cuando pasa el plazo entero sin que se libere ningún hueco de su
 * generación: una cola que avanza no caduca por larga que sea.
 */
final class LoadLimiter {

  enum Outcome {
    ACQUIRED, STALE, TIMEOUT
  }

  private final class Generation {
    private final Condition changed = lock.newCondition();
    private int free = slots;
    private long progressed = nanos.getAsLong();
  }

  /** El turno de una petición, ligado a la generación en la que llegó. */
  final class Ticket {
    private final Generation generation;
    private boolean held;

    private Ticket(Generation generation) {
      this.generation = generation;
    }

    /** Bloquea hasta tener hueco, quedar obsoleto o agotar el plazo sin avances. */
    Outcome acquire() throws InterruptedException {
      lock.lock();
      try {
        // El plazo no cuenta antes de llegar: tras un rato sin cargas no se caduca de entrada.
        long arrived = nanos.getAsLong();
        while (generation == current) {
          if (generation.free > 0) {
            generation.free--;
            held = true;
            return Outcome.ACQUIRED;
          }
          long since = generation.progressed - arrived > 0 ? generation.progressed : arrived;
          long remaining = since + patience - nanos.getAsLong();
          if (remaining <= 0) {
            return Outcome.TIMEOUT;
          }
          generation.changed.awaitNanos(remaining);
        }
        return Outcome.STALE;
      } finally {
        lock.unlock();
      }
    }

    boolean stale() {
      lock.lock();
      try {
        return generation != current;
      } finally {
        lock.unlock();
      }
    }

    /** Devuelve el hueco a su generación. Repetirlo, o hacerlo sin tenerlo, no hace nada. */
    void release() {
      lock.lock();
      try {
        if (held) {
          held = false;
          generation.free++;
          generation.progressed = nanos.getAsLong();
          generation.changed.signalAll();
        }
      } finally {
        lock.unlock();
      }
    }
  }

  private final ReentrantLock lock = new ReentrantLock();
  private final int slots;
  private final long patience;
  private final LongSupplier nanos;
  private Generation current;

  LoadLimiter(int slots, Duration patience) {
    this(slots, patience, System::nanoTime);
  }

  /** {@code nanos} es el reloj; las pruebas pasan uno simulado. */
  LoadLimiter(int slots, Duration patience, LongSupplier nanos) {
    this.slots = slots;
    this.patience = patience.toNanos();
    this.nanos = nanos;
    this.current = new Generation();
  }

  Ticket ticket() {
    lock.lock();
    try {
      return new Ticket(current);
    } finally {
      lock.unlock();
    }
  }

  /** Abre una generación y despierta a quienes esperaban en la anterior. */
  void advance() {
    lock.lock();
    try {
      var old = current;
      current = new Generation();
      old.changed.signalAll();
    } finally {
      lock.unlock();
    }
  }

  /** Solo para las pruebas: que quienes esperan vuelvan a mirar el reloj. */
  void recheck() {
    lock.lock();
    try {
      current.changed.signalAll();
    } finally {
      lock.unlock();
    }
  }

  /** Solo para las pruebas. */
  int waiting() {
    lock.lock();
    try {
      return lock.getWaitQueueLength(current.changed);
    } finally {
      lock.unlock();
    }
  }
}
