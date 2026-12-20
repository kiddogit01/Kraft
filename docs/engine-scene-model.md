# Modèle natif de projet et de scène

## Périmètre livré

`engine/scene` est la première couche C++ partagée pour les projets Kraft. Elle fournit une bibliothèque statique `kraft::scene` avec un `Project`, une `Scene` et des `SceneObject`. Les composants actuellement connus sont :

- `Transform` : position, rotation Euler en degrés et échelle ;
- `MeshRenderer` : primitive `cube`, `plane` ou `sphere`, couleur ARGB ;
- `Spin` facultatif : vitesse en degrés par seconde ;
- `RigidBody` facultatif : masse, gravité, état cinématique et vitesse ;
- `BoxCollider` facultatif : boîte locale, centre et mode déclencheur.

Le document `kraft-project` version 1 est lu et écrit avec le même schéma JSON que Kraft Studio Android. Le test de compatibilité charge un fichier de fixture conforme à la sortie Kotlin, y compris les couleurs `#AARRGGBB`, les primitives, `Spin` et un composant inconnu. Les composants inconnus sont ignorés à la lecture et ne sont pas conservés lorsqu'un projet est réécrit.

Les validations limitent une scène à 512 objets, contrôlent les ID alphanumériques sûrs, les noms UTF-8, les valeurs finies, l'échelle (0,01–100), `Spin` (±1440 degrés/s), les Rigidbody et les BoxCollider, ainsi que les doublons d'ID. Les fichiers de plus de 8 Mio sont refusés. La sauvegarde passe par un fichier temporaire et un recours par fichier de secours selon le système de fichiers.

## Construction et tests sans Filament

```bash
./scripts/setup_deps.sh --scene-only
cmake -S . -B build-scene \
  -DKRAFT_BUILD_RENDERER=OFF -DKRAFT_BUILD_SAMPLES=OFF -DKRAFT_BUILD_TESTS=ON
cmake --build build-scene --parallel 2
ctest --test-dir build-scene --output-on-failure
```

`KRAFT_BUILD_RENDERER=OFF` permet de compiler cette couche sans Filament, SDL, GoogleTest ni GPU. Les tests CTest couvrent les opérations de scène, les validations, le chargement d'un fixture Android, le round-trip, le remplacement d'un fichier existant et le rejet de documents invalides. Ils sont écrits avec des contrôles actifs aussi en configuration `Release`.

Vérification effectuée dans cette tranche : GNU C++ 12.2, CMake 4.5.1, construction réussie et **2 tests CTest sur 2 réussis** (scène et physique). Cela ne constitue pas une validation de l'APK Android ni du renderer.

## Limites à garder explicites

Cette couche est un modèle de scène limité, pas encore un ECS généraliste ni un moteur de jeu. `MeshRenderer` référence uniquement des primitives procédurales; `Spin` est le seul comportement intégré. Il n'y a pas encore de hiérarchie, système de scripts, actions d'entrée, caméra de jeu, physique avancée, audio, animation, import/export d'assets ou compilation de jeu autonome. Le solveur AABB de première tranche est décrit séparément dans [`engine-physics.md`](engine-physics.md).

L'éditeur Android continue de lire et modifier ses modèles Kotlin et de rendre avec Filament Kotlin. Un pont JNI a maintenant été ajouté au mode Play pour transmettre un instantané JSON v1 au runtime C++ et récupérer les positions physiques, mais ni la compilation Android ni le test sur téléphone n'ont été effectués. Il reste à valider cette liaison et à faire du modèle natif la source de vérité du runtime.
