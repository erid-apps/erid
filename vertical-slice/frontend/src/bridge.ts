type Pending = { resolve: (value: string) => void; reject: (error: Error) => void };

declare global {
  interface Window {
    eridInvoke: (id: string, command: string, ...args: string[]) => Promise<null>;
    __eridSettle: (id: string, ok: boolean, value: string) => void;
    erid: { invoke: typeof invoke };
    // Solo existe en la referencia Tauri (withGlobalTauri).
    __TAURI__?: { core: { invoke: (command: string, args: object) => Promise<string> } };
  }
}

const pending = new Map<string, Pending>();
let next = 0;

window.__eridSettle = (id, ok, value) => {
  const call = pending.get(id);
  pending.delete(id);
  if (ok) call?.resolve(value);
  else call?.reject(new Error(value));
};

export function invoke(command: string, ...args: string[]): Promise<string> {
  if (window.__TAURI__) {
    return window.__TAURI__.core.invoke("erid", { command, args }).catch((error) => {
      throw new Error(String(error));
    });
  }
  const id = String(++next);
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject });
    window.eridInvoke(id, command, ...args).catch((error) => {
      pending.delete(id);
      reject(new Error(String(error)));
    });
  });
}

window.erid = { invoke };
