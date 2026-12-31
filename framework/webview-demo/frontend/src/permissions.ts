// Contrato del puente (ADR 0003), visto desde la página.
import { EridError, invoke } from "../../../js/erid";

type Check = (name: string, ok: boolean, seen: unknown) => void;

export async function permissions(check: Check, failure: (command: string) => Promise<EridError>) {
  const internal = await failure("erid:clipboard.readText");
  check("un erid:* que no existe es unknown_command", internal.code === "unknown_command", internal.code);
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
