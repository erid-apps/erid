#!/bin/sh
# Entra en el shell del vertical slice con las cachés dentro de .cache/.
# Uso: ./env.sh [comando...]
# El flake se copia aparte para que Nix no meta cachés ni builds en el store.
set -eu
dir=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$dir/.cache/flake"
cp "$dir/flake.nix" "$dir/flake.lock" "$dir/.cache/flake/"
[ $# -gt 0 ] || set -- "${SHELL:-bash}"
exec nix --extra-experimental-features 'nix-command flakes' \
  develop --no-write-lock-file --profile "$dir/.cache/nix-profile" "path:$dir/.cache/flake" --command \
  env MAVEN_ARGS="-Dmaven.repo.local=$dir/.cache/m2" XDG_CACHE_HOME="$dir/.cache/xdg" XDG_DATA_HOME="$dir/.cache/data" "$@"
