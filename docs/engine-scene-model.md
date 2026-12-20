# Modèle natif de projet et de scène

## Périmètre livré

`engine/scene` est la première couche C++ partagée pour les projets Kraft. Elle fournit une bibliothèque statique `kraft::scene` avec un `Project`, une `Scene` et des `SceneObject`. Les composants actuellement connus sont :

- `Transform` : position, rotation Euler en degrés et échelle ;
- `MeshRenderer` : primitive `cube`, `plane` ou `sphere`, couleur ARGB ;
- `Spin` facultatif : vitesse en degrés par seconde ;
- `RigidBody` facultatif : masse, gravité, état cinématique et vitesse ;
- `BoxCollider` facultatif : boîte locale, centre et mode déclencheur.

Le document est lu et écrit avec le même schéma JSON que Kraft Studio Android (corpus de
fixtures partagé, décision D9). Le test de compatibilité charge un fichier de fixture
conforme à la sortie Kotlin **v1**, y compris les couleurs `#AARRGGBB`, les primitives,
`Spin` et un composant inconnu — qui est désormais **conservé à la réécriture**.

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

Cette couche est un modèle de scène, pas encore un ECS généraliste. `MeshRenderer` référence
des primitives procédurales **ou** un asset GLB du projet ; `Spin` est le seul comportement
intégré. Il n'y a pas encore de hiérarchie parent/enfant, d'objets `Camera`/`Light`
(Phase 3), d'actions d'entrée, de caméra de jeu, de physique avancée, d'audio, d'animation
éditée, ni de compilation de jeu autonome (Phase 6). Le solveur AABB est décrit dans
[`engine-physics.md`](engine-physics.md).

Le mode Play transmet le document JSON (v1 ou v2) à la session native `engine/play` par
JNI ; les mises à jour de transformées remontent **par ID d'objet**
(`Object[]{ String[] ids, float[] }`), jamais par index de tableau. La compilation
Android et les tests JVM vérifient cette liaison en CI.
