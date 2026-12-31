import { EridError, invoke, on, ready } from "../../../js/erid";
import { frames, originAccepted, permissions, webkitPermissions } from "./permissions";

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

const SENTINEL = "erid-centinela-portapapeles";

export async function selfTest(foreignUrl: string, allowedUrl: string) {
  // La página se recarga a mitad de la prueba; los resultados anteriores viajan en sessionStorage.
  const saved = sessionStorage.getItem("results");
  const results: string[] = saved ? JSON.parse(saved) : [];
  const check = (name: string, ok: boolean, seen: unknown) =>
    results.push(`${ok ? "OK    " : "FALLO "}${name} -> ${seen}`);
  const failure = (command: string) =>
    invoke(command).then(
      () => new EridError("ninguno", "resuelta"),
      (e: EridError) => e,
    );

  try {
    if (saved) {
      await afterReload(check);
    } else {
      await firstLoad(foreignUrl, check, failure);
      await contentPolicy(foreignUrl, allowedUrl, check);
      await robustness(check, failure);
      await sdk(check, failure);
      await permissions(check, failure);
      await frames(check);
      await webkitPermissions(check);
      await slowAssets(check);
      await contentTypes(check);
      await clipboard(check);
      // Un comando que responde cuando la página que lo pidió ya no existe.
      void invoke("slow");
      // Y un asset que WebKit cancela al recargar, antes de que Java termine de cargarlo.
      void fetch("slow.bin?recarga");
      await wait(100);
      sessionStorage.setItem("results", JSON.stringify(results));
      location.reload();
      return;
    }
  } catch (e) {
    results.push(`FALLO excepción -> ${e}`);
  }
  await originAccepted(check);
  sessionStorage.removeItem("results");
  // Assets que seguirán cargándose al cerrar: uno termina durante el cierre y otro no llega a hacerlo.
  void fetch("slow.bin?cierre");
  void fetch("stuck.bin");
  await wait(100);
  void invoke("watch"); // en bucle hasta que isClosed()
  void invoke("linger"); // sigue en curso al cerrar: Java comprueba que se le espera
  await invoke("report", results.join("\n").replace(/["\\]/g, "'"));
  ready(); // en los modos "user" y "error", onReady pide aquí el cierre
}

type Check = (name: string, ok: boolean, seen: unknown) => void;

async function afterReload(check: Check) {
  // Tras recargar vuelve a haber cola: se emite antes de que exista el manejador.
  await invoke("emitBeforeReady");
  await invoke("flood");
  const early: string[] = [];
  const flood: number[] = [];
  let welcome = "";
  on<string>("early", (data) => early.push(data));
  on<number>("flood", (n) => flood.push(n));
  on<{ desde: string }>("welcome", (data) => (welcome = data.desde));
  await wait(200);
  check("recarga: nada se entrega antes de ready()", flood.length === 0, flood.length);
  ready();
  await wait(500);
  check("recarga: onReady vuelve a invocarse", welcome === "onReady", welcome);
  // La cola admite 1000: con 1 + 1500 eventos caen los 501 más antiguos, incluido el primero.
  check("cola limitada a los 1000 más recientes",
    flood.length === 1000 && flood[0] === 501 && flood[999] === 1500 && early.length === 0,
    `${flood.length} eventos, ${flood[0]}..${flood[flood.length - 1]}`);

  // setTitle desde un hilo virtual; el siguiente ready() lee el título de la ventana GTK.
  await invoke("setTitle");
  await wait(200);
  ready();
  await wait(200);
  const titled = await invoke<{ title: string; closeChecks: number }>("windowState");
  check("setTitle", titled.title === "Erid · título cambiado", titled.title);

  await invoke("requestUserClose");
  ready();
  await wait(500);
  const vetoed = await invoke<{ closeChecks: number }>("windowState");
  check("onCloseRequested veta el cierre", vetoed.closeChecks === 1, `${vetoed.closeChecks} consulta`);
  const stillOpen = await invoke<boolean>("isClosed");
  check("isClosed() sigue en false tras un veto", stillOpen === false, stillOpen);
}

async function firstLoad(
  foreignUrl: string,
  check: Check,
  failure: (command: string) => Promise<EridError>,
) {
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
  check("isClosed() es false con la ventana abierta", (await invoke("isClosed")) === false, "false");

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
}

/**
 * Cada bloqueo exige dos cosas: que no llegue ninguna petición y que WebKit anuncie la violación
 * de la directiva esperada, para no confundir la política con un error de red.
 */
async function contentPolicy(foreign: string, allowed: string, check: Check) {
  const violations: string[] = [];
  document.addEventListener("securitypolicyviolation", (e) => violations.push(e.effectiveDirective));
  const added: Element[] = [];
  const add = (tag: string, props: object) => {
    const element = document.body.appendChild(Object.assign(document.createElement(tag), props));
    added.push(element);
    return element;
  };
  const attempt = async (hitsCommand: string, action: () => unknown) => {
    const before = await invoke<number>(hitsCommand);
    violations.length = 0;
    try {
      // Muchos intentos fallan con una excepción o no terminan nunca: lo que importa es el efecto.
      await Promise.race([action(), wait(300)]);
    } catch {}
    await wait(300);
    // Lo insertado no debe afectar al intento siguiente (un <base> ajeno, por ejemplo).
    added.splice(0).forEach((element) => element.remove());
    return (await invoke<number>(hitsCommand)) - before;
  };
  const blocked = async (name: string, directive: string, action: () => unknown, server = "foreignHits") => {
    const hits = await attempt(server, action);
    check(`política bloquea ${name}`, hits === 0 && violations.includes(directive),
      `${hits} peticiones, ${violations.join() || "sin violación"}`);
  };

  await blocked("fetch", "connect-src", () => fetch(foreign));
  await blocked("imagen", "img-src", () => add("img", { src: foreign + "a.png" }));
  await blocked("script", "script-src-elem", () => add("script", { src: foreign + "a.js" }));
  await blocked("hoja de estilos", "style-src-elem",
    () => add("link", { rel: "stylesheet", href: foreign + "a.css" }));
  await blocked("fuente", "font-src", () => new FontFace("x", `url(${foreign}a.woff2)`).load());
  await blocked("vídeo", "media-src", () => add("video", { src: foreign + "a.mp4" }));
  await blocked("WebSocket", "connect-src", () => new WebSocket(foreign.replace("http", "ws")));
  await blocked("EventSource", "connect-src", () => new EventSource(foreign));
  await blocked("sendBeacon", "connect-src", () => navigator.sendBeacon(foreign, "x"));
  await blocked("marco", "frame-src", () => add("iframe", { src: foreign }));
  await blocked("objeto", "object-src", () => add("object", { data: foreign + "a.bin" }));
  await blocked("formulario", "form-action",
    () => (add("form", { action: foreign, method: "post" }) as HTMLFormElement).submit());
  await blocked("base ajena", "base-uri", () => add("base", { href: foreign }));
  await blocked("script en línea", "script-src-elem",
    () => add("script", { textContent: "window.inlineRan = true" }));
  await blocked("eval", "script-src", () => (0, eval)("window.inlineRan = true"));
  await blocked("estilo en línea", "style-src-elem",
    () => add("style", { textContent: "body { color: red }" }));
  check("nada en línea llegó a ejecutarse", !(window as any).inlineRan, String((window as any).inlineRan));

  // La relajación abre exactamente lo pedido (CONNECT e IMAGE) y nada más.
  let read = "";
  const fetched = await attempt("allowedHits", async () => (read = await (await fetch(allowed)).text()));
  check("permitido: fetch al origen añadido", fetched === 1 && read.includes("ajena"), `${fetched} peticiones`);
  const image = await attempt("allowedHits", () => add("img", { src: allowed + "a.png" }));
  check("permitido: imagen del origen añadido", image === 1, `${image} peticiones`);
  await blocked("script del origen permitido", "script-src-elem",
    () => add("script", { src: allowed + "a.js" }), "allowedHits");
  await blocked("estilos del origen permitido", "style-src-elem",
    () => add("link", { rel: "stylesheet", href: allowed + "a.css" }), "allowedHits");
  await blocked("marco del origen permitido", "frame-src",
    () => add("iframe", { src: allowed }), "allowedHits");

  const pixel = "data:image/gif;base64,R0lGODlhAQABAIAAAP///wAAACH5BAEAAAAALAAAAAABAAEAAAICRAEAOw==";
  const loaded = await new Promise<boolean>((resolve) => {
    add("img", { src: pixel, onload: () => resolve(true), onerror: () => resolve(false) });
  });
  check("permitido: imagen data:", loaded, loaded);
  const response = await fetch("index.html");
  check("cabeceras en los assets",
    response.headers.get("x-content-type-options") === "nosniff" &&
      !!response.headers.get("content-security-policy")?.startsWith("default-src 'none'"),
    response.headers.get("x-content-type-options"));
}

/** Entradas raras: nada debe quedarse sin respuesta ni llevar detalles de Java a la página. */
async function robustness(check: Check, failure: (command: string) => Promise<EridError>) {
  const status = (path: string) =>
    Promise.race([
      fetch(path).then((r) => r.status, (e) => e.message),
      wait(2000).then(() => "sin respuesta"),
    ]);
  const expect = async (name: string, path: string, wanted: number) => {
    const seen = await status(path);
    check(name, seen === wanted, seen);
  };
  await expect("AssetLoader que lanza un Error responde 500", "boom.js", 500);
  await expect("asset sin contentType se sirve", "sin-tipo.bin", 200);
  await expect("consulta con | y % se sirve", "index.html?a=|&b=%zz#|", 200);
  await expect("ruta con | es 404", "a|b.js", 404);
  await expect("ruta con % es 404", "a%zz.js", 404);
  await expect("ruta con 20000 segmentos es 404", "a/".repeat(20000) + "a.js", 404);

  check("setTitle(null) lanza en quien llama", await invoke<boolean>("nullTitle"), "NullPointerException");
  const nullCode = await failure("nullCode");
  check("CommandException sin código llega como internal",
    nullCode.code === "internal" && !nullCode.message.includes("secreto"), `${nullCode.code}: ${nullCode.message}`);

  // El binding no puede rechazar: Avaje mandaría la traza de Java con el rechazo.
  const post = (name: string, ...message: string[]) =>
    Promise.race([
      window.__eridPost(...message).then(() => "aceptado", (e) => `rechazado: ${String(e).slice(0, 80)}`),
      wait(2000).then(() => "sin respuesta"),
    ]).then((seen) => check(name, seen === "aceptado", seen));
  await post("mensaje vacío sin traza", ...[]);
  await post("llamada incompleta sin traza", "invoke", "x");
  await invoke("failNextOnReady");
  await post("onReady que lanza sin traza", "ready");
  const nameless = await Promise.race([
    failure(undefined as unknown as string),
    wait(2000).then(() => new EridError("sin respuesta", "")),
  ]);
  check("llamada sin nombre se rechaza como internal", nameless.code === "internal", nameless.code);
}

/** El SDK: un fallo al enviar o en un manejador no puede dejar nada colgado ni sin entregar. */
async function sdk(check: Check, failure: (command: string) => Promise<EridError>) {
  const received: number[] = [];
  const offFirst = on<number>("progress", () => {
    throw new Error("fallo provocado en un manejador");
  });
  const offSecond = on<number>("progress", (n) => received.push(n));
  await invoke("progress");
  await wait(200);
  check("un manejador que lanza no bloquea a los demás", received.length === 50, received.length);
  offFirst();
  offSecond();

  const post = window.__eridPost;
  const broken = async (name: string, replacement: typeof post) => {
    window.__eridPost = replacement;
    const seen = Promise.race([failure("echo"), wait(2000).then(() => new EridError("sin respuesta", ""))]);
    window.__eridPost = post;
    const error = await seen;
    check(name, error.code === "internal" && error.message.includes("no se pudo enviar"),
      `${error.code}: ${error.message}`);
  };
  await broken("invoke se rechaza si el envío es rechazado", () => Promise.reject("sin puente"));
  await broken("invoke se rechaza si el envío lanza", () => {
    throw new Error("sin puente");
  });
}

/** Cada respuesta lleva su Content-Type con nosniff, y un script clásico se ejecuta. */
async function contentTypes(check: Check) {
  const expected = {
    html: "text/html", css: "text/css", js: "text/javascript", mjs: "text/javascript",
    json: "application/json", wasm: "application/wasm", svg: "image/svg+xml", png: "image/png",
    jpg: "image/jpeg", jpeg: "image/jpeg", gif: "image/gif", webp: "image/webp",
    ico: "image/x-icon", woff: "font/woff", woff2: "font/woff2", ttf: "font/ttf", otf: "font/otf",
    desconocida: "application/octet-stream",
  };
  const wrong: string[] = [];
  for (const [extension, type] of Object.entries(expected)) {
    const { headers } = await fetch(`types/x.${extension}`);
    const seen = headers.get("content-type");
    if (seen !== type || headers.get("x-content-type-options") !== "nosniff") {
      wrong.push(`${extension}: ${seen}`);
    }
  }
  check("Content-Type de cada extensión, con nosniff", wrong.length === 0,
    wrong.join() || `${Object.keys(expected).length} extensiones`);

  // Sin type="module": WebKit decide por la cabecera si lo ejecuta.
  const run = (extension: string) =>
    new Promise<string>((resolve) => {
      const element = document.createElement("script");
      const done = () => {
        element.remove();
        resolve((window as any)[`ran_${extension}`] ? "ejecutado" : "no ejecutado");
      };
      element.onload = element.onerror = done;
      element.src = `types/x.${extension}`;
      document.body.append(element);
    });
  const classic = await run("js");
  check("un <script> clásico se ejecuta", classic === "ejecutado", classic);
  const unknown = await run("desconocida");
  check("nosniff: no se ejecuta un script de tipo desconocido", unknown === "no ejecutado", unknown);
}

/** Lo que el script consigue leer con cada vía: el texto obtenido o por qué no. */
export async function readClipboard(): Promise<Record<string, string>> {
  const attempt = (action: () => Promise<string>) =>
    Promise.race([
      action().then((text) => text, (e) => `rechazado (${e.name})`),
      wait(1000).then(() => "sin respuesta"),
    ]);
  // execCommand va primero y sin esperas: así conserva el gesto del usuario si lo hay.
  let pasted = "";
  const area = document.body.appendChild(document.createElement("textarea"));
  area.onpaste = (e) => (pasted = e.clipboardData?.getData("text/plain") ?? "");
  area.focus();
  const accepted = document.execCommand("paste");
  const exec = pasted || area.value || `sin texto (execCommand: ${accepted})`;
  area.remove();
  const readText = attempt(() => navigator.clipboard.readText());
  const read = attempt(async () => {
    const items = await navigator.clipboard.read();
    const texts = items
      .filter((item) => item.types.includes("text/plain"))
      .map((item) => item.getType("text/plain").then((blob) => blob.text()));
    return (await Promise.all(texts)).join() || "sin texto";
  });
  return { execCommand: exec, readText: await readText, read: await read };
}

/** La página no puede leer el portapapeles, pero el usuario sigue pudiendo copiar y pegar. */
async function clipboard(check: Check) {
  /** Ejecuta en el hilo de la ventana lo que se haya pedido. */
  const perform = async (command: string, args?: unknown) => {
    await invoke(command, args);
    ready();
    await wait(200);
  };
  const withGesture = async () => {
    let off = () => {};
    const result = new Promise<Record<string, string>>((resolve) => {
      off = on("gesture", () => resolve(readClipboard()));
    });
    await invoke("gesture");
    const seen = await result;
    off();
    return seen;
  };
  const blocked = (name: string, seen: Record<string, string>) => {
    for (const [way, text] of Object.entries(seen)) {
      check(`portapapeles: ${way} no lee (${name})`, !text.includes(SENTINEL), text);
    }
  };

  // Lo anota un script que Java inserta delante de la interfaz.
  const { pasteAtLoad, copyAtLoad } = window as any;
  check("portapapeles: sin acceso desde el primer script",
    pasteAtLoad === false && copyAtLoad === false, `paste: ${pasteAtLoad}, copy sin gesto: ${copyAtLoad}`);
  await perform("seedClipboard");
  blocked("sin gesto", await readClipboard());
  blocked("con gesto", await withGesture());

  // Control positivo: si con el acceso devuelto no se lee el centinela, lo anterior no prueba nada.
  await perform("scriptClipboard", true);
  const open = await withGesture();
  for (const [way, text] of Object.entries(open)) {
    check(`portapapeles: control, ${way} lee con el acceso devuelto`, text === SENTINEL, text);
  }
  await perform("scriptClipboard", false);
  blocked("con el acceso retirado", await withGesture());

  // Las órdenes de Ctrl+V y Ctrl+C.
  const field = () => document.body.appendChild(document.createElement("input"));
  const from = field();
  from.focus();
  await perform("editing", "Paste");
  check("portapapeles: pegar en un input sigue funcionando", from.value === SENTINEL, from.value);
  from.value = "copiado-en-un-input";
  from.select();
  await perform("editing", "Copy");
  const to = field();
  to.focus();
  await perform("editing", "Paste");
  check("portapapeles: copiar y pegar entre inputs", to.value === "copiado-en-un-input", to.value);
  from.remove();
  to.remove();
}

/** Un AssetLoader lento no puede detener la ventana ni a los demás assets. */
async function slowAssets(check: Check) {
  let pending = true;
  const single = fetch("slow.bin?eco").then((r) => ((pending = false), r.status));
  await wait(100); // Java ya está dentro del AssetLoader
  const before = performance.now();
  await invoke("echo", "x");
  const echo = Math.round(performance.now() - before);
  check("echo no espera a un asset lento", echo < 200 && pending, `${echo} ms, pendiente: ${pending}`);
  await single;

  const start = performance.now();
  const statuses = await Promise.all([1, 2].map((n) => fetch(`slow.bin?${n}`).then((r) => r.status)));
  const total = Math.round(performance.now() - start);
  check("dos assets lentos se cargan en paralelo",
    statuses.join() === "200,200" && total >= 1000 && total < 1800, `${statuses.join()} en ${total} ms`);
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
