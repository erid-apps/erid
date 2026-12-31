// Contrato del puente (ADR 0003), visto desde la página.
import { EridError, invoke, on, readClipboardText } from "../../../js/erid";

type Check = (name: string, ok: boolean, seen: unknown) => void;

export async function permissions(check: Check, failure: (command: string) => Promise<EridError>) {
  const internal = await failure("erid:inventado");
  check("un erid:* que no existe es unknown_command", internal.code === "unknown_command", internal.code);
  const denied = await readClipboardText().then(
    () => new EridError("ninguno", "resuelta"), (e: EridError) => e);
  check("sin la capacidad, leer el portapapeles es permission_denied",
    denied.code === "permission_denied" && denied.message === "permiso no concedido",
    `${denied.code}: ${denied.message}`);
  const logged = await invoke<number>("eridLog", "permiso no concedido: erid:clipboard.readText");
  check("y queda en el log de Java", logged === 1, `${logged} líneas`);
  const hostile = await failure(`a\nFALSO\u0007\u202e${"x".repeat(500)}`);
  check("el nombre devuelto va saneado y recortado",
    hostile.code === "unknown_command" && hostile.message.length < 100 &&
      !/[\u0000-\u001f\u202e]/.test(hostile.message),
    `${hostile.code}: ${hostile.message.length} caracteres`);

  // Las respuestas a mensajes crudos: el SDK ignora los identificadores que no son suyos.
  const replies = new Map<string, string>();
  const receive = window.__eridReceive;
  window.__eridReceive = (kind, a, b, c) => {
    if (a.startsWith("raw-")) replies.set(a, `${kind} ${b}`);
    else receive(kind, a, b, c);
  };
  const long = `raw-${"i".repeat(200)}`;
  await window.__eridPost("invoke", "raw-short", "echo");
  await window.__eridPost("invoke", "raw-extra", "echo", "1", "2");
  await window.__eridPost("invoke", "raw-number", 5 as unknown as string, "x");
  await window.__eridPost("invoke", long, "echo");
  await window.__eridPost("hello", "raw-x");
  await window.__eridPost("invoke", "raw-ok\ud800", "echo", "\"bien\"");
  await new Promise((resolve) => setTimeout(resolve, 500));
  window.__eridReceive = receive;

  for (const id of ["raw-short", "raw-extra", "raw-number"]) {
    check(`llamada mal formada (${id}) es internal`, replies.get(id) === "error internal", replies.get(id));
  }
  check("un identificador enorme no se devuelve", !replies.has(long), replies.get(long));
  check("un identificador con un subrogado suelto vuelve intacto",
    replies.get("raw-ok\ud800") === "result \"bien\"", replies.get("raw-ok\ud800"));
  const after = await invoke<string>("echo", "sigue");
  check("el puente sigue funcionando", after === "sigue", after);
}

const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

/** El arranque y las recargas no pueden tropezar con el control de origen (onReady incluido). */
export async function originAccepted(check: Check) {
  const rejected = await invoke<number>("eridLog", "origen no válido");
  check("el origen propio nunca se rechaza", rejected === 0, `${rejected} líneas`);
}

// Dentro del manejador de un evento, que WebKit trata como un gesto del usuario.
const withGesture = (action: () => void) =>
  new Promise<void>((resolve) => {
    const off = on("gesture", () => {
      off();
      action();
      resolve();
    });
    void invoke("gesture");
  });

/** Que la función falle no basta: la línea del log prueba que el manejador de Erid se invocó. */
export async function webkitPermissions(check: Check) {
  const attempt = async (name: string, type: string, start: (done: (seen: string) => void) => void) => {
    const before = await invoke<number>("eridLog", type);
    let seen = "sin respuesta";
    await withGesture(() => {
      try {
        start((result) => (seen = result));
      } catch (e) {
        seen = String(e);
      }
    });
    await wait(1500);
    const invoked = (await invoke<number>("eridLog", type)) - before;
    return { name, invoked, seen };
  };

  const results = [
    await attempt("geolocalización", "WebKitGeolocationPermissionRequest", (done) =>
      navigator.geolocation.getCurrentPosition(() => done("concedida"), (e) => done(`error ${e.code}`))),
    await attempt("notificaciones", "WebKitNotificationPermissionRequest", (done) =>
      void Notification.requestPermission().then(done, (e) => done(String(e)))),
    await attempt("bloqueo del puntero", "WebKitPointerLockPermissionRequest", (done) => {
      document.addEventListener("pointerlockerror", () => done("error"), { once: true });
      document.addEventListener("pointerlockchange", () => done("cambió"), { once: true });
      void (document.body.requestPointerLock() as unknown as Promise<void> | undefined)?.then(
        () => done("concedido"), (e) => done(e.name));
    }),
  ];
  // Lo que no llega a emitirse queda sin verificar, no aprobado.
  for (const { name, invoked, seen } of results) {
    check(`permiso, ${name}: ${invoked ? "denegado por Erid" : "NO VERIFICADO, no se emitió"}`,
      !/concedid|granted/.test(seen), seen);
  }
  check("el manejador de permisos se invocó", results.some((r) => r.invoked > 0),
    results.map((r) => r.invoked).join());
}

/** Marcos: cada caso deja constancia de que el intento se hizo. */
export async function frames(check: Check) {
  const violations: string[] = [];
  const violation = (e: SecurityPolicyViolationEvent) => violations.push(e.effectiveDirective);
  const messages: unknown[] = [];
  const message = (e: MessageEvent) => messages.push(e.data);
  document.addEventListener("securitypolicyviolation", violation);
  window.addEventListener("message", message);
  const add = (props: Partial<HTMLIFrameElement>) =>
    document.body.appendChild(Object.assign(document.createElement("iframe"), props));

  const blank = add({});
  await wait(300);
  const child = blank.contentWindow as any;
  // Es del mismo origen que el padre, que ya puede usar el puente: se anota, no es un fallo.
  check("marco about:blank: se crea", !!child,
    `manejador __webview__ ${child?.webkit?.messageHandlers?.__webview__ ? "" : "no "}alcanzable desde el padre`);

  const srcdoc = add({ srcdoc: "<script>parent.postMessage('corre', '*')</script>" });
  await wait(700);
  check("marco srcdoc: insertado y sin ejecutar nada", srcdoc.isConnected && messages.length === 0,
    `${messages.length} mensajes, violaciones: ${violations.join() || "ninguna"}`);

  violations.length = 0;
  const own = add({ src: "index.html" });
  await wait(700);
  check("marco del mismo origen: bloqueado por frame-src", violations.includes("frame-src"),
    violations.join() || "sin violación");

  const before = await invoke<number>("eridLog", "ventana nueva bloqueada");
  const opened = window.open("index.html");
  await wait(700);
  const blocked = (await invoke<number>("eridLog", "ventana nueva bloqueada")) - before;
  check("window.open del mismo origen: llega a Erid y se bloquea", opened === null && blocked === 1,
    `${blocked} bloqueos`);

  [blank, srcdoc, own].forEach((frame) => frame.remove());
  document.removeEventListener("securitypolicyviolation", violation);
  window.removeEventListener("message", message);
}
