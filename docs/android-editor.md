# Kraft Studio — éditeur Android et moteur Kraft

Kraft Studio est l'éditeur mobile du moteur Kraft. L'objectif est de construire un outil de production de jeux : l'application actuelle possède déjà un vrai document projet, une scène rendue par Filament, un runtime de physique C++ accessible depuis Play et un importeur GLB. Les fonctions ci-dessous décrivent précisément ce qui est utilisable aujourd'hui, sans confondre l'éditeur avec un exporteur de jeux.

## Fonctions présentes

- **Fenêtre de travail** : barre d'état masquée pendant l'édition; la barre système de navigation reste visible. Le réglage **Rotation · Auto / Portrait / Paysage** est disponible dans la barre d'outils et mémorisé entre les lancements. Auto suit le capteur.
- **Démarrage** : une scène de départ avec sol et cube animé est créée pour un nouveau projet. Une ancienne scène `Mon jeu` vide est initialisée une seule fois afin que la première ouverture ne soit pas un écran vide.
- **Scène** : création de cubes, plans et sphères; hiérarchie, sélection, duplication, suppression, nom et transformations; sauvegarde locale en JSON versionné `kraft-project` v1.
- **Matériaux des primitives** : couleur de base, métallique et rugosité PBR sont éditables dans l'inspecteur. Ces contrôles ne modifient pas encore les matériaux des modèles importés.
- **Import 3D** : bouton `Importer GLB` pour sélectionner un fichier `.glb`; ses octets sont copiés dans le projet, ce qui évite une dépendance persistante à l'URI du fournisseur de fichiers. Les scènes et matériaux glTF embarqués sont conservés. Limites actuelles : GLB autonome, ressources intégrées, 128 Mio maximum par fichier et 256 Mio par projet; les `.gltf` à ressources externes ne sont pas pris en charge.
- **Animations glTF** : le premier clip d'un modèle importé est joué en boucle dans l'aperçu Play. Il n'y a pas encore de timeline, d'éditeur de courbes ni de sélecteur de clip.
- **Scripts Lua** : l'inspecteur peut attacher un script à un objet et afficher un éditeur multiligne monospace (sans surlignage syntaxique, complétion ni débogueur). Le texte est sauvegardé dans le composant `Script` du JSON. Le runtime natif appelle `on_start()` puis `on_update(dt)` et expose `kraft.translate`, `set_position`, `get_position`, `rotate`, `set_rotation`, `get_rotation`, `set_scale` et `get_scale`. Chaque script a un VM isolé, 512 Kio de mémoire et 50 000 instructions par appel; limite globale de 64 scripts. Les bibliothèques I/O, OS, package, debug et fonctions Lua de capture d'erreurs ne sont pas chargées. Détails et exemple : [`lua-scripting.md`](lua-scripting.md).
- **Exécution** : le comportement `Spin`, `RigidBody` / `BoxCollider` et les scripts peuvent être configurés. Play envoie le projet au runtime natif C++ par JNI; la physique demeure une résolution AABB élémentaire.
- **Rendu** : Filament Android 1.75.1 affiche les primitives et les GLB importés; glisser orbite la caméra et pincer zoome.

## Construire l'APK

Prérequis : JDK 17, Android SDK Platform 35, NDK 27.2.12479018, CMake 3.22.1, AGP 8.6.1 et Gradle 8.8.

```bash
# depuis la racine du dépôt
./scripts/setup_deps.sh --scene-only
cd android
gradle --no-daemon :app:assembleDebug
```

La sortie est `android/app/build/outputs/apk/debug/app-debug.apk`. Le workflow GitHub Actions vérifie le paquet `com.kraft.mobile`, l'ABI `arm64-v8a` et la présence de `libkraft_runtime.so`, puis publie l'APK comme artefact de build.

## Développement restant

Les éléments suivants ne sont pas encore livrés et ne doivent pas être confondus avec les fonctions ci-dessus :

- scripting plus complet : événements d'entrée, collisions/actions, instanciation d'objets, plusieurs scènes et services du moteur;
- modélisation de maillages (édition de sommets, arêtes et faces), outils de sélection/gizmos et undo/redo;
- édition/création de shaders personnalisés; l'inspecteur PBR des primitives n'est pas un éditeur de code shader;
- retargeting, sélection de clips, timeline et contrôle des animations;
- matériaux des assets importés, formats glTF à ressources externes, gestionnaire d'assets avec import/export partageable;
- audio, caméra joueur, physique au-delà des AABB et outils de débogage;
- empaquetage du runtime et de ses ressources pour produire un jeu Android autonome exportable.

Le succès CI connu concerne l'ancienne version 0.2.0. Les changements 0.3.0 de l'éditeur Lua et de sa liaison JNI n'ont pas encore été compilés en APK dans cette révision; les tests CMake natifs ne valident pas Gradle, le NDK, l'interface Compose ni l'exécution sur téléphone.
