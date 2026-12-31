// Escenarios que run-tests.sh observa desde fuera (ERID_SCENARIO); no son la autoprueba.
import { invoke, ready } from "../../../js/erid";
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
}
