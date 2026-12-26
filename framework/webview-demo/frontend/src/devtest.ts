/// <reference types="vite/client" />
import { createElement, type ComponentType } from "react";
import { createRoot } from "react-dom/client";
import { invoke, on, ready } from "../../../js/erid";

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

// El componente lo genera run-tests.sh; en la compilación de producción no existe.
const probes = import.meta.glob<{ default: ComponentType }>("../dev-test/Probe.tsx");

type Check = (name: string, ok: boolean, seen: unknown) => void;

/** Autoprueba del modo desarrollo: la página viene de Vite. Se recarga una vez, a propósito. */
export async function devTest(foreign: string, devServer: string) {
  // "running" significa que la página se recargó sin que la prueba lo pidiera.
  const phase = sessionStorage.getItem("devTest");
  const results: string[] = JSON.parse(sessionStorage.getItem("devResults") ?? "[]");
  const check: Check = (name, ok, seen) => {
    results.push(`${ok ? "OK    " : "FALLO "}${name} -> ${seen}`);
    console.log(results.at(-1)); // si algo cuelga o recarga, el registro dice hasta dónde llegó
  };
  try {
    if (phase === "running") {
      check("la página no se recargó sola", false, "se recargó");
    } else if (phase === "reloading") {
      await afterReload(check, devServer);
    } else {
      sessionStorage.setItem("devTest", "running");
      await firstLoad(check, foreign, devServer);
      sessionStorage.setItem("devTest", "reloading");
      sessionStorage.setItem("devResults", JSON.stringify(results));
      location.reload();
      return;
    }
  } catch (e) {
    results.push(`FALLO excepción -> ${e}`);
  }
  sessionStorage.removeItem("devTest");
  sessionStorage.removeItem("devResults");
  await invoke("report", results.join("\n").replace(/["\\]/g, "'"));
  ready();
}

async function until(condition: () => unknown) {
  for (let i = 0; i < 50 && !condition(); i++) await wait(100);
}

async function firstLoad(check: Check, foreign: string, devServer: string) {
  check("la interfaz viene de Vite", location.origin === devServer, location.origin);
  const read = await navigator.clipboard.readText().then(() => "leído", (e) => e.name);
  check("el script no puede leer el portapapeles", read === "NotAllowedError", read);
  const violations: string[] = [];
  document.addEventListener("securitypolicyviolation", (e) => violations.push(e.effectiveDirective));

  let welcome = "";
  on<{ desde: string }>("welcome", (data) => (welcome = data.desde));
  ready();
  const echo = await invoke<string>("echo", "ñ");
  await wait(300);
  check("comandos y eventos funcionan", echo === "ñ" && welcome === "onReady", `${echo}, ${welcome}`);

  // Fast Refresh: el componente cambia y conserva su estado, sin recargar la página.
  const host = document.body.appendChild(document.createElement("div"));
  const { default: Probe } = await probes["../dev-test/Probe.tsx"]();
  createRoot(host).render(createElement(Probe));
  await wait(300);
  const button = () => host.querySelector("button")!;
  button().click();
  await wait(200);
  const before = host.textContent;
  await invoke("editProbe", "label");
  await until(() => host.textContent?.includes("rev 2"));
  check("HMR con React conserva el estado",
    before === "rev 1: 1" && host.textContent === "rev 2: 1", `${before} → ${host.textContent}`);

  const color = () => getComputedStyle(button()).color;
  const oldColor = color();
  await invoke("editProbe", "style");
  await until(() => color() === "rgb(4, 5, 6)");
  check("HMR de CSS aplica el estilo nuevo",
    oldColor === "rgb(1, 2, 3)" && color() === "rgb(4, 5, 6)" && host.textContent === "rev 2: 1",
    `${oldColor} → ${color()}`);

  // El aviso de errores de Vite usa sus propios estilos: sin el nonce saldría sin formato.
  const overlay = () => document.querySelector("vite-error-overlay");
  await invoke("editProbe", "break");
  await until(overlay);
  const backdrop = overlay()?.shadowRoot?.querySelector(".backdrop");
  const position = backdrop ? getComputedStyle(backdrop).position : "sin aviso";
  check("el aviso de errores de Vite se muestra con sus estilos", position === "fixed", position);
  await invoke("editProbe", "repair");
  await until(() => !overlay());
  check("al corregir desaparece el aviso y se conserva el estado",
    !overlay() && host.textContent === "rev 2: 1", host.textContent);
  check("nada de lo anterior violó la política", violations.length === 0, violations.join() || "ninguna");

  const blocked = async (name: string, directive: string, action: () => unknown) => {
    const hits = await invoke<number>("foreignHits");
    violations.length = 0;
    try {
      await Promise.race([action(), wait(300)]);
    } catch {}
    await wait(300);
    const more = (await invoke<number>("foreignHits")) - hits;
    check(`política de desarrollo bloquea ${name}`, more === 0 && violations.includes(directive),
      `${more} peticiones, ${violations.join() || "sin violación"}`);
  };
  const add = (tag: string, props: object) =>
    document.body.appendChild(Object.assign(document.createElement(tag), props));
  await blocked("fetch", "connect-src", () => fetch(foreign));
  await blocked("imagen", "img-src", () => add("img", { src: foreign + "a.png" }));
  await blocked("script sin nonce", "script-src-elem",
    () => add("script", { textContent: "window.inlineRan = true" }));
  await blocked("estilo sin nonce", "style-src-elem",
    () => add("style", { textContent: "body { color: red }" }));
  await blocked("eval", "script-src", () => (0, eval)("window.inlineRan = true"));

  const previous = await invoke<number>("foreignHits");
  location.href = foreign;
  await wait(600);
  const hits = (await invoke<number>("foreignHits")) - previous;
  check("navegación externa bloqueada", hits === 0 && location.origin === devServer, `${hits} peticiones`);
}

async function afterReload(check: Check, devServer: string) {
  check("recarga: la página vuelve a cargar desde Vite", location.origin === devServer, location.origin);
  const early: string[] = [];
  let welcome = "";
  await invoke("emitBeforeReady");
  on<string>("early", (data) => early.push(data));
  on<{ desde: string }>("welcome", (data) => (welcome = data.desde));
  await wait(200);
  const premature = early.length;
  ready();
  await wait(300);
  check("recarga: hay cola hasta ready() y onReady se repite",
    premature === 0 && early.length === 1 && welcome === "onReady", `${premature}, ${early.length}, ${welcome}`);
  let directive = "";
  document.addEventListener("securitypolicyviolation", (e) => (directive = e.effectiveDirective));
  try {
    (0, eval)("1");
  } catch {}
  await wait(200);
  check("recarga: la política sigue activa", directive === "script-src", directive || "sin violación");
}
