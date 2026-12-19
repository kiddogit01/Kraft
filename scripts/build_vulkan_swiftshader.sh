#!/usr/bin/env bash
# Chaîne de vérification visuelle SANS GPU :
#   1. en-têtes Vulkan + loader Khronos installés localement ;
#   2. SwiftShader (rasteriseur logiciel Vulkan, Apache-2.0) construit → ICD.
# Utilisé par les tests de rendu hors écran (ctest) quand aucun GPU n'est présent.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TP="$ROOT/third_party"
VULKAN_PREFIX="$TP/vulkan-install"

# cmake/ninja (venv pip si absents du système)
if ! command -v cmake >/dev/null || ! command -v ninja >/dev/null; then
    if [[ -x /tmp/venv/bin/cmake ]]; then
        export PATH="/tmp/venv/bin:$PATH"
    else
        python3 -m venv "$ROOT/.tools/venv"
        "$ROOT/.tools/venv/bin/pip" install --quiet cmake ninja
        export PATH="$ROOT/.tools/venv/bin:$PATH"
    fi
fi

# pkg-config : requis par le loader ; stub local si absent (sandbox sans apt).
# Les WSI Linux sont désactivés ci-dessous → pkg-config n'est jamais réellement utilisé.
if ! command -v pkg-config >/dev/null; then
    mkdir -p "$ROOT/.tools/bin"
    cat > "$ROOT/.tools/bin/pkg-config" <<'EOF'
#!/bin/sh
if [ "$1" = "--version" ]; then echo "0.29.2"; exit 0; fi
exit 1
EOF
    chmod +x "$ROOT/.tools/bin/pkg-config"
    export PATH="$ROOT/.tools/bin:$PATH"
fi

echo "[vulkan] en-têtes..."
cmake -G Ninja -S "$TP/Vulkan-Headers" -B "$TP/vulkan-headers-build" \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$VULKAN_PREFIX" >/dev/null
cmake --install "$TP/vulkan-headers-build" >/dev/null

echo "[vulkan] loader..."
cmake -G Ninja -S "$TP/Vulkan-Loader" -B "$TP/vulkan-loader-build" \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_PREFIX_PATH="$VULKAN_PREFIX" \
    -DCMAKE_INSTALL_PREFIX="$VULKAN_PREFIX" \
    -DBUILD_TESTS=OFF \
    -DBUILD_WSI_XCB_SUPPORT=OFF \
    -DBUILD_WSI_XLIB_SUPPORT=OFF \
    -DBUILD_WSI_XLIB_XRANDR_SUPPORT=OFF \
    -DBUILD_WSI_WAYLAND_SUPPORT=OFF >/dev/null
cmake --build "$TP/vulkan-loader-build" --parallel "$(nproc)"
cmake --install "$TP/vulkan-loader-build" >/dev/null

echo "[vulkan] SwiftShader (rasteriseur logiciel)..."
cmake -G Ninja -S "$TP/SwiftShader" -B "$TP/SwiftShader/build" \
    -DCMAKE_BUILD_TYPE=Release \
    -DSWIFTSHADER_BUILD_TESTS=OFF \
    -DSWIFTSHADER_BUILD_BENCHMARKS=OFF >/dev/null
cmake --build "$TP/SwiftShader/build" --parallel "$(nproc)"

ICD="$(find "$TP/SwiftShader/build" -name 'vk_swiftshader_icd*.json' | head -1)"
if [[ -z "$ICD" ]]; then
    echo "[vulkan] ICD SwiftShader introuvable dans $TP/SwiftShader/build" >&2
    exit 1
fi
echo "[vulkan] terminé. ICD : $ICD"
echo "[vulkan] exécution d'un test : "
echo "  VK_ICD_FILENAMES=$ICD LD_LIBRARY_PATH=$VULKAN_PREFIX/lib ctest --test-dir build --output-on-failure"
