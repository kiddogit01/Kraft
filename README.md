# Kraft

Moteur 3D multiplateforme visant Android et iOS (cœur C++, rendu Filament, éditeur mobile Jetpack Compose). Projet en construction par étapes vérifiables.

## État actuel

- **Phase 1 — audit intégral, architecture et plan de développement : livrée le 2026-12-20.**
  Voir [`docs/phase-1-audit-architecture.md`](docs/phase-1-audit-architecture.md) : vérifications
  exécutées (builds et tests), rapport technique complet (fonctionne / partiel / absent / mal
  conçu / conserver / reconstruire), comparaison des architectures A (fork Godot) / B (moteur
  pur) / **C (hybride — retenue)**, décisions D1–D10 et plan de phases vérifiables.
  Aucune reconstruction destructive : les fondations existantes sont conservées.
- **Étape 0 — audit et proposition : terminée, choix confirmés le 2026-12-18 (révision 3).** Voir [`docs/etape-0-audit-et-proposition.md`](docs/etape-0-audit-et-proposition.md) : état du dépôt, environnement de build, cible matérielle (**OnePlus 12R / Snapdragon 8 Gen 2**), matrice des capacités de Filament (natives / à implémenter / non prouvées), niveaux de qualité et dégradation thermique, portier de validation du renderer, feuille de route.
- **Étape 1 — socle compilable : livrée et vérifiée le 2026-12-18.** Voir [`docs/build-desktop.md`](docs/build-desktop.md) pour les commandes détaillées et le détail des vérifications. Livré :
  - structure CMake (`engine/core`, `engine/render`, `samples/hello_cube`, `tests/`) ;
  - `engine/core` : journal, horloge, configuration, cycle de vie d'application ;
  - `engine/render` : wrapper Filament (scène cube + sol + deux soleils, rendu offscreen headless, capture PNG) ;
  - scripts de build reproductibles (`setup_deps`, `build_filament`, `build_vulkan_swiftshader`) ;
  - GoogleTest + CI GitHub Actions (Linux, GL/Vulkan, capture publiée en artefact).
- **Kraft Studio Android — éditeur de scène et runtime de jeu** : projets locaux, primitives 3D, transforms, aperçu Play, physique AABB via JNI, import de modèles GLB autonomes avec lecture du premier clip glTF, réglages PBR des primitives et éditeur Lua multilignes en police monospace. Les scripts sont liés aux objets, sauvegardés dans le JSON du projet et exécutés par le runtime natif en aperçu; l'API Lua actuelle contrôle position, rotation et échelle. L'application démarre sur un écran d'accueil (création/ouverture de projets explicites), utilise l'edge-to-edge avec insets système et propose Auto/Portrait/Paysage. **L'intégralité du code Android/JNI (y compris Lua) est compilée en CI et l'APK 0.4.1 est produit à chaque push** ; les tests JVM couvrent le document, le stockage, l'autosauvegarde, la récupération après crash et la navigation accueil/éditeur. Voir [`docs/android-editor.md`](docs/android-editor.md).
- **Moteur C++ — scène, physique, scripting et session de jeu** : `engine/scene` est la **source unique du schéma `kraft-project` v2** (lecture v1 acceptée, écriture v2, matériaux et composants inconnus préservés) commun à l'éditeur Kotlin; `engine/physics` simule les `RigidBody`/`BoxCollider` avec collisions AABB; `engine/scripting` embarque Lua 5.4.9, avec un VM isolé par script, plafond mémoire et budget d'instructions; `engine/play` expose la session de jeu (scène + physique + Lua) utilisée par le JNI et testée nativement, **avec des mises à jour de transformées adressées par ID d'objet**. Les tests natifs couvrent ces quatre modules. Le rendu et les animations des modèles importés restent dans la couche Android/Filament.
- **Fonctions moteur encore à construire** : modélisation de maillages, édition de shaders personnalisés, système d'entrée et cycle de vie de jeu complets, audio, physique avancée, pipeline de ressources exportable et génération d'un jeu autonome en APK/AAB. Ces capacités ne sont pas annoncées comme livrées tant qu'elles ne sont pas implémentées et testées.

### Résultats de vérification (sandbox sans GPU, 2026-12-20 — Phase 2)

