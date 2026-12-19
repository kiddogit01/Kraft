# APK Android — aperçu Kraft

Le module [`android/`](../android) produit un APK **arm64-v8a** installable sur les téléphones Android 7.0+ (dont le OnePlus 12R). L'écran affiche la scène de démo cube orange + sol, rendue par Filament, avec orbite tactile.

## Construire

Prérequis : JDK 21, Android SDK Platform 37, AGP 9.5.1 et Gradle 9.8.2 (alignés sur Filament 1.82).

```bash
python3 scripts/make_android_demo_glb.py  # régénère la scène glTF binaire embarquée
cd android
gradle --no-daemon :app:assembleDebug
```

APK : `android/app/build/outputs/apk/debug/app-debug.apk`. La CI GitHub construit cet APK et le publie comme artefact téléchargeable **Kraft-Android-arm64-v0.1.1-debug**. Il est signé avec la clé de débogage Gradle : utilisable pour installation/test manuel, **pas pour publication Play Store**.

## Portée exacte de cette première APK

- Le rendu mobile utilise les bibliothèques Filament Android officielles (`filament-android`, `gltfio-android`, `filament-utils-android`) et la scène Kraft générée localement.
- Cette app Kotlin constitue le premier chemin Android installable. **Elle n'appelle pas encore `engine/render` C++ via JNI** et ne remplace donc pas l'intégration native prévue dans la feuille de route.
- L'APK peut être compilé par CI, mais cela ne prouve pas son exécution sur un appareil physique : l'installation, le lancement, les performances et le comportement thermique sur le OnePlus 12R restent à vérifier.
- Ce n'est pas un AAB de production : aucune clé privée de signature n'est stockée dans le dépôt.
