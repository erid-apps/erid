// erid:clipboard.readText con la capacidad concedida (ADR 0003). Escenario "clipboard-read".
import { EridError, invoke, readClipboardText, ready } from "../../../js/erid";
import { readClipboard } from "./selftest";

const SENTINEL = "erid-centinela-ñ-🚀";
const MAX = 1 << 20;

/** El texto leído, o el código de error. */
const attempt = () =>
  readClipboardText().then(
    (text) => ({ text, code: "" }),
    (e: EridError) => ({ text: "", code: e.code }),
  );

export async function clipboardRead() {
  let passed = true;
  const check = async (name: string, ok: boolean, seen: unknown) => {
    passed &&= ok;
    await invoke("result", `${ok ? "OK    " : "FALLO "}portapapeles: ${name} -> ${seen}`);
  };
  /** Una lectura que se quedará esperando: el dueño ya entregó antes y ahora no responde. */
  const freeze = async () => {
    await invoke("owner", "text");
    await attempt();
    await invoke("signal", "STOP");
  };
  /** Con el dueño aún congelado el turno tiene que estar libre; al volver, se lee. */
  const released = async (after: string) => {
    const frozen = await attempt();
    await check(`${after}, el turno queda libre`, frozen.code === "clipboard_unavailable", frozen.code);
    await invoke("signal", "CONT");
    const again = await attempt();
    await check(`${after}, se vuelve a leer`, again.text === SENTINEL, again.code || again.text);
  };

  const phase = await invoke<number>("phase");
  if (phase === 1) {
    await invoke("owner", "none");
    const none = await attempt();
    await check("sin dueño", none.code === "clipboard_no_text", none.code || `"${none.text}"`);

    await invoke("owner", "text");
    const text = await attempt();
    await check("texto de otra aplicación", text.text === SENTINEL, text.code || text.text);
    const browser = await readClipboard();
    await check("la API del navegador sigue sin leer", !JSON.stringify(browser).includes("centinela"),
      JSON.stringify(browser));

    await invoke("owner", "empty");
    const empty = await attempt();
    await check("texto vacío", empty.code === "" && empty.text === "", empty.code || `"${empty.text}"`);

    for (const [kind, expected] of [["image", "clipboard_no_text"], ["invalid", "clipboard_invalid_text"]]) {
      await invoke("owner", kind);
      const seen = await attempt();
      await check(`${kind}`, seen.code === expected, seen.code || `"${seen.text}"`);
    }

    // Más de 256 KiB de otra aplicación GTK4 en X11 no llegan (GDK usa INCR): no se prueba aquí.
    await invoke("owner", "large");
    const large = await attempt();
    await check("200 000 bytes de otra aplicación", large.text.length === 200_000,
      large.code || large.text.length);

    await invoke("owner", "none");
    const local = async (kind: string) => {
      await invoke("local", kind);
      ready(); // onReady lo pone en el portapapeles
      await new Promise((resolve) => setTimeout(resolve, 300));
      return attempt();
    };
    const own = await local("text");
    await check("texto puesto por la propia aplicación", own.text === SENTINEL, own.code || own.text);
    const bytes = await local("bytes");
    await check("texto propio solo con tipo MIME", bytes.text === SENTINEL, bytes.code || bytes.text);
    const max = await local("max");
    await check("justo 1 MiB", max.text.length === MAX, max.code || max.text.length);
    const over = await local("over");
    await check("1 MiB y un byte", over.code === "clipboard_too_large", over.code || over.text.length);

    await freeze();
    const start = performance.now();
    const first = attempt();
    const second = await attempt();
    await check("una lectura a la vez", second.code === "clipboard_busy", second.code);
    const late = await first;
    const waited = Math.round(performance.now() - start);
    await check("un dueño congelado agota el plazo", late.code === "clipboard_unavailable" &&
      waited >= 4500 && waited < 8000, `${late.code} en ${waited} ms`);
    await released("tras el plazo");

    await freeze();
    void attempt();
    location.reload();
  } else if (phase === 2) {
    // El resultado de las comprobaciones anteriores ya lo imprimió Java.
    await released("tras recargar a media lectura");
    await freeze();
    void attempt();
    await invoke("killWeb");
  } else {
    await released("tras caer el proceso web a media lectura");
    await freeze();
    void attempt();
    await invoke("passed", passed);
    await invoke("closeSoon");
  }
}
