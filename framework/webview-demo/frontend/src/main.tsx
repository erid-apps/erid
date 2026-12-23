import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { invoke, on, ready } from "../../../js/erid";
import { selfTest } from "./selftest";

function App() {
  const [welcome, setWelcome] = useState("esperando a Java…");
  useEffect(() => {
    const off = on<{ desde: string }>("welcome", (e) => setWelcome(`evento desde ${e.desde}`));
    requestAnimationFrame(() => void invoke("firstFrame"));
    void invoke<string | null>("config").then((foreignUrl) => {
      if (foreignUrl) void selfTest(foreignUrl);
      else ready();
    });
    return off;
  }, []);
  return (
    <main>
      <h1>Erid</h1>
      <p>{welcome}</p>
    </main>
  );
}

createRoot(document.getElementById("root")!).render(<App />);
