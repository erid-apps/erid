// Escenarios que run-tests.sh observa desde fuera (ERID_SCENARIO); no son la autoprueba.
import { invoke, ready } from "../../../js/erid";

export async function scenario(name: string) {
  if (name === "sigterm") void invoke("longTask");
  if (name === "crash") {
    // Cargas en vuelo cuando Java mate el proceso web: una termina después y la otra no.
    void fetch("slow.bin");
    void fetch("stuck.bin");
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  ready();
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
