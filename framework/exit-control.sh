#!/bin/sh
# Control negativo del defecto 1: sin System.exit(0), "exit" y "exit-user" deben abortar o colgarse
# alguna vez. Si no, esas pruebas han dejado de detectarlo (o WebKitGTK lo ha corregido). Usa lo que
# compiló run-tests.sh. No forma parte de run-tests.sh: deja abortos a propósito.
# Uso: framework/exit-control.sh [escenario...]
set -u
cd "$(dirname "$0")"
cache=$(pwd)/../vertical-slice/.cache
m2="$cache/m2"
export XDG_DATA_HOME="$cache/data-framework"
cp="webview-demo/target/webview-demo-0.1.0-SNAPSHOT.jar:webview-api/target/webview-api-0.1.0-SNAPSHOT.jar"
cp="$cp:webview-avaje/target/webview-avaje-0.1.0-SNAPSHOT.jar"
cp="$cp:$m2/io/avaje/webview/avaje-webview/1.0-RC1/avaje-webview-1.0-RC1.jar:$m2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar"
# Sin volcados: cada aborto dejaría uno.
ulimit -c 0
status=0
[ $# -gt 0 ] || set -- exit exit-user
for scenario in "$@"; do
  bad=0
  log="$cache/fw-control-$scenario.log"
  for _ in $(seq 8); do
    ERID_SCENARIO=$scenario ERID_SKIP_EXIT=1 timeout 30 java --enable-native-access=ALL-UNNAMED \
      -cp "$cp" dev.erid.demo.Main > "$log" 2>&1
    code=$?
    # Solo cuenta si llegó hasta el final de main: un fallo de arranque no es el defecto.
    if ! grep -q '^sin System.exit' "$log"; then
      echo "FALLO control $scenario: no llegó a salir (código $code)"; tail -5 "$log"; exit 1
    fi
    [ $code -eq 0 ] || bad=$((bad + 1))
  done
  if [ $bad -gt 0 ]; then
    echo "OK    control $scenario: sin System.exit falla $bad de 8 veces"
  else
    echo "FALLO control $scenario: sin System.exit salió limpio 8 de 8; la prueba ya no detecta el defecto 1"
    status=1
  fi
done
exit $status
