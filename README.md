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
- **Aperçu Android** : première app installable dans [`android/`](android), scène Filament cube + sol, build CI en APK arm64. C'est un prototype Kotlin avec Filament Android : le pont vers `engine/render` C++ via JNI reste à faire.
- Étapes 2 à 6 : le moteur natif mobile, l'éditeur Compose, les scènes/ressources et iOS ne sont pas livrés. Aucun AAB de production ni IPA n'existe.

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

Machine avec écran : `./scripts/build_filament.sh --desktop` puis lancez `hello_cube` **sans** `--headless` pour la fenêtre. Détails : [`docs/build-desktop.md`](docs/build-desktop.md).

### APK Android (préversion)

L'aperçu Android arm64 (Filament Android 1.75.1; le renderer desktop reste en 1.82.0) se construit avec JDK 17, Android SDK 35, AGP 8.6.1 et Gradle 8.8 :

```bash
python3 scripts/make_android_demo_glb.py
cd android && gradle --no-daemon :app:assembleDebug
```

L'APK de débogage est signé pour l'installation manuelle (pas pour Google Play). Portée et limites : [`docs/android-apk.md`](docs/android-apk.md). La CI publie le fichier comme artefact téléchargeable.

## Limitations connues

- L'APK Android de préversion utilise l'API Kotlin de Filament ; `engine/render` C++ n'est pas encore raccordé par JNI. L'exécution physique et les performances sur le OnePlus 12R restent à valider.
- Aucun build iOS/IPA ni AAB de production n'est fourni.
- Le mode fenêtré OpenGL passe en CI sous Xvfb/llvmpipe ; cela ne remplace pas un essai sur un écran et un GPU physiques.
- Le dépôt ne contient aucun secret, certificat ou clé de signature (et n'en contiendra jamais).
- Payback 3 n'est qu'une référence de qualité visuelle : aucun code, asset, carte ou identité de ce jeu n'est copié.
