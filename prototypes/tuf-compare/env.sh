#!/usr/bin/env bash
# Ejecuta un comando dentro de las toolchains fijadas, con cachés propias de la PoC.
# El flake se copia aparte: "path:." copiaría también las cachés al store de Nix.
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
c="$root/.cache"
mkdir -p "$c/flake" "$c/config"
cp "$root/flake.nix" "$c/flake/"
if [ -f "$root/flake.lock" ]; then cp "$root/flake.lock" "$c/flake/"; fi
export GOPATH="$c/gopath" GOMODCACHE="$c/go-mod" GOCACHE="$c/go-build" GOENV=off GOTOOLCHAIN=local
export CARGO_HOME="$c/cargo-home" CARGO_TARGET_DIR="$c/cargo-target"
exec nix develop "path:$c/flake" --command env XDG_CONFIG_HOME="$c/config" "$@"
