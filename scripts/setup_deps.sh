#!/usr/bin/env bash
# Récupère les dépendances externes de Kraft (jamais versionnées dans le dépôt).
# Références épinglées : tags Git ou commit SHA. Vérification sha256 des tarballs.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TP="$ROOT/third_party"
SRC="$TP/src"
mkdir -p "$SRC"

# name | url | sha256 | dest
DEPS=(
  "filament
https://codeload.github.com/google/filament/tar.gz/refs/tags/v1.75.1
1201bf6e7f266ae68f2a6613bea8b7d8bd5e571c0abc19d4072846f7a265ddac
$TP/filament"
  "sdl3
https://codeload.github.com/libsdl-org/SDL/tar.gz/refs/tags/release-3.4.22
57f2e10625fcc9190e3393d1c28dc9162e86c72414c50fff679d3e3c3519c349
$TP/SDL"
  "googletest
https://codeload.github.com/google/googletest/tar.gz/refs/tags/v1.18.0
6e3191c1455468b3fc35a417fb565c1c5071aee1b7e7f85e30cf48a98d37d8b5
$TP/googletest"
  "vulkan-headers
https://codeload.github.com/KhronosGroup/Vulkan-Headers/tar.gz/refs/tags/vulkan-sdk-1.4.370.0
e5c30210ffe513138552c12f5e3cc98224c9982df6ed93a4b7c76e7a8524ac1e
$TP/Vulkan-Headers"
  "vulkan-loader
https://codeload.github.com/KhronosGroup/Vulkan-Loader/tar.gz/refs/tags/vulkan-sdk-1.4.370.0
9cee8f35624609197e5d9893867bd49b6be2c527099925bf782c916883abaff3
$TP/Vulkan-Loader"
  "swiftshader
https://codeload.github.com/google/SwiftShader/tar.gz/8c473a111d30c193683b93600b6f571940800d08
e3edf388d6cfea0b9aa04a591e222d2aed4b37facaf35ed74d830bee33d7566f
$TP/SwiftShader"
  "nlohmann-json
https://codeload.github.com/nlohmann/json/tar.gz/refs/tags/v3.11.3
0d8ef5af7f9794e3263480193c491549b2ba6cc74bb018906202ada498a79406
$TP/json"
  "lua
https://codeload.github.com/lua/lua/tar.gz/refs/tags/v5.4.9
76def9b3b100e029bfbe37c985d869d0ed993a0cf1a157df282d6dcd9d6a4e15
$TP/lua"
  "stb
https://codeload.github.com/nothings/stb/tar.gz/21866938dc8288aec83f31bb02e655a0d3847cd7
53acae7521c3456309e5ca44a738819040e2c458b1a8e808d2950abbea5e146c
$TP/stb"
)

if [[ "${1:-}" == "--scene-only" ]]; then
  scene_deps=()
  for entry in "${DEPS[@]}"; do
    if [[ "${entry%%$'\n'*}" == "nlohmann-json" || "${entry%%$'\n'*}" == "lua" ]]; then
      scene_deps+=("$entry")
    fi
  done
  DEPS=("${scene_deps[@]}")
elif [[ $# -gt 0 ]]; then
  echo "Usage: $0 [--scene-only]" >&2
  exit 2
fi

fetch_one() {
  local name="$1" url="$2" sha="$3" dest="$4"
  local tgz="$SRC/$name.tgz"
  local marker="$dest/.kraft-fetched"

  if [ -d "$dest" ] && [ -f "$marker" ] && [ "$(cat "$marker")" = "$sha" ]; then
    echo "[deps] $name : déjà présent"
    return 0
  fi

  if [ ! -f "$tgz" ]; then
    echo "[deps] $name : téléchargement..."
    curl -fsSL --retry 3 -o "$tgz" "$url"
  fi

  if [[ "$sha" == __SHA_* ]]; then
    echo "[deps] $name : sha256 non épinglé → $(sha256sum "$tgz" | cut -d' ' -f1)  (à mettre à jour dans setup_deps.sh)"
  else
    echo "$sha  $tgz" | sha256sum -c - >/dev/null || { echo "[deps] $name : ECHEC sha256" >&2; exit 1; }
    echo "[deps] $name : sha256 OK"
  fi

  rm -rf "$dest"
  mkdir -p "$dest"
  tar -xzf "$tgz" --strip-components=1 -C "$dest"
  printf '%s' "$sha" > "$marker"
  echo "[deps] $name : extrait dans $dest"
}

for entry in "${DEPS[@]}"; do
  fields=()
  mapfile -t fields <<<"$entry"
  fetch_one "${fields[0]}" "${fields[1]}" "${fields[2]}" "${fields[3]}"
done

echo "[deps] Terminé."
