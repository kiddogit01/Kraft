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
- **Kraft Studio Android — première tranche d'éditeur** : le code permet de créer/ouvrir plusieurs projets locaux, d'ajouter cube/plan/sphère, d'éditer nom, couleur et transformations, de dupliquer/supprimer des objets, de sauvegarder la scène versionnée et de lancer un aperçu avec `Spin`. Cette version Android n'a pas encore été compilée ni testée sur appareil dans cette tranche de travail. Voir [`docs/android-editor-mvp.md`](docs/android-editor-mvp.md) pour le périmètre exact.
- **Moteur C++ — scène et physique de base** : `engine/scene` lit/écrit le JSON v1 commun à l'éditeur Kotlin; `engine/physics` simule les `RigidBody`/`BoxCollider` avec collisions AABB. Le mode Play contient un pont JNI qui transmet la scène au runtime natif, mais l'APK n'a pas été compilée pour vérifier cette liaison. Voir [`docs/engine-scene-model.md`](docs/engine-scene-model.md) et [`docs/engine-physics.md`](docs/engine-physics.md).
- **Ce n'est pas encore un moteur de jeu complet** : scripts, contrôles joueur, physique avancée, audio, import d'assets et export d'un jeu/APK autonome restent à faire. L'éditeur et le renderer mobile restent Kotlin/Filament; la source de vérité native, le pipeline d'assets et le runtime exporté sont encore à construire. AAB de production et IPA non fournis.

### Résultats de vérification (sandbox sans GPU, 2026-12-18)

- `ctest` : **10 tests sur 10 verts**, dont un test de rendu réel via SwiftShader (Vulkan logiciel) avec contrôle de contraste du PNG.
- `hello_cube --headless` : capture 640×360 **produite et vérifiée visuellement** (cube orange, sol, ciel sombre, éclairage soleil).
- Sans Vulkan : SKIP explicite du test de rendu, échec propre de `hello_cube` (aucun crash).
- **Nouvelle vérification du runtime natif** : build CMake isolé avec `KRAFT_BUILD_RENDERER=OFF`, puis CTest **2/2 réussis** (scène et physique; GNU C++ 12.2, CMake 4.5.1). Cela valide ces modules, pas l'APK ni JNI.

### Compiler

```bash
./scripts/setup_deps.sh                # dépendances épinglées (sha256)
./scripts/build_filament.sh            # Filament (Vulkan seul, sans dépendance système)
./scripts/build_vulkan_swiftshader.sh  # rendu logiciel pour les tests
cmake -G Ninja -B build && cmake --build build --parallel 2
ctest --test-dir build --output-on-failure
```

Machine avec écran : `./scripts/build_filament.sh --desktop` puis lancez `hello_cube` **sans** `--headless` pour la fenêtre. Détails : [`docs/build-desktop.md`](docs/build-desktop.md).

### Kraft Studio Android (prototype d'éditeur)

La version de travail `0.2.0` cible arm64 / Android 7.0+ et combine une interface Compose, un éditeur de scène tactile et Filament Android 1.75.1 (le renderer desktop reste en 1.82.0). Toolchain : JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1, AGP 8.6.1 et Gradle 8.8 :

```bash
./scripts/setup_deps.sh --scene-only
cd android && gradle --no-daemon :app:assembleDebug
```

La scène est générée depuis le projet et enregistrée en JSON versionné dans l'espace privé de l'application. L'APK debug sert à installer/tester **l'éditeur de scènes**, mais ne compile pas encore un jeu autonome et n'est pas signée pour Google Play. Périmètre et prochaines étapes : [`docs/android-editor-mvp.md`](docs/android-editor-mvp.md) et [`docs/android-apk.md`](docs/android-apk.md).

## Limitations connues

- L'APK Android de préversion utilise l'API Kotlin de Filament ; `engine/render` C++ n'est pas encore raccordé par JNI. L'exécution physique et les performances sur le OnePlus 12R restent à valider.
- Aucun build iOS/IPA ni AAB de production n'est fourni.
- Le mode fenêtré OpenGL passe en CI sous Xvfb/llvmpipe ; cela ne remplace pas un essai sur un écran et un GPU physiques.
- Le dépôt ne contient aucun secret, certificat ou clé de signature (et n'en contiendra jamais).
- Payback 3 n'est qu'une référence de qualité visuelle : aucun code, asset, carte ou identité de ce jeu n'est copié.
