// Escenarios que run-tests.sh observa desde fuera (ERID_SCENARIO); no son la autoprueba.
import { invoke, readClipboardText, ready } from "../../../js/erid";
import { clipboardRead } from "./clipboard";
import { readClipboard } from "./selftest";

export async function scenario(name: string) {
  if (name === "sigterm") void invoke("longTask");
  if (name === "crash") {
    // Cargas en vuelo cuando Java mate el proceso web: una termina después y la otra no.
    void fetch("slow.bin");
    void fetch("stuck.bin");
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  if (name === "foreign-origin") {
    void invoke("slowForeign"); // responde cuando ya está cargada la otra página
    await invoke("leaveOrigin"); // lo hace onReady, con ready() de abajo
  }
  ready();
  if (name === "clipboard") manualClipboard();
  if (name === "clipboard-read") await clipboardRead();
  if (name.startsWith("reload-") || name === "crash-stuck") {
    if ((await invoke<number>("page")) === 1) {
      const file = name === "reload-slow" ? "ten.bin" : "hang.bin";
      for (let n = 0; n < 8; n++) void fetch(`${file}?${n}`).catch(() => {});
      await invoke("replacePage");
      if (name !== "crash-stuck") location.reload();
    }
  }
  if (name === "big") {
    const load = async (n: number) => {
      const response = await fetch(`big.bin?${n}`);
      return response.status === 200 && (await response.arrayBuffer()).byteLength === 8 << 20;
    };
    const loads = Array.from({ length: 60 }, (_, n) => load(n).catch(() => false));
    await invoke("bigDone", (await Promise.all(loads)).filter(Boolean).length);
  }
  if (name === "exit-user") {
    await new Promise((resolve) => setTimeout(resolve, 1000));
    ready();
  }
}

/** Prueba a mano: copiar y pegar en el campo, y que el script no lea lo copiado fuera. */
function manualClipboard() {
  const panel = document.body.appendChild(document.createElement("section"));
  panel.innerHTML = `
    <p>1. Copia un texto secreto en otra aplicación y pulsa el botón. Debe salir todo rechazado.</p>
    <button>Intentar leer desde el script</button>
    <pre></pre>
    <p>2. Pega aquí con Ctrl+V, selecciónalo, cópialo con Ctrl+C y pégalo en otra aplicación.</p>
    <textarea rows="4" cols="60"></textarea>`;
  const output = panel.querySelector("pre")!;
  const attempt = async (when: string) => {
    const line = `${when}: ${JSON.stringify(await readClipboard())}`;
    output.textContent += line + "\n";
    void invoke("print", line);
  };
  panel.querySelector("button")!.addEventListener("click", () => void attempt("con un clic"));
  void attempt("al cargar, sin clic");
  manualRead();
  manualPermissions();
}

/** Prueba a mano de erid:clipboard.readText; con ERID_CLIPBOARD_READ=1 la capacidad está concedida. */
function manualRead() {
  const panel = document.body.appendChild(document.createElement("section"));
  panel.innerHTML = `<p>Lectura de Erid: «permission_denied» sin ERID_CLIPBOARD_READ=1. Con el segundo
    botón, cambia de ventana antes de 5 s.</p>`;
  const output = document.createElement("pre");
  // El texto solo se muestra en la ventana; al terminal va cuántos caracteres o el código.
  const read = async (when: string) => {
    const [shown, logged] = await readClipboardText().then(
      (text) => [JSON.stringify(text.slice(0, 200)), `${text.length} caracteres`],
      (e) => [e.code, e.code]);
    output.textContent += `${when}: ${shown}\n`;
    void invoke("print", `lectura de Erid ${when}: ${logged}`);
  };
  const button = (label: string, action: () => void) => {
    const element = panel.appendChild(document.createElement("button"));
    element.textContent = label;
    element.addEventListener("click", action);
  };
  button("Leer con Erid", () => void read("con un clic"));
  button("Leer con Erid en 5 s", () => setTimeout(() => void read("diferida"), 5000));
  panel.append(output);
}

/** Prueba a mano con un clic real: las tres solicitudes deben acabar denegadas. */
function manualPermissions() {
  const panel = document.body.appendChild(document.createElement("section"));
  panel.innerHTML = `<p>3. Pulsa cada botón. Nada debe concederse y el terminal debe mostrar «permiso denegado».</p>`;
  const output = document.createElement("pre");
  const button = (name: string, request: (done: (result: string) => void) => void) => {
    const element = panel.appendChild(document.createElement("button"));
    element.textContent = name;
    element.addEventListener("click", () => {
      const done = (result: string) => {
        const line = `${name}: ${result}`;
        output.textContent += line + "\n";
        void invoke("print", line);
      };
      try {
        request(done);
      } catch (e) {
        done(String(e));
      }
    });
  };
  button("Bloquear el puntero", (done) => {
    document.addEventListener("pointerlockchange", () => done("cambió (Esc lo suelta)"), { once: true });
    document.addEventListener("pointerlockerror", () => done("pointerlockerror"), { once: true });
    void (document.body.requestPointerLock() as unknown as Promise<void> | undefined)?.catch(
      (e) => done(e.name));
  });
  button("Geolocalización", (done) =>
    navigator.geolocation.getCurrentPosition(
      () => done("CONCEDIDA"), (e) => done(`error ${e.code}: ${e.message}`)));
  button("Notificaciones", (done) =>
    void Notification.requestPermission().then(done, (e) => done(String(e))));
  panel.append(output);
}
