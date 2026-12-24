#!/bin/sh
# Compila y ejecuta la autoprueba en JVM y en Native Image. Uso, desde la raíz del repositorio:
#   ./vertical-slice/env.sh framework/run-tests.sh
set -u
cd "$(dirname "$0")"
cache=$(pwd)/../vertical-slice/.cache
export XDG_DATA_HOME="$cache/data-framework"
rm -rf "$XDG_DATA_HOME" */target
(cd webview-demo/frontend && pnpm install --offline --frozen-lockfile && pnpm build) > "$cache/fw-front.log" 2>&1 \
  || { tail -20 "$cache/fw-front.log"; exit 1; }
mvn -B -ntp -o -Pnative package > "$cache/fw-build.log" 2>&1 \
  || { grep -E "ERROR|^Error" "$cache/fw-build.log" | head -20; exit 1; }
grep -E "Finished generating" "$cache/fw-build.log"
m2="$cache/m2"
cp="webview-demo/target/webview-demo-0.1.0-SNAPSHOT.jar:webview-api/target/webview-api-0.1.0-SNAPSHOT.jar"
cp="$cp:webview-avaje/target/webview-avaje-0.1.0-SNAPSHOT.jar"
cp="$cp:$m2/io/avaje/webview/avaje-webview/1.0-RC1/avaje-webview-1.0-RC1.jar:$m2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar"
status=0
for ending in user program error; do
  echo "--- JVM, cierre $ending"
  ERID_SELF_TEST=$ending timeout 90 java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main \
    > "$cache/fw-jvm-$ending.log" 2>&1 || status=1
  grep -E "^(OK|FALLO)|peticiones" "$cache/fw-jvm-$ending.log"
  echo "--- Native Image, cierre $ending"
  ERID_SELF_TEST=$ending timeout 90 webview-demo/target/erid-demo > "$cache/fw-native-$ending.log" 2>&1 || status=1
  grep -E "^(OK|FALLO)|peticiones" "$cache/fw-native-$ending.log"
done
# Modo desarrollo: Vite en un puerto propio; si está ocupado, la prueba falla en vez de usar otro.
port=5179
mkdir -p webview-demo/frontend/dev-test
probe="$(pwd)/webview-demo/frontend/dev-test/Probe.tsx"
cat > "$probe" <<'TSX'
import { useState } from "react";
export default function Probe() {
  const [n, setN] = useState(0);
  return <button onClick={() => setN(n + 1)}>versión 1: {n}</button>;
}
TSX
(cd webview-demo/frontend && ERID_VITE_PORT=$port exec node node_modules/vite/bin/vite.js) > "$cache/fw-vite.log" 2>&1 &
vite=$!
trap 'kill $vite 2>/dev/null' EXIT
for _ in $(seq 50); do grep -q "ready in" "$cache/fw-vite.log" && break; sleep 0.2; done
if kill -0 $vite 2>/dev/null; then
  echo "--- JVM, modo desarrollo"
  ERID_SELF_TEST=dev ERID_DEV_SERVER=http://localhost:$port ERID_PROBE="$probe" \
    timeout 90 java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main \
    > "$cache/fw-jvm-dev.log" 2>&1 || status=1
  grep -E "^(OK|FALLO)|peticiones" "$cache/fw-jvm-dev.log"
else
  echo "FALLO Vite no arrancó"; tail -5 "$cache/fw-vite.log"; status=1
fi
echo "--- Native Image rechaza devServer"
ERID_DEV_SERVER=http://localhost:$port timeout 30 webview-demo/target/erid-demo > "$cache/fw-native-dev.log" 2>&1
code=$?
if [ $code -ne 0 ] && [ $code -ne 124 ] && grep -q "devServer solo está permitido en la JVM" "$cache/fw-native-dev.log"; then
  echo "OK    el binario nativo no abre la ventana"
else
  echo "FALLO el binario nativo no rechazó devServer (código $code)"; status=1
fi
echo "--- datos: $(ls "$XDG_DATA_HOME")"
exit $status
