# Kraft Studio Android — construire et récupérer l'APK

Le module [`android/`](../android) produit une application d'édition de scènes 3D pour Android 7.0+ (`arm64-v8a`, `minSdk 24`). Version actuelle : `0.4.1`; l'APK debug s'installe manuellement et n'est pas signée pour Google Play.

## Construire localement

Prérequis : JDK 17, Android SDK Platform 35, NDK `27.2.12479018`, CMake `3.22.1`, Android Gradle Plugin `8.6.1` et Gradle `8.8`.

```bash
# depuis la racine du dépôt (le wrapper Gradle 8.8 est versionné)
./scripts/setup_deps.sh --scene-only
./gradlew --no-daemon -p android :app:assembleDebug
```

APK produite : `android/app/build/outputs/apk/debug/app-debug.apk`.

## Récupérer l'APK de GitHub Actions

Le workflow **Android APK** s'exécute sur push vers `main` ou `arena/**`, sur pull request et via lancement manuel. Le job **Build Kraft Studio Android editor (arm64-v8a)** exécute d'abord les **tests JVM** (`:app:testDebugUnitTest` — document, stockage, GLB, migration v1→v2, autosave, récupération après crash, navigation accueil/éditeur), compile ensuite l'APK, contrôle le paquet `com.kraft.mobile`, l'ABI `arm64-v8a` et `libkraft_runtime.so`, puis dépose l'artefact `Kraft-Android-arm64-v0.4.1-debug` dans l'exécution du workflow.

Le job distinct **Attach editor APK to GitHub Release** est volontairement ignoré pour les builds ordinaires. Il ne s'exécute que si le workflow est lancé manuellement en indiquant le tag d'une release GitHub existante. Un statut « This job was skipped » sur ce job n'indique donc pas que la compilation APK a été ignorée; vérifier le statut du job **Build Kraft Studio Android editor** et l'artefact de l'exécution.

## Portée et validation

Cette APK fournit l'éditeur Kraft Studio et son runtime mobile; elle ne génère pas encore un jeu autonome exportable. `setup_deps.sh --scene-only` récupère nlohmann/json et Lua 5.4.9, nécessaires au build C++/JNI. Le workflow exécute les tests JVM avant la compilation et publie l'artefact `Kraft-Android-arm64-v0.4.1-debug`; un APK 0.3.0 a déjà été publié en release le 2026-12-20. Les tests CMake natifs ne remplacent pas un build Gradle/NDK ni un essai sur téléphone. L'import 3D prend actuellement en charge les fichiers GLB autonomes avec ressources intégrées; les autres limites sont listées dans [`android-editor.md`](android-editor.md).
