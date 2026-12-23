import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { invoke } from "./bridge";
import "./style.css";

function Call({ id, label, run }: { id: string; label: string; run: () => Promise<string> }) {
  const [result, setResult] = useState({ text: "", failed: false });
  const click = () =>
    run().then(
      (text) => setResult({ text, failed: false }),
      (error: Error) => setResult({ text: error.message, failed: true }),
    );
  return (
    <p>
      <button id={id} onClick={click}>{label}</button>
      <output id={`${id}-out`} className={result.failed ? "error" : ""}>{result.text}</output>
    </p>
  );
}

function App() {
  const [ticks, setTicks] = useState(0);
  useEffect(() => {
    requestAnimationFrame(() => void invoke("ready"));
    const timer = setInterval(() => setTicks((n) => n + 1), 100);
    return () => clearInterval(timer);
  }, []);
  return (
    <main>
      <h1>Erid</h1>
      <Call id="greet" label="Saludar desde Java" run={() => invoke("greet", "Erid")} />
      <Call id="divide" label="Dividir entre cero" run={() => invoke("divide", "1", "0")} />
      <Call id="lazy" label="Cargar módulo" run={() => import("./lazy").then((m) => m.message)} />
      <Call id="slow" label="Tarea de 1 s" run={() => invoke("slow", "1000")} />
      <small>Ticks de la interfaz: <span id="ticks">{ticks}</span></small>
    </main>
  );
}

createRoot(document.getElementById("root")!).render(<App />);
