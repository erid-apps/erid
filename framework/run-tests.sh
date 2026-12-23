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
echo "--- datos: $(ls "$XDG_DATA_HOME")"
exit $status
