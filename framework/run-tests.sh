#!/bin/sh
# Compila y ejecuta la autoprueba en JVM y en Native Image. Uso, desde la raíz del repositorio:
#   ./vertical-slice/env.sh framework/run-tests.sh [--jvm | --unit]
# --jvm omite Native Image. --unit solo compila y corre las pruebas sin ventana (no necesita pantalla). Por defecto Maven y pnpm trabajan sin red; con ERID_ONLINE=1 (la CI)
# pueden descargar lo que falte.
set -u
native=1
unit_only=0
for arg in "$@"; do
  case "$arg" in
    --jvm) native=0 ;;
    --unit) native=0 unit_only=1 ;;
    *) echo "uso: run-tests.sh [--jvm | --unit]" >&2; exit 2 ;;
  esac
done
pnpm_offline=--offline
mvn_offline=-o
if [ "${ERID_ONLINE:-}" = 1 ]; then pnpm_offline= mvn_offline=; fi
profile=
if [ $native = 1 ]; then profile=-Pnative; fi
cd "$(dirname "$0")"
# La versión sale del pom padre; sin ella no se sabe qué jar probar.
version=$(sed -n 's:^  <version>\(.*\)</version>$:\1:p' pom.xml)
[ -n "$version" ] || { echo "no se pudo leer la versión de framework/pom.xml" >&2; exit 1; }
cache=$(pwd)/../vertical-slice/.cache
m2="$cache/m2"
mkdir -p "$cache"
export XDG_DATA_HOME="$cache/data-framework"
# dev-test: lo que dejó una ejecución anterior entraría en la compilación del frontend.
rm -rf "$XDG_DATA_HOME" */target webview-demo/frontend/dev-test
if [ $unit_only = 0 ]; then
  (cd webview-demo/frontend && pnpm install $pnpm_offline --frozen-lockfile && pnpm build) > "$cache/fw-front.log" 2>&1 \
    || { tail -n 20 "$cache/fw-front.log"; exit 1; }
fi
# -DskipTests: las unitarias se ejecutan abajo, una sola vez y con su salida a la vista.
mvn -B -ntp $mvn_offline $profile -Dmaven.repo.local="$m2" -DskipTests package > "$cache/fw-build.log" 2>&1 \
  || { grep -E "ERROR|^Error" "$cache/fw-build.log" | head -n 20; exit 1; }
grep -E "Finished generating" "$cache/fw-build.log"
cp="webview-demo/target/webview-demo-$version.jar:webview-api/target/webview-api-$version.jar"
cp="$cp:webview-avaje/target/webview-avaje-$version.jar"
cp="$cp:$m2/io/avaje/webview/avaje-webview/1.0-RC2/avaje-webview-1.0-RC2.jar:$m2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar"
status=0
# Todos los timeout llevan -k: hay cuelgues que ignoran SIGTERM. Entonces dan 137 en vez de 124.
echo "--- Pruebas unitarias (sin ventana)"
java -cp "webview-api/target/test-classes:webview-api/target/classes" dev.erid.webview.ApiUnitChecks || status=1
java -cp "webview-avaje/target/test-classes:webview-avaje/target/classes:webview-api/target/classes:$m2/io/avaje/webview/avaje-webview/1.0-RC2/avaje-webview-1.0-RC2.jar" \
  dev.erid.webview.avaje.AvajeUnitChecks || status=1
if [ $unit_only = 1 ]; then exit $status; fi
# Un proceso que aborta al salir puede haber impreso todo en orden: el código también cuenta.
ran() {
  if [ "$1" -ne 0 ]; then echo "FALLO código de salida $1"; status=1
  else
    case "$ending" in
      return) echo "OK    salida sin abortar" ;;
      return-user) echo "OK    salida sin abortar tras cierre del usuario" ;;
    esac
  fi
}
for ending in user program error return return-user stuck watch; do
  echo "--- JVM, cierre $ending"
  ERID_SELF_TEST=$ending timeout -k 5 90 java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main \
    > "$cache/fw-jvm-$ending.log" 2>&1
  code=$?
  grep -E "^(OK|FALLO)|peticiones" "$cache/fw-jvm-$ending.log"
  ran $code
  if [ $native = 1 ]; then
    echo "--- Native Image, cierre $ending"
    ERID_SELF_TEST=$ending timeout -k 5 90 webview-demo/target/erid-demo > "$cache/fw-native-$ending.log" 2>&1
    code=$?
    grep -E "^(OK|FALLO)|peticiones" "$cache/fw-native-$ending.log"
    ran $code
  fi
