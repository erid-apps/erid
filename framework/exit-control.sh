#!/bin/sh
# Control negativo del defecto 1: sin System.exit(0), "exit" y "exit-user" deben abortar con SIGABRT
# (134) en alguna de hasta 8 repeticiones. Un cuelgue (124) u otro código no lo demuestra. Si no
# aborta, esas pruebas han dejado de detectarlo (o WebKitGTK lo ha corregido). Usa lo que compiló
# run-tests.sh. No forma parte de run-tests.sh: deja abortos a propósito.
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
  log="$cache/fw-control-$scenario.log"
  aborted=
  for attempt in $(seq 8); do
    start=$(date +%s%3N)
    ERID_SCENARIO=$scenario ERID_SKIP_EXIT=1 timeout 30 java --enable-native-access=ALL-UNNAMED \
      -cp "$cp" dev.erid.demo.Main > "$log" 2> "$log.err"
    code=$?
    ms=$(($(date +%s%3N) - start))
    echo "      $scenario, repetición $attempt: código $code en $ms ms"
    if [ $code -ne 0 ] && [ $code -ne 134 ]; then tail -15 "$log.err"; fi
    # Solo cuenta si llegó hasta el final de main: un fallo de arranque no es el defecto.
    if ! grep -q '^sin System.exit' "$log"; then
      echo "FALLO control $scenario: no llegó a salir (código $code)"; tail -5 "$log" "$log.err"; exit 1
    fi
    if [ $code -eq 134 ]; then aborted=$attempt; break; fi
  done
  if [ -n "$aborted" ]; then
    echo "OK    control $scenario: sin System.exit aborta (134) en la repetición $aborted"
  else
    echo "FALLO control $scenario: ningún aborto (134) en 8 repeticiones sin System.exit"
    status=1
  fi
done
exit $status
