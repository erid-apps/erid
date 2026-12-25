#!/bin/sh
# Shell de la referencia Tauri, con las cachés en ../.cache/. Uso: ./env.sh [comando...]
set -eu
dir=$(cd "$(dirname "$0")" && pwd)
cache=$(dirname "$dir")/.cache
mkdir -p "$cache/flake-tauri"
cp "$dir/flake.nix" "$dir/flake.lock" "$cache/flake-tauri/"
[ $# -gt 0 ] || set -- "${SHELL:-bash}"
exec nix --extra-experimental-features 'nix-command flakes' \
  develop --no-write-lock-file --profile "$cache/nix-profile-tauri" "path:$cache/flake-tauri" --command \
  env CARGO_HOME="$cache/cargo" CARGO_TARGET_DIR="$cache/tauri-target" XDG_CACHE_HOME="$cache/xdg" XDG_DATA_HOME="$cache/data" "$@"
