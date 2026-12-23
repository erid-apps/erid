import { EridError, invoke, on, ready } from "../../../js/erid";

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

export async function selfTest(foreignUrl: string) {
  const results: string[] = [];
  const check = (name: string, ok: boolean, seen: unknown) =>
    results.push(`${ok ? "OK    " : "FALLO "}${name} -> ${seen}`);
  const failure = (command: string) =>
    invoke(command).then(
      () => new EridError("ninguno", "resuelta"),
      (e: EridError) => e,
    );

  try {
    // Java emite antes de ready() y el manejador se registra después: solo llega si hubo cola.
    await invoke("emitBeforeReady");
    const early: string[] = [];
    let welcome = "";
    on<string>("early", (data) => early.push(data));
    on<{ desde: string }>("welcome", (data) => (welcome = data.desde));
    const progress: number[] = [];
    on<number>("progress", (n) => progress.push(n));
    await wait(200);
    check("nada se entrega antes de ready()", early.length === 0, early.length);
    ready();
    await wait(200);
    check("evento en cola entregado", early.join() === "antes de ready", early.join());
    check("evento emitido en onReady", welcome === "onReady", welcome);

    const end = await invoke<string>("progress");
    await wait(200);
    check("50 eventos en orden antes de la respuesta",
      end === "fin" && progress.length === 50 && progress.every((n, i) => n === i + 1), progress.length);

    const odd = { texto: 'ñandú 世界 🚀 "comillas" \\ </script> \u2028' };
    const echoed = await invoke<typeof odd>("echo", odd);
    check("datos de ida y vuelta", echoed.texto === odd.texto, echoed.texto);
    check("resultado nulo", (await invoke("nothing")) === null, "null");

    const expected = await failure("expected");
    check("CommandException llega con código y mensaje",
      expected.code === "division_by_zero" && expected.message.includes("dividir"),
      `${expected.code}: ${expected.message}`);
    const unexpected = await failure("unexpected");
    check("otra excepción llega como internal, sin detalles",
      unexpected.code === "internal" && !unexpected.message.includes("secreto"),
      `${unexpected.code}: ${unexpected.message}`);
    const unknown = await failure("noExiste");
    check("comando no registrado", unknown.code === "unknown_command", unknown.code);
    const notJson = await failure("notJson");
    check("resultado que no es JSON", notJson.code === "internal", notJson.message);

    check("origen propio", location.origin === "erid://localhost", location.href);
    const missing = await fetch("nope.js").then((r) => r.status);
    check("asset inexistente", missing === 404, missing);

    await navigationIsBlocked(foreignUrl, check);
  } catch (e) {
    results.push(`FALLO excepción -> ${e}`);
  }
  await invoke("report", results.join("\n").replace(/["\\]/g, "'"));
}

/** Cada intento apunta a un servidor local real, que cuenta las peticiones que recibe. */
async function navigationIsBlocked(
  url: string,
  check: (name: string, ok: boolean, seen: unknown) => void,
) {
  const marker = Math.random();
  (window as any).marker = marker;
  const attempt = async (name: string, action: () => void) => {
    const before = await invoke<number>("foreignHits");
    action();
    await wait(700);
    const hits = (await invoke<number>("foreignHits")) - before;
    check(`bloqueado: ${name}`,
      hits === 0 && (window as any).marker === marker && location.origin === "erid://localhost",
      `${hits} peticiones`);
  };
  const add = <K extends keyof HTMLElementTagNameMap>(tag: K, props: object) => {
    const element = Object.assign(document.createElement(tag), props);
    document.body.append(element);
    return element;
  };

  await attempt("iframe", () => add("iframe", { src: url }));
  await attempt("window.open", () => window.open(url));
  await attempt("enlace _blank", () => add("a", { href: url, target: "_blank" }).click());
  await attempt("formulario", () => add("form", { action: url, method: "post" }).submit());
  await attempt("enlace", () => add("a", { href: url }).click());
  await attempt("location.href", () => (location.href = url));
  await attempt("meta refresh", () => add("meta", { httpEquiv: "refresh", content: `0;url=${url}` }));
}
