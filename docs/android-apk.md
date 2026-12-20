# Kraft Studio Android — construire et récupérer l'APK

Le module [`android/`](../android) produit une application d'édition de scènes 3D pour Android 7.0+ (`arm64-v8a`, `minSdk 24`). Version actuelle : `0.3.0`; l'APK debug s'installe manuellement et n'est pas signée pour Google Play.

## Construire localement

Prérequis : JDK 17, Android SDK Platform 35, NDK `27.2.12479018`, CMake `3.22.1`, Android Gradle Plugin `8.6.1` et Gradle `8.8`.

```bash
# depuis la racine du dépôt
./scripts/setup_deps.sh --scene-only
cd android
gradle --no-daemon :app:assembleDebug
```

APK produite : `android/app/build/outputs/apk/debug/app-debug.apk`.

## Récupérer l'APK de GitHub Actions

Le workflow **Android APK** s'exécute sur push vers `main` ou `arena/**`, sur pull request et via lancement manuel. Le job **Build Kraft Studio Android editor (arm64-v8a)** compile l'APK, contrôle le paquet `com.kraft.mobile`, l'ABI `arm64-v8a` et `libkraft_runtime.so`, puis dépose l'artefact `Kraft-Android-arm64-v0.3.0-debug` dans l'exécution du workflow.

Le job distinct **Attach editor APK to GitHub Release** est volontairement ignoré pour les builds ordinaires. Il ne s'exécute que si le workflow est lancé manuellement en indiquant le tag d'une release GitHub existante. Un statut « This job was skipped » sur ce job n'indique donc pas que la compilation APK a été ignorée; vérifier le statut du job **Build Kraft Studio Android editor** et l'artefact de l'exécution.

## Portée et validation

Cette APK fournit l'éditeur Kraft Studio et son runtime mobile; elle ne génère pas encore un jeu autonome exportable. `setup_deps.sh --scene-only` récupère maintenant nlohmann/json et Lua 5.4.9, nécessaires au build C++/JNI. Le workflow et ses noms d'artefacts ont été configurés pour 0.3.0, mais aucun APK 0.3.0 n'a encore été vérifié dans cette révision : le dernier succès CI connu est le run `50621728651` pour l'ancienne version 0.2.0. Les tests CMake natifs ne remplacent pas un build Gradle/NDK ni un essai sur téléphone. L'import 3D prend actuellement en charge les fichiers GLB autonomes avec ressources intégrées; les autres limites sont listées dans [`android-editor.md`](android-editor.md).
