# Kraft Studio — éditeur Android et moteur Kraft

Kraft Studio est l'éditeur mobile du moteur Kraft. L'objectif est de construire un outil de production de jeux : l'application actuelle possède déjà un vrai document projet, une scène rendue par Filament, un runtime de physique C++ accessible depuis Play et un importeur GLB. Les fonctions ci-dessous décrivent précisément ce qui est utilisable aujourd'hui, sans confondre l'éditeur avec un exporteur de jeux.

## Fonctions présentes

- **Fenêtre de travail** : mode **edge-to-edge** — l'application dessine derrière les barres système et tout le contenu est protégé par `WindowInsets.safeDrawing` (statut, encoches, barre de navigation, y compris en navigation gestuelle). La barre de statut n'est plus masquée. Le réglage **Rotation · Auto / Portrait / Paysage** est disponible dans les paramètres et la barre d'outils, mémorisé entre les lancements. Auto suit le capteur.
- **Démarrage (écran d'accueil obligatoire)** : l'application s'ouvre sur l'accueil — création d'un projet (la scène de départ sol + cube est un choix explicite), liste de tous les projets, section Récents, ouverture au tap, paramètres (orientation, stockage, version). L'éditeur n'est accessible qu'après une création ou une ouverture explicite ; **aucune scène de démonstration n'est ouverte automatiquement** (`StudioRouter`, testé par `StudioRouterTest` et `HomeScreenFlowTest`).
- **Sauvegarde automatique** : toute modification (objets, hiérarchie, transformations, matériaux, composants, scripts, paramètres) déclenche une écriture **différée** (debounce 800 ms, borne de 5 s en édition continue) sur un thread unique FIFO, avec **écriture atomique** (tmp + fsync + rename + `.backup`) et **récupération** du dernier état valide au chargement (principal → `.backup` → `.tmp`). État affiché dans la barre supérieure ; écriture synchrone à l'arrêt (`ON_STOP`) contre les fermetures inattendues ; la sauvegarde manuelle « Sauver » reste disponible.
- **Scène** : création de cubes, plans et sphères; hiérarchie, sélection, duplication, suppression, nom et transformations; sauvegarde locale en JSON versionné **`kraft-project` v2** (les documents v1 sont lus et migrés automatiquement, sans perte de matériaux ni de composants inconnus).
- **Matériaux des primitives** : couleur de base, métallique et rugosité PBR sont éditables dans l'inspecteur. Ces contrôles ne modifient pas encore les matériaux des modèles importés.
- **Import 3D** : bouton `Importer GLB` pour sélectionner un fichier `.glb`; ses octets sont copiés dans le projet, ce qui évite une dépendance persistante à l'URI du fournisseur de fichiers. Les scènes et matériaux glTF embarqués sont conservés. Limites actuelles : GLB autonome, ressources intégrées, 128 Mio maximum par fichier et 256 Mio par projet; les `.gltf` à ressources externes ne sont pas pris en charge.
- **Animations glTF** : le premier clip d'un modèle importé est joué en boucle dans l'aperçu Play. Il n'y a pas encore de timeline, d'éditeur de courbes ni de sélecteur de clip.
- **Scripts Lua** : l'inspecteur peut attacher un script à un objet et afficher un éditeur multiligne monospace (sans surlignage syntaxique, complétion ni débogueur). Le texte est sauvegardé dans le composant `Script` du JSON. Le runtime natif appelle `on_start()` puis `on_update(dt)` et expose `kraft.translate`, `set_position`, `get_position`, `rotate`, `set_rotation`, `get_rotation`, `set_scale` et `get_scale`. Chaque script a un VM isolé, 512 Kio de mémoire et 50 000 instructions par appel; limite globale de 64 scripts. Les bibliothèques I/O, OS, package, debug et fonctions Lua de capture d'erreurs ne sont pas chargées. Détails et exemple : [`lua-scripting.md`](lua-scripting.md).
- **Exécution** : le comportement `Spin`, `RigidBody` / `BoxCollider` et les scripts peuvent être configurés. Play envoie le projet à la session native `engine/play` (C++) par JNI; les transforms reviennent **adressées par ID d'objet**; la physique demeure une résolution AABB élémentaire.
- **Coordonnées** : les valeurs affichées dans l'inspecteur sont les coordonnées monde rendues (plus de normalisation `transformToUnitCube`); la caméra d'édition cible l'origine. Les modèles GLB importés restent normalisés à l'unité à l'import (convention documentée dans `render-consistency.md`).
- **Interface (mobile d'abord)** : le viewport 3D occupe toute la largeur et tout l'espace entre les barres ; la hiérarchie et l'inspecteur s'ouvrent en **panneau superposé refermable** en bas du viewport (barre « Objets & inspecteur »), sans monopoliser l'écran. Modules : `HomeScreen` (accueil), `StudioRouter` (navigation), `StudioShell` (état + orchestration), `StudioTheme`, `StudioWidgets`, `HierarchyPanel`, `ObjectInspector`, `ViewportOverlay`, `ProjectDialogs`, `ProjectAutosaver`.
- **Rendu** : Filament Android 1.75.1 affiche les primitives et les GLB importés; glisser orbite la caméra et pincer zoome. Un **chip de diagnostics** (surface/moteur/image + « Réessayer ») et des journaux `adb logcat -s KraftViewport` permettent d'attribuer un écran noir éventuel (voir `phase-2-corrections.md`). Éclairage : soleil incliné + remplissage ambiant (différence d'export documentée dans `render-consistency.md`).

## Construire l'APK et exécuter les tests

Prérequis : JDK 17, Android SDK Platform 35, NDK 27.2.12479018, CMake 3.22.1, AGP 8.6.1 (Gradle 8.8 fourni par le wrapper du dépôt).

```bash
# depuis la racine du dépôt
./scripts/setup_deps.sh --scene-only
./gradlew --no-daemon -p android :app:testDebugUnitTest   # tests JVM (Robolectric)
./gradlew --no-daemon -p android :app:assembleDebug
```

La sortie est `android/app/build/outputs/apk/debug/app-debug.apk`. Le workflow GitHub Actions exécute d'abord les tests JVM, vérifie ensuite le paquet `com.kraft.mobile`, l'ABI `arm64-v8a` et la présence de `libkraft_runtime.so`, puis publie l'APK comme artefact de build.

## Développement restant

Les éléments suivants ne sont pas encore livrés et ne doivent pas être confondus avec les fonctions ci-dessus :

- scripting plus complet : événements d'entrée, collisions/actions, instanciation d'objets, plusieurs scènes et services du moteur;
- modélisation de maillages (édition de sommets, arêtes et faces), outils de sélection/gizmos et undo/redo;
- édition/création de shaders personnalisés; l'inspecteur PBR des primitives n'est pas un éditeur de code shader;
- retargeting, sélection de clips, timeline et contrôle des animations;
- matériaux des assets importés, formats glTF à ressources externes, gestionnaire d'assets avec import/export partageable;
- audio, caméra joueur, physique au-delà des AABB et outils de débogage;
- empaquetage du runtime et de ses ressources pour produire un jeu Android autonome exportable.

L'intégralité du code Android/JNI (éditeur Lua compris) est compilée à chaque exécution de CI, et les tests JVM couvrent le document, le stockage et le GLB généré. Les tests CMake natifs couvrent `engine/scene`, `engine/physics`, `engine/scripting` et `engine/play`. Ce qui reste hors de toute preuve automatisée : l'exécution sur téléphone réel (validation par le porteur) et les performances.