done
# System.exit desde un callback de la ventana bloquea el hilo de GTK y desde un comando, a ese
# comando: en ambos casos se agota un solo plazo de 5 s.
exit_from() { # $1 = callback, $2 = etiqueta, $3 = registro; el resto, la orden
  from=$1 label=$2 log=$3
  shift 3
  ERID_EXIT_FROM=$from timeout -k 5 30 "$@" > "$log" 2>&1
  code=$?
  end=$(date +%s%3N)
  start=$(sed -n 's/^EXIT //p' "$log")
  ms=$((end - ${start:-0}))
  if [ $code -eq 0 ] && [ -n "$start" ] && [ $ms -ge 4500 ] && [ $ms -lt 8000 ]; then
    echo "OK    $label: System.exit desde $from sale en $ms ms"
  else
    echo "FALLO $label: System.exit desde $from, código $code, $ms ms"; status=1
  fi
}
echo "--- System.exit desde dentro de la aplicación"
for from in ready close command; do
  exit_from $from JVM "$cache/fw-jvm-exit-$from.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
  if [ $native = 1 ]; then
    exit_from $from "Native Image" "$cache/fw-native-exit-$from.log" webview-demo/target/erid-demo
  fi
done
# SIGTERM con un comando de 20 s: se le espera 5 s, se avisa en stderr y se sale con 143.
sigterm() { # $1 = etiqueta, $2 = registro; el resto, la orden
  label=$1 log=$2
  shift 2
  ERID_SCENARIO=sigterm "$@" > "$log" 2> "$log.err" &
  app=$!
  for _ in $(seq 100); do grep -q '^LONG' "$log" && break; sleep 0.2; done
  start=$(date +%s%3N)
  kill -TERM $app 2>/dev/null
  (sleep 20; kill -KILL $app 2>/dev/null) > /dev/null 2>&1 &
  guard=$!
  wait $app
  code=$?
  ms=$(($(date +%s%3N) - start))
  kill $guard 2>/dev/null
  if [ $code -eq 143 ] && [ $ms -ge 4500 ] && [ $ms -lt 7500 ] \
      && grep -q 'comando(s) sin terminar' "$log.err"; then
    echo "OK    $label: SIGTERM con un comando en curso sale con 143 en $ms ms y avisa"
  else
    echo "FALLO $label: SIGTERM, código $code, $ms ms, avisos: $(grep -c 'sin terminar' "$log.err")"; status=1
  fi
}
echo "--- SIGTERM con un comando en curso"
sigterm JVM "$cache/fw-jvm-sigterm.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
if [ $native = 1 ]; then
  sigterm "Native Image" "$cache/fw-native-sigterm.log" webview-demo/target/erid-demo
fi
# La demo mata su propio proceso web dos veces, con assets cargándose.
crash() { # $1 = etiqueta, $2 = registro; el resto, la orden
  label=$1 log=$2
  shift 2
  ERID_SCENARIO=crash timeout -k 5 60 "$@" > "$log" 2>&1
  code=$?
  if [ $code -eq 0 ] && grep -q '^OK    caída' "$log" && grep -q 'se recarga la página' "$log" \
      && grep -q 'se cierra la ventana' "$log" && ! grep -qE 'CRITICAL|no se pudo' "$log"; then
    echo "OK    $label: caída del proceso web, recarga una vez, cierra a la segunda y sin avisos de GTK"
  else
    echo "FALLO $label: caída del proceso web, código $code"; grep -E '^(OK|FALLO)|erid:|CRITICAL' "$log"; status=1
  fi
}
echo "--- Caída del proceso web"
crash JVM "$cache/fw-jvm-crash.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
if [ $native = 1 ]; then
  crash "Native Image" "$cache/fw-native-crash.log" webview-demo/target/erid-demo
fi
# El proceso web muere antes de que termine de cargar la primera página.
early_crash() { # $1 = escenario, $2 = etiqueta, $3 = registro; el resto, la orden
  scenario=$1 label=$2 log=$3
  shift 3
  ERID_SCENARIO=$scenario timeout -k 5 60 "$@" > "$log" 2>&1
  code=$?
  if [ $code -eq 0 ] && grep -q '^OK    caída antes' "$log" && ! grep -q 'CRITICAL' "$log"; then
    echo "OK    $label: caída antes de la primera página ($scenario), se vuelve a cargar"
  else
    echo "FALLO $label: $scenario, código $code"; grep -E '^(OK|FALLO)|erid:|CRITICAL' "$log"; status=1
  fi
}
early_crash early-crash JVM "$cache/fw-jvm-early.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
early_crash early-crash-dev JVM "$cache/fw-jvm-early-dev.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
if [ $native = 1 ]; then
  early_crash early-crash "Native Image" "$cache/fw-native-early.log" webview-demo/target/erid-demo
