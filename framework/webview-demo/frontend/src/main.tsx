import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { invoke, on, ready } from "../../../js/erid";
import { devTest } from "./devtest";
import { scenario } from "./scenario";
import { selfTest } from "./selftest";

function App() {
  const [welcome, setWelcome] = useState("esperando a Java…");
  useEffect(() => {
    const off = on<{ desde: string }>("welcome", (e) => setWelcome(`evento desde ${e.desde}`));
    requestAnimationFrame(() => void invoke("firstFrame"));
    type Servers = { foreign: string; allowed: string; devServer: string | null };
    type Config = Servers | { scenario: string } | null;
    void invoke<Config>("config").then((servers) => {
      if (servers && "scenario" in servers) void scenario(servers.scenario);
      else if (servers?.devServer) void devTest(servers.foreign, servers.devServer);
      else if (servers) void selfTest(servers.foreign, servers.allowed);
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
