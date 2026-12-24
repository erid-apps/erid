/// <reference types="vite/client" />
import { createElement, type ComponentType } from "react";
import { createRoot } from "react-dom/client";
import { invoke, on, ready } from "../../../js/erid";

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

// El componente lo genera run-tests.sh; en la compilación de producción no existe.
const probes = import.meta.glob<{ default: ComponentType }>("../dev-test/Probe.tsx");

/** Autoprueba del modo desarrollo: la página viene de Vite. */
export async function devTest(foreign: string, devServer: string) {
  const results: string[] = [];
  const check = (name: string, ok: boolean, seen: unknown) => {
    results.push(`${ok ? "OK    " : "FALLO "}${name} -> ${seen}`);
    console.log(results.at(-1)); // si algo cuelga o recarga, el registro dice hasta dónde llegó
  };
  const report = async () => {
    await invoke("report", results.join("\n").replace(/["\\]/g, "'"));
    ready();
  };

  if (sessionStorage.getItem("devTest")) {
    check("la página no se recargó", false, "se recargó");
    return report();
  }
  sessionStorage.setItem("devTest", "1");
  try {
    check("la interfaz viene de Vite", location.origin === devServer, location.origin);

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
    host.querySelector("button")!.click();
    await wait(200);
    const before = host.textContent;
    await invoke("editProbe");
    for (let i = 0; i < 50 && !host.textContent?.includes("versión 2"); i++) await wait(100);
    check("HMR con React conserva el estado",
      before === "versión 1: 1" && host.textContent === "versión 2: 1", `${before} → ${host.textContent}`);

    const violations: string[] = [];
    document.addEventListener("securitypolicyviolation", (e) => violations.push(e.effectiveDirective));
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
  } catch (e) {
    results.push(`FALLO excepción -> ${e}`);
  }
  sessionStorage.removeItem("devTest");
  await report();
}