fi
# Una página de otro origen en la ventana, sin el bloqueo de navegación: el puente no la atiende.
foreign_origin() { # $1 = etiqueta, $2 = registro; el resto, la orden
  label=$1 log=$2
  shift 2
  ERID_SCENARIO=foreign-origin timeout -k 5 60 "$@" > "$log" 2>&1
  code=$?
  grep -E "^(OK|FALLO)" "$log"
  if [ $code -ne 0 ] || [ "$(grep -c '^OK    origen ajeno' "$log")" -ne 3 ]; then
    echo "FALLO $label: origen ajeno, código $code"; grep -E 'erid|Exception|WARNING' "$log"; status=1
  fi
}
echo "--- Página de otro origen"
foreign_origin JVM "$cache/fw-jvm-foreign.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
if [ $native = 1 ]; then
  foreign_origin "Native Image" "$cache/fw-native-foreign.log" webview-demo/target/erid-demo
fi
# erid:clipboard.readText con la capacidad concedida; el dueño del portapapeles es otro proceso.
clipboard_read() { # $1 = etiqueta, $2 = registro; el resto, la orden
  label=$1 log=$2
  shift 2
  ERID_SCENARIO=clipboard-read timeout -k 5 120 "$@" > "$log" 2>&1
  code=$?
  grep -E "^(OK|FALLO)" "$log"
  if [ $code -ne 0 ] || [ "$(grep -c '^OK    portapapeles' "$log")" -ne 20 ] \
      || grep -qE '^FALLO|CRITICAL' "$log"; then
    echo "FALLO $label: lectura del portapapeles, código $code"; grep -E 'erid|Exception|WARNING|CRITICAL' "$log"; status=1
  fi
}
echo "--- Lectura del portapapeles"
clipboard_read JVM "$cache/fw-jvm-clipboard.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
if [ $native = 1 ]; then
  clipboard_read "Native Image" "$cache/fw-native-clipboard.log" webview-demo/target/erid-demo
fi
# Cambiar de página con los 8 huecos del tope ocupados: la nueva no puede esperar detrás de ellos.
replaced() { # $1 = escenario, $2 = etiqueta, $3 = registro; el resto, la orden
  scenario=$1 label=$2 log=$3
  shift 3
  ERID_SCENARIO=$scenario timeout -k 5 90 "$@" > "$log" 2>&1
  code=$?
  if [ $code -eq 0 ] && grep -q '^OK    la página nueva' "$log" && ! grep -q 'CRITICAL' "$log"; then
    echo "OK    $label: $scenario, la página nueva carga en $(sed -n 's/^OK    la página nueva.*-> //p' "$log")"
  else
    echo "FALLO $label: $scenario, código $code"; grep -E '^(OK|FALLO)|erid:|CRITICAL' "$log"; status=1
  fi
}
for scenario in reload-slow reload-stuck crash-stuck; do
  replaced $scenario JVM "$cache/fw-jvm-$scenario.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
  if [ $native = 1 ]; then
    replaced $scenario "Native Image" "$cache/fw-native-$scenario.log" webview-demo/target/erid-demo
  fi
done
# Defecto 1 (SIGABRT al salir). Los modos "return" y "return-user" de la autoprueba NO bastan para
# vigilarlo: dejan assets cargándose (stuck.bin, slow.bin) cuyas referencias impiden la destrucción
# que aborta, así que salen con 0 aunque falte System.exit(0). "exit" y "exit-user" solo cargan la
# página y cierran. El aborto es intermitente: por eso se repite. El control negativo (sin la
# mitigación deben fallar) está en exit-control.sh, que la CI ejecuta. El close() tiene
# que llegar desde otro hilo:
# dentro de onReady no abortaba. Y sin mensajes a la página justo antes: un emit reciente oculta el
# aborto (así "exit-user" no lo detectaba).
clean_exit() { # $1 = escenario, $2 = etiqueta, $3 = repeticiones, $4 = registro; el resto, la orden
  scenario=$1 label=$2 times=$3 log=$4
  shift 4
  bad=0
  for _ in $(seq "$times"); do
    ERID_SCENARIO=$scenario timeout -k 5 30 "$@" > "$log" 2>&1 || bad=$((bad + 1))
  done
  if [ $bad -eq 0 ]; then
    echo "OK    $label: $scenario, $times de $times salidas limpias"
  else
    echo "FALLO $label: $scenario, $bad de $times salidas mal"; status=1
  fi
}
for scenario in exit exit-user; do
  clean_exit $scenario JVM 8 "$cache/fw-jvm-$scenario.log" java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
  if [ $native = 1 ]; then
    clean_exit $scenario "Native Image" 2 "$cache/fw-native-$scenario.log" webview-demo/target/erid-demo
  fi
