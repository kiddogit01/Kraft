# Compilation — desktop (étape 1)

> Étape 1 du plan : socle compilable. Cet document décrit **ce qui a été vérifié** et
> **ce qui reste à vérifier sur votre machine**. Aucun export Android/iOS à ce stade.

## Résumé des commandes

```bash
./scripts/setup_deps.sh               # télécharge et vérifie (sha256) les dépendances
./scripts/build_filament.sh           # Filament (Vulkan seul — fonctionne sans dépendance système)
./scripts/build_vulkan_swiftshader.sh # optionnel : loader Vulkan + rasteriseur logiciel
cmake -G Ninja -B build               # configure Kraft
cmake --build build --parallel 2      # construit moteur + tests + hello_cube
ctest --test-dir build --output-on-failure   # tests unitaires + test de rendu
./build/samples/hello_cube/hello_cube --headless --frames 60 --out hello_cube.png
```

Sur une **machine avec écran et pilotes graphiques** (voir « Mode desktop » plus bas) :

```bash
./scripts/build_filament.sh --desktop # + OpenGL + X11/Wayland
cmake -G Ninja -B build
cmake --build build --parallel
./build/samples/hello_cube/hello_cube  # ouvre une fenêtre avec la scène cube + sol + lumières
```

## Construire le modèle de scène seul (sans Filament ni SDL)

Le modèle C++ versionné `kraft-project` v1 et ses tests peuvent être compilés sans télécharger ou construire Filament :

```bash
./scripts/setup_deps.sh --scene-only
cmake -S . -B build-scene \
  -DKRAFT_BUILD_RENDERER=OFF -DKRAFT_BUILD_SAMPLES=OFF -DKRAFT_BUILD_TESTS=ON
cmake --build build-scene --parallel 2
ctest --test-dir build-scene --output-on-failure
```

Cette configuration valide le format de projet partagé avec l'éditeur Android, les composants `Transform`, `MeshRenderer`, `Spin`, `RigidBody` et `BoxCollider`, les opérations de scène et la simulation AABB. Elle ne valide ni le renderer Filament, ni l'APK Android, ni le pont JNI.

## Prérequis

