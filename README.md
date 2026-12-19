# Kraft

Moteur 3D multiplateforme visant Android et iOS (cœur C++, rendu Filament, éditeur mobile Jetpack Compose). Projet en construction par étapes vérifiables.

## État actuel

- **Étape 0 — audit et proposition : terminée, choix confirmés le 2026-12-18 (révision 3).** Voir [`docs/etape-0-audit-et-proposition.md`](docs/etape-0-audit-et-proposition.md) : état du dépôt, environnement de build, cible matérielle (**OnePlus 12R / Snapdragon 8 Gen 2**), matrice des capacités de Filament (natives / à implémenter / non prouvées), niveaux de qualité et dégradation thermique, portier de validation du renderer, feuille de route.
- **Étape 1 — socle compilable : livrée et vérifiée le 2026-12-18.** Voir [`docs/build-desktop.md`](docs/build-desktop.md) pour les commandes détaillées et le détail des vérifications. Livré :
  - structure CMake (`engine/core`, `engine/render`, `samples/hello_cube`, `tests/`) ;
  - `engine/core` : journal, horloge, configuration, cycle de vie d'application ;
  - `engine/render` : wrapper Filament (scène cube + sol + deux soleils, rendu offscreen headless, capture PNG) ;
  - scripts de build reproductibles (`setup_deps`, `build_filament`, `build_vulkan_swiftshader`) ;
  - GoogleTest + CI GitHub Actions (Linux, GL/Vulkan, capture publiée en artefact).
- Étapes 2 à 6 : non commencées. Aucun export APK/AAB/IPA n'existe à ce stade.

### Résultats de vérification (sandbox sans GPU, 2026-12-18)

- `ctest` : **10 tests sur 10 verts**, dont un test de rendu réel via SwiftShader (Vulkan logiciel) avec contrôle de contraste du PNG.
- `hello_cube --headless` : capture 640×360 **produite et vérifiée visuellement** (cube orange, sol, ciel sombre, éclairage soleil).
- Sans Vulkan : SKIP explicite du test de rendu, échec propre de `hello_cube` (aucun crash).

### Compiler

```bash
./scripts/setup_deps.sh                # dépendances épinglées (sha256)
./scripts/build_filament.sh            # Filament (Vulkan seul, sans dépendance système)
./scripts/build_vulkan_swiftshader.sh  # rendu logiciel pour les tests
cmake -G Ninja -B build && cmake --build build --parallel 2
ctest --test-dir build --output-on-failure
```

Machine avec écran : `./scripts/build_filament.sh --desktop` puis lancez `hello_cube` **sans** `--headless` pour la fenêtre. Détails et prérequis : [`docs/build-desktop.md`](docs/build-desktop.md).

## Limitations connues

- Aucun build Android/iOS n'est encore produit (étapes 3 et 6) ; le build desktop et la CI sont mis en place à l'étape 1.
- Le mode fenêtré (`hello_cube` avec affichage) et le backend OpenGL ne sont pas vérifiables dans la sandbox (ni GPU, ni affichage, ni en-têtes GL) : ils passent par la CI et la machine de dev.
- Le dépôt ne contient aucun secret, certificat ou clé de signature (et n'en contiendra jamais).
- Payback 3 n'est qu'une référence de qualité visuelle : aucun code, asset, carte ou identité de ce jeu n'est copié.