- `ctest` : **4 tests sur 4 verts** (scène, physique, scripting, **session de jeu `engine/play`**),
  dont la migration v1→v2, la stabilité octet à octet des sauvegardes et les mises à jour
  de transformées adressées par ID.
- Tests JVM Android (`:app:testDebugUnitTest`, Robolectric) : schéma/migration du document,
  sauvegarde/restauration `ProjectStore`, GLB généré + validation d'import — exécutés en CI.
- Le build Gradle local reste impossible dans la sandbox (pas de JDK/SDK) : la compilation
  Kotlin/JNI et l'APK passent par GitHub Actions.

### Résultats de vérification (sandbox sans GPU, 2026-12-18)

- `ctest` : **10 tests sur 10 verts**, dont un test de rendu réel via SwiftShader (Vulkan logiciel) avec contrôle de contraste du PNG.
- `hello_cube --headless` : capture 640×360 **produite et vérifiée visuellement** (cube orange, sol, ciel sombre, éclairage soleil).
- Sans Vulkan : SKIP explicite du test de rendu, échec propre de `hello_cube` (aucun crash).
- **Vérification native actuelle** : build CMake isolé avec `KRAFT_BUILD_RENDERER=OFF`, puis CTest **3/3 réussis** (scène, physique et scripting Lua; GNU C++ 12.2, CMake 4.5.1). Cela valide ces modules, pas le collage Android/Kotlin/JNI ni l'APK.

### Compiler

```bash
./scripts/setup_deps.sh                # dépendances épinglées (sha256)
./scripts/build_filament.sh            # Filament (Vulkan seul, sans dépendance système)
./scripts/build_vulkan_swiftshader.sh  # rendu logiciel pour les tests
cmake -G Ninja -B build && cmake --build build --parallel 2
ctest --test-dir build --output-on-failure
```

Build sans Filament (scène + physique + scripting + session de jeu) :

```bash
./scripts/setup_deps.sh --scene-only
cmake -S . -B build-scene -DKRAFT_BUILD_RENDERER=OFF -DKRAFT_BUILD_SAMPLES=OFF -DKRAFT_BUILD_TESTS=ON
cmake --build build-scene --parallel 2 && ctest --test-dir build-scene --output-on-failure
```

Machine avec écran : `./scripts/build_filament.sh --desktop` puis lancez `hello_cube` **sans** `--headless` pour la fenêtre. Détails : [`docs/build-desktop.md`](docs/build-desktop.md).

### Kraft Studio Android

La version configurée `0.4.1` cible arm64 / Android 7.0+ et combine Jetpack Compose, **Filament 1.75.1 des deux côtés (Android Maven + renderer desktop C++, alignement documenté dans `docs/render-consistency.md`)**, la physique et le scripting C++ via JNI. Toolchain : JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1, AGP 8.6.1 et **Gradle 8.8 via le wrapper du dépôt** :

```bash
./scripts/setup_deps.sh --scene-only
./gradlew --no-daemon -p android :app:testDebugUnitTest   # tests JVM (document, stockage, GLB)
./gradlew --no-daemon -p android :app:assembleDebug       # APK
```

Les projets sont enregistrés en JSON versionné dans le stockage privé; les fichiers GLB sont copiés dans le dossier d'assets du projet. L'APK debug installe l'éditeur, mais ne génère pas encore un jeu autonome et n'est pas signée pour Google Play. Fonctionnalités et chantiers restants : [`docs/android-editor.md`](docs/android-editor.md) et [`docs/android-apk.md`](docs/android-apk.md).

## Limitations connues

- L'APK Android utilise l'API Kotlin de Filament ; le renderer `engine/render` C++ n'est pas encore raccordé par JNI. Le fonctionnement sur appareil réel et les performances sur le OnePlus 12R restent à valider.
- Aucun build iOS/IPA ni AAB de production n'est fourni.
- Le mode fenêtré OpenGL passe en CI sous Xvfb/llvmpipe ; cela ne remplace pas un essai sur un écran et un GPU physiques.
- Le dépôt ne contient aucun secret, certificat ou clé de signature (et n'en contiendra jamais).
- Payback 3 n'est qu'une référence de qualité visuelle : aucun code, asset, carte ou identité de ce jeu n'est copié.
