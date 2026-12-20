# Kraft Studio Android — APK de l'éditeur en cours

Le module [`android/`](../android) construit une application **d'édition de scènes 3D** arm64-v8a pour Android 7.0+ (minSdk 24), dont OnePlus 12R. La version de travail est `0.2.0`; le build debug s'installe manuellement, mais n'est pas destiné au Play Store.

## Ce que l'éditeur sait faire dans cette tranche

- créer un projet vide ou un projet exemple et rouvrir les projets sauvegardés localement ;
- ajouter des cubes, plans et sphères, puis les sélectionner, dupliquer ou supprimer ;
- régler nom, couleur, position, rotation et échelle dans l'inspecteur ;
- ajouter un comportement `Spin` (rotation automatique) et le voir fonctionner dans l'aperçu Play ;
- ajouter/configurer `RigidBody` et `BoxCollider`; le mode Play contient maintenant une liaison JNI vers le solveur C++ (APK et fonctionnement sur appareil non vérifiés) ;
- sauvegarder le projet dans le stockage privé de l'application, au format JSON versionné `kraft-project` v1 ;
- construire la scène glTF binaire à partir du document de scène et la rendre avec Filament Android 1.75.1.

Le viewport peut orbiter et zoomer. Les projets ne sont pas encore exportables/partageables en dehors du stockage privé de l'application.

## Ce qui manque encore pour un véritable moteur/éditeur généraliste

Cette version **n'est pas Unity/Godot et ne permet pas encore de livrer un jeu complet**. Il manque notamment :

- validation de la liaison JNI ajoutée entre le mode Play Kotlin et les modules C++ (ni compilation APK ni essai sur appareil effectués) ;
- contrôles joueur, événements et système de scripts/comportements extensibles ;
- physique avancée (rotations des colliders, friction, contraintes/joints, CCD), audio, animations, caméra de jeu et gestion de ressources ;
- import d'assets, gestion de fichiers de projet portable, undo/redo et outils de sélection/gizmos ;
- compilation/export d'un jeu autonome en APK/AAB, signatures de publication et pipeline de ressources.

`Spin` et la physique Rigidbody/BoxCollider sont prévus dans le code du mode Play, mais la liaison JNI n'a pas été vérifiée sur Android. Aucun résultat ne confirme encore que cette APK simule la physique; les entrées et règles de jeu ne sont pas implémentées.

## Construire l'APK de l'éditeur

Prérequis : JDK 17, Android SDK Platform 35, NDK 27.2.12479018, CMake 3.22.1, AGP 8.6.1 et Gradle 8.8.

```bash
# depuis la racine du dépôt
./scripts/setup_deps.sh --scene-only
cd android
gradle --no-daemon :app:assembleDebug
```

Sortie locale : `android/app/build/outputs/apk/debug/app-debug.apk`. Le workflow GitHub Actions **Android APK** vérifie le nom de paquet `com.kraft.mobile` et l'ABI `arm64-v8a`, puis publie l'APK comme artefact `Kraft-Android-arm64-v0.2.0-debug` (rétention 30 jours). Un lancement manuel du workflow peut joindre le fichier à une release existante.

## Vérifications et limites de validation

Une CI verte prouve la compilation et le contrôle de paquet/ABI, pas le bon fonctionnement sur appareil. Aucun test physique de cette version de l'éditeur sur OnePlus 12R n'est déclaré tant qu'il n'a pas été installé et essayé par le porteur. La compilation ne prouve pas non plus qu'un jeu autonome peut être exporté : cette fonctionnalité n'existe pas encore.