| Environnement | Requis |
|---|---|
| **Sandbox CI (cette session)** | Python 3.11, réseau vers GitHub + PyPI. `cmake`/`ninja` via `pip` et **clang via `pip install ziglang`** (le script `build_filament.sh` s'en charge automatiquement). **Aucun GPU, aucun affichage, apt indisponible.** |
| **Machine de dev Linux** | `clang 17+` (chemin officiel Filament) — ou rien du tout : `build_filament.sh` installe zig/clang via pip si `CC/CXX` ne sont pas définis ; gcc 12+ accepté (support « expérimental » Filament + `-fpermissive`, non retenu). Mode `--desktop` : `libgl1-mesa-dev libglu1-mesa-dev libx11-dev libxext-dev libxi-dev libxcomposite-dev libxcursor-dev libxrandr-dev libxxf86vm-dev` |
| **macOS** | Xcode + cmake/ninja (chemin iOS non traité à l'étape 1) |

## Les trois scripts

### 1. `scripts/setup_deps.sh`
Télécharge depuis GitHub (codeload) des tarballs **épinglés par tag/commit et vérifiés en sha256**
dans `third_party/` (ignoré par git) : Filament v1.75.1 (pin unique côté desktop **et** Android), SDL3 release-3.4.22, GoogleTest v1.18.0,
Vulkan-Headers/Loader (SDK 1.4.370.0), SwiftShader (commit épinglé), stb et nlohmann/json v3.11.3.
L'option `--scene-only` ne récupère que nlohmann/json, nécessaire au modèle C++ de projet.

### 2. `scripts/build_filament.sh`
Build **séparé** de Filament (gros : ~1 500 cibles ; plusieurs minutes à ~30 min selon la machine).

- **Compilateur** : `CC`/`CXX` si définis (la CI utilise `clang-18`, chemin officiel Filament) ;
  sinon le script installe **ziglang via pip** et l'utilise comme clang (testé ici : clang 22,
  identification CMake « Clang ») ; sinon g++ avec `-fpermissive` (support GCC *expérimental* de
  Filament — deux erreurs de constance/attributs GCC12 ont été rencontrées, chemin non retenu).
- Mode par défaut (**sandbox**) : `FILAMENT_SUPPORTS_OPENGL=OFF`, sans X11 → **zéro dépendance
  système**, Vulkan uniquement.
- Mode `--desktop` : + OpenGL + X11/Wayland (demande les paquets de dev ci-dessus).

Installe dans `third_party/filament-install/` (en-têtes + libs statiques + `matc`).

### 3. `scripts/build_vulkan_swiftshader.sh`
Construit le **loader Vulkan** (Khronos) et **SwiftShader** (rasteriseur logiciel Apache-2.0,
chemin officiellement testé par Filament pour le rendu sans GPU — voir `BUILDING.md` de Filament,
section « Software Rasterization »). Fournit l'ICD utilisé par le test de rendu `RenderOffscreen.*`
et la capture `hello_cube --headless`.

Notes sandbox : si `pkg-config` est absent, le script crée un **stub local** (`.tools/bin/pkg-config`)
— inoffensif car toutes les options WSI du loader sont désactivées.

## Ce qui est VÉRIFIÉ dans la sandbox (2026-12-18)

Tout ce qui suit a été **exécuté et observé** dans la sandbox (2 CPU, sans GPU ni affichage) :

- [x] `./scripts/setup_deps.sh --scene-only` : nlohmann/json v3.11.3 téléchargé et sha256 vérifié.
- [x] `./scripts/build_filament.sh` : Filament **v1.75.1** construit en CI (job « Linux — build + tests », run 50652965357) — ré-alignement Phase 2 (desktop = Android) ; build initial documenté en v1.82.0 (**clang 22.1.8 via
      `pip install ziglang`**, 1 504 cibles, mode Vulkan seul) et installé dans
      `third_party/filament-install/` (en-têtes, libs statiques, `matc`).
- [x] `./scripts/build_vulkan_swiftshader.sh` : loader Vulkan + ICD
      `third_party/SwiftShader/build/Linux/vk_swiftshader_icd.json` ; le test de rendu
      détecte le périphérique « SwiftShader Device (LLVM 10.0.0) », API Vulkan 1.3.
- [x] `cmake -G Ninja -B build && cmake --build build --parallel 2` : **0 erreur**
      (moteur core + render, `matc` compile `kraft_lit.mat`, `hello_cube`, `kraft_tests`).
- [x] `ctest --test-dir build --output-on-failure` : **10 tests sur 10 verts**, dont
      `RenderOffscreen.CubeSceneProducesNonUniformFrame` qui rend **réellement** la scène
      en 320×180 via SwiftShader et vérifie le contraste du PNG (max−min ≥ 40).
- [x] `hello_cube --headless --frames 60 --width 640 --height 360` : capture PNG
      `hello_cube.png` — **vérifiée visuellement** : cube orange sur sol gris, ciel sombre,
      face supérieure éclairée par le soleil (orientation de lecture confirmée).
- [x] Comportement sans Vulkan : `RenderOffscreen` passe en **SKIP explicite** et
      `hello_cube --headless` échoue proprement avec un message clair (aucun crash).
- [x] **Mode fenêtré + backend OpenGL exécutés réellement en CI Linux** sous
      **Xvfb** (écran 1280×720×24) : `hello_cube --backend opengl
      --frames 60` crée une vraie fenêtre X11, un vrai contexte GLX et rend
      60 frames via **llvmpipe (GL 4.5)** — vérifié par grep du log (« mode
      fenêtré, backend opengl »), le repli headless silencieux ferait échouer
      l'étape. La **sonde `tests/glx_probe.c`** (mêmes appels que PlatformGLX)
      précède le test : GLX 1.4, 20 fbconfigs, contexte 4.5, pbuffer, GL_RENDERER
      = llvmpipe. Deux correctifs découverts ainsi : `FILAMENT_SUPPORTS_WAYLAND`
      désactive X11 chez Filament (→ `PlatformGLX` absent), et la tentative
      GL 4.6 de PlatformGLX lève `GLXBadFBConfig` (tuait le process via le
      handler Xlib par défaut) → handler d'erreurs X11 installé par
      `engine/render` avant `Engine::create`.

Points techniques résolus en cours de route (utiles si vous reproduisez) :
`matc -p all` (shader models mobile **et** desktop), normales fournies via l'attribut
`TANGENTS` (quaternion — Filament n'a pas d'attribut NORMAL), `-stdlib=libc++` imposé dès
que le compilateur est clang, `-fsanitize=undefined` au lien (zig instrumente UBSan par
défaut), libs `glslang`/`SPIRV` prises dans l'arbre de build Filament (pas installées par
Filament).

## Ce qui reste à VÉRIFIER sur machine avec affichage

- La fenêtre `hello_cube` et le backend OpenGL sont **exécutés en CI sous Xvfb**
  (voir ci-dessus) — mais jamais sur un **vrai affichage physique** avec un pilote
  GPU propriétaire. À valider chez vous : la scène doit afficher un cube orange sur
  un sol gris avec ombres portées, sans `xvfb-run`.
- Le backend OpenGL de la sandbox locale reste non compilable (en-têtes GL absents) :
  il est couvert par la CI.

## Tests

```bash
ctest --test-dir build --output-on-failure
```

- `test_core` : journal, horloge, configuration, cycle de vie (toujours exécutés).
- `RenderOffscreen.CubeSceneProducesNonUniformFrame` : rend **réellement** la scène en headless
  (SwiftShader si disponible) et vérifie le contraste du PNG. **Sans Vulkan : SKIP explicite**
  (le test ne ment pas — il ne valide le rendu que si un backend est présent).

## Limitations de l'étape 1

- Pas d'export Android/iOS (étapes 3 et 6).
- Pas d'IBL/env map (lumière de remplissage à la place) — scène de démo uniquement.
- Le mode fenêtré n'est pas vérifiable dans la sandbox (voir ci-dessus).
