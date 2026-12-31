// SDK de Erid para la interfaz.
declare global {
  interface Window {
    __eridPost: (...message: string[]) => Promise<null>;
    __eridReceive: (kind: string, a: string, b: string, c?: string) => void;
  }
}

export class EridError extends Error {
  constructor(readonly code: string, message: string) {
    super(message);
  }
}

type Pending = { resolve: (value: any) => void; reject: (error: EridError) => void };

const pending = new Map<string, Pending>();
const listeners = new Map<string, Set<(data: any) => void>>();

window.__eridReceive = (kind, a, b, c) => {
  if (kind === "event") {
    const data = JSON.parse(b);
    // Cada manejador por separado: el fallo de uno no deja sin evento a los siguientes.
    listeners.get(a)?.forEach((handler) => {
      try {
        handler(data);
      } catch (e) {
        console.error(`manejador de "${a}":`, e);
      }
    });
    return;
  }
  const call = pending.get(a);
  pending.delete(a);
  if (kind === "error") {
    call?.reject(new EridError(b, c!));
    return;
  }
  try {
    call?.resolve(JSON.parse(b));
  } catch {
    call?.reject(new EridError("internal", "el resultado no es JSON"));
  }
};

export function invoke<T>(command: string, args?: unknown): Promise<T> {
  // Aleatorio: tras recargar, una respuesta rezagada no puede resolver una llamada nueva.
  const id = crypto.randomUUID();
  return new Promise<T>((resolve, reject) => {
    pending.set(id, { resolve, reject });
    // Si el mensaje no sale, Java nunca responderá: la promesa se rechaza aquí.
    const failed = (e: unknown) => {
      pending.delete(id);
      reject(new EridError("internal", `no se pudo enviar la llamada: ${e}`));
    };
    try {
      window.__eridPost("invoke", id, command, JSON.stringify(args ?? null)).catch(failed);
    } catch (e) {
      failed(e);
    }
  });
}

/**
 * Texto del portapapeles del sistema. Requiere que la aplicación conceda
 * {@code Capability.CLIPBOARD_READ}; sin ella se rechaza con {@code permission_denied}. Otros
 * códigos: {@code clipboard_no_text}, {@code clipboard_too_large}, {@code clipboard_invalid_text},
 * {@code clipboard_unavailable} y {@code clipboard_busy}.
 */
export function readClipboardText(): Promise<string> {
  return invoke<string>("erid:clipboard.readText");
}

/** Devuelve la función que da de baja el manejador. */
export function on<T>(event: string, handler: (data: T) => void): () => void {
  const set = listeners.get(event) ?? new Set();
  listeners.set(event, set.add(handler));
  return () => void set.delete(handler);
}

/** Llamar después de registrar los on(...): entrega los eventos en cola. */
export function ready(): void {
  window.__eridPost("ready");
}

window.__eridPost("hello");
