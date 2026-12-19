# APK Android — aperçu Kraft

Le module [`android/`](../android) produit un APK **arm64-v8a** installable sur Android 7.0+ (dont le OnePlus 12R). L'écran présente la scène de démo cube orange + sol, rendue par Filament, avec orbite tactile.

## Construire

Prérequis : JDK 17, Android SDK Platform 35, AGP 8.6.1 et Gradle 8.8.

```bash
python3 scripts/make_android_demo_glb.py  # régénère la scène glTF binaire embarquée
cd android
gradle --no-daemon :app:assembleDebug
```

APK : `android/app/build/outputs/apk/debug/app-debug.apk`. La CI construit l'APK et le publie comme artefact téléchargeable **Kraft-Android-arm64-v0.1.1-debug**. Il est signé avec la clé de débogage Gradle : installable pour test manuel, **pas pour publication Play Store**.

## Portée exacte de cette première APK

- L'aperçu Kotlin utilise les bibliothèques Android Filament 1.75.1 (`filament-android`, `gltfio-android`, `filament-utils-android`) et la scène glTF Kraft générée localement.
- Le renderer C++ desktop reste sur Filament 1.82.0. L'APK mobile est un premier chemin installable, pas encore l'intégration du moteur natif : **il n'appelle pas `engine/render` C++ via JNI**.
- La compilation CI ne prouve pas encore l'exécution physique : installation, rendu réel, performances et comportement thermique sur le OnePlus 12R restent à vérifier.
- C'est un APK debug pour installation manuelle, pas un AAB de production. Aucune clé privée de signature n'est stockée dans le dépôt.
