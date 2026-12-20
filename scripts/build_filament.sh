#!/usr/bin/env bash
# Construit et installe Filament pour Kraft (build séparé du projet principal).
#
# Usage :
#   scripts/build_filament.sh            # config sandbox/CI : Vulkan seul, sans X11/GL
#                                        #   (aucune dépendance système — vérifiable ici)
#   scripts/build_filament.sh --desktop  # config machine de dev : + OpenGL + X11
#                                        #   (nécessite libgl1-mesa-dev, libx11-dev, etc.)
#
# Prérequis : ./scripts/setup_deps.sh , cmake+ninja (pip install cmake ninja),
#             C++20 (gcc12+ avec le support expérimental GCC de Filament, ou clang17+).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FILAMENT_SRC="$ROOT/third_party/filament"
FILAMENT_BUILD="$ROOT/third_party/filament-build"
FILAMENT_INSTALL="$ROOT/third_party/filament-install"
VULKAN_HEADERS="$ROOT/third_party/Vulkan-Headers/include"

MODE="sandbox"
if [[ "${1:-}" == "--desktop" ]]; then
    MODE="desktop"
elif [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
    grep '^#' "$0" | sed 's/^# \{0,1\}//'
    exit 0
fi

if [[ ! -d "$FILAMENT_SRC" ]]; then
    echo "[filament] sources absentes — exécuter ./scripts/setup_deps.sh" >&2
    exit 1
fi

# cmake/ninja : venv pip ou système
if ! command -v cmake >/dev/null || ! command -v ninja >/dev/null; then
    if [[ -x /tmp/venv/bin/cmake ]]; then
        export PATH="/tmp/venv/bin:$PATH"
    else
        python3 -m venv "$ROOT/.tools/venv"
        "$ROOT/.tools/venv/bin/pip" install --quiet cmake ninja
        export PATH="$ROOT/.tools/venv/bin:$PATH"
    fi
fi

# Compilateur :
#   1. CC/CXX si définis par l'utilisateur (CI : clang officiel) ;
#   2. sinon zig (pypi : `pip install ziglang`) — fournit clang + libc++ sans dépendance système ;
#   3. sinon g++ (Filament : support « expérimental », d'où -fpermissive).
if [[ -z "${CXX:-}" ]]; then
    ZIG_PY=""
    for candidate in python3 /tmp/venv/bin/python3 "$ROOT/.tools/venv/bin/python3"; do
        if command -v "$candidate" >/dev/null 2>&1 && \
           "$candidate" -m ziglang version >/dev/null 2>&1; then
            ZIG_PY="$(command -v "$candidate")"
            break
        fi
    done
    if [[ -z "$ZIG_PY" ]]; then
        echo "[filament] installation de ziglang (clang) via pip..."
        python3 -m venv "$ROOT/.tools/venv"
        "$ROOT/.tools/venv/bin/pip" install --quiet ziglang
        ZIG_PY="$ROOT/.tools/venv/bin/python3"
    fi
    mkdir -p "$ROOT/.tools/bin"
    printf '#!/bin/sh\nexec %s -m ziglang cc "$@"\n' "$ZIG_PY" > "$ROOT/.tools/bin/kraft-cc"
    printf '#!/bin/sh\nexec %s -m ziglang c++ "$@"\n' "$ZIG_PY" > "$ROOT/.tools/bin/kraft-cxx"
    chmod +x "$ROOT/.tools/bin/kraft-cc" "$ROOT/.tools/bin/kraft-cxx"
    export CC="$ROOT/.tools/bin/kraft-cc"
    export CXX="$ROOT/.tools/bin/kraft-cxx"
    echo "[filament] compilateur : zig/clang ($("$ZIG_PY" -m ziglang c++ --version 2>/dev/null | head -1))"
fi

# -fpermissive est nécessaire avec GCC (support « expérimental » de Filament) ;
# clang (compilateur officiel de Filament, y compilé via zig) ne l'accepte pas.
# -Wno-unused-command-line-argument : zig ignore -stdlib=libc++ (fourni par Filament) et
# certains de ses targets compilent en -Werror.
CXX_FLAGS="-I${VULKAN_HEADERS} -Wno-unused-command-line-argument"
C_FLAGS="-Wno-unused-command-line-argument"
case "${CXX}" in
    *g++*|*gcc*) CXX_FLAGS+=" -fpermissive" ;;
esac

CMAKE_ARGS=(
    -G Ninja
    -S "$FILAMENT_SRC"
    -B "$FILAMENT_BUILD"
    -DCMAKE_BUILD_TYPE=Debug
    -DCMAKE_CXX_FLAGS="${CXX_FLAGS}"
    -DCMAKE_C_FLAGS="${C_FLAGS}"
    -DFILAMENT_ENABLE_EXPERIMENTAL_GCC_SUPPORT=ON
    -DFILAMENT_SUPPORTS_VULKAN=ON
    -DFILAMENT_SKIP_SDL2=ON
    -DFILAMENT_SKIP_SAMPLES=ON
    -DFILAMENT_BUILD_TESTING=OFF
    -DCMAKE_INSTALL_PREFIX="$FILAMENT_INSTALL"
)

if [[ "$MODE" == "desktop" ]]; then
    # Backends et WSI complets : nécessite les paquets système de dev (GL/X11).
    # Attention Filament : FILAMENT_SUPPORTS_WAYLAND=ON DÉSACTIVE X11 (bloc
    # if/elseif de CMakeLists.txt) → pas de PlatformGLX → backend OpenGL
    # « not supported in this build ». On cible X11/GLX (SDL fournit la fenêtre).
    CMAKE_ARGS+=(
        -DFILAMENT_SUPPORTS_OPENGL=ON
        # XCB=OFF volontaire (Filament 1.75.1) : VulkanPlatform.cpp exige
        # VK_KHR_xcb_surface dans l'instance quand XCB *et* XLIB sont compilés
        # (assert `mForceXCBSwapchain`), or le loader Vulkan de la CI est bâti
        # sans WSI (build_vulkan_swiftshader.sh) → panic au premier test
        # offscreen. XLIB=ON suffit : FILAMENT_SUPPORTS_X11 = XCB OR XLIB →
        # PlatformGLX et la fenêtre Xvfb restent disponibles ; aucune surface
        # Vulkan fenêtrée n'est créée (la fenêtre utilise le backend OpenGL).
        -DFILAMENT_SUPPORTS_XCB=OFF
        -DFILAMENT_SUPPORTS_XLIB=ON
        -DFILAMENT_SUPPORTS_WAYLAND=OFF
    )
    # Matériaux avec les 3 APIs (voir engine/render/CMakeLists.txt).
    echo "[filament] mode desktop : OpenGL + X11 (XLIB) activés, XCB off (compat 1.75.1)"
else
    # Sandbox/CI sans dépendances système : Vulkan seul.
    CMAKE_ARGS+=(
        -DFILAMENT_SUPPORTS_OPENGL=OFF
        -DFILAMENT_SUPPORTS_XCB=OFF
        -DFILAMENT_SUPPORTS_XLIB=OFF
        -DFILAMENT_SUPPORTS_WAYLAND=OFF
    )
    echo "[filament] mode sandbox : Vulkan seul (sans GL/X11)"
fi

echo "[filament] configure + build + install..."
cmake "${CMAKE_ARGS[@]}"
cmake --build "$FILAMENT_BUILD" --parallel "$(nproc)"
cmake --install "$FILAMENT_BUILD"
echo "[filament] installé dans $FILAMENT_INSTALL"