done
# 60 assets de 8 MB a la vez con 256 MB de heap: sin tope de cargas, la mitad respondía 500.
big() { # $1 = etiqueta, $2 = registro; el resto, la orden
  label=$1 log=$2
  shift 2
  ERID_SCENARIO=big timeout -k 5 90 "$@" > "$log" 2>&1
  code=$?
  if [ $code -eq 0 ] && grep -q '^OK    60 assets' "$log"; then
    echo "OK    $label: 60 assets de 8 MB con -Xmx256m, 60 de 60 ($(sed -n 's/^PICO //p' "$log"))"
  else
    echo "FALLO $label: assets grandes, código $code; $(grep -m1 '^FALLO' "$log")"; status=1
  fi
}
big JVM "$cache/fw-jvm-big.log" java -Xmx256m --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
if [ $native = 1 ]; then
  big "Native Image" "$cache/fw-native-big.log" webview-demo/target/erid-demo -Xmx256m
fi
# Modo desarrollo: Vite en un puerto propio; si está ocupado, la prueba falla en vez de usar otro.
port=5179
dev="$(pwd)/webview-demo/frontend/dev-test"
mkdir -p "$dev"
vite=
trap 'test -n "$vite" && kill $vite 2>/dev/null' EXIT
for host in localhost 127.0.0.1; do
  # La prueba edita estos archivos: se regeneran en cada vuelta.
  printf '.probe {\n  color: rgb(1, 2, 3);\n}\n' > "$dev/probe.css"
  cat > "$dev/Probe.tsx" <<'TSX'
import { useState } from "react";
import "./probe.css";
export default function Probe() {
  const [n, setN] = useState(0);
  return <button className="probe" onClick={() => setN(n + 1)}>rev 1: {n}</button>;
}
TSX
  log="$cache/fw-vite-$host.log"
  (cd webview-demo/frontend && ERID_VITE_PORT=$port ERID_VITE_HOST=$host exec node node_modules/vite/bin/vite.js) \
    > "$log" 2>&1 &
  vite=$!
  for _ in $(seq 50); do grep -q "ready in" "$log" && break; sleep 0.2; done
  if kill -0 $vite 2>/dev/null; then
    echo "--- JVM, modo desarrollo en $host"
    ERID_SELF_TEST=dev ERID_DEV_SERVER=http://$host:$port ERID_PROBE="$dev" \
      timeout -k 5 90 java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main \
      > "$cache/fw-jvm-dev-$host.log" 2>&1 || status=1
    grep -E "^(OK|FALLO)|peticiones" "$cache/fw-jvm-dev-$host.log"
    kill $vite
  else
    echo "FALLO Vite no arrancó"; tail -n 5 "$log"; status=1
  fi
  wait $vite 2>/dev/null
  vite=
done
if [ $native = 1 ]; then
  echo "--- Native Image rechaza devServer"
  ERID_DEV_SERVER=http://localhost:$port timeout -k 5 30 webview-demo/target/erid-demo > "$cache/fw-native-dev.log" 2>&1
  code=$?
  if [ $code -ne 0 ] && [ $code -ne 124 ] && [ $code -ne 137 ] && grep -q "devServer solo está permitido en la JVM" "$cache/fw-native-dev.log"; then
    echo "OK    el binario nativo no abre la ventana"
  else
    echo "FALLO el binario nativo no rechazó devServer (código $code)"; status=1
  fi
fi
# Fuera del escenario anterior, ningún mensaje propio puede tropezar con el control de origen.
if ls "$cache"/fw-*.log | grep -v -- '-foreign.log' | xargs grep -l 'origen no válido'; then
  echo "FALLO un escenario propio se rechazó por origen"; status=1
else
  echo "OK    ningún escenario propio se rechazó por origen"
fi
if [ $native = 1 ]; then
  if grep -E 'MissingForeignRegistrationError|Gtk-CRITICAL|LinuxAssets' "$cache"/fw-native-*.log; then
    echo "FALLO registros nativos con errores de FFM o de GTK"; status=1
  else
    echo "OK    registros nativos sin MissingForeignRegistrationError, Gtk-CRITICAL ni LinuxAssets"
  fi
fi
echo "--- datos: $(ls "$XDG_DATA_HOME")"
exit $status
