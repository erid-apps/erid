// Escenarios que run-tests.sh observa desde fuera (ERID_SCENARIO); no son la autoprueba.
import { invoke, ready } from "../../../js/erid";

export async function scenario(name: string) {
  if (name === "sigterm") void invoke("longTask");
  ready();
}
