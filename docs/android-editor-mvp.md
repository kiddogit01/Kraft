# Kraft Studio — trajectoire vers un vrai moteur/éditeur

## Objectif demandé

Construire un outil généraliste de création de jeux 3D, dans l'esprit des éditeurs Unity/Godot, en gardant le moteur Kraft/C++ et Filament plutôt que de prétendre qu'un simple viewer est un créateur de jeux.

Un outil de cette ampleur ne peut pas être honnêtement livré en une seule APK. Le développement se fait par tranches vérifiables; chaque version doit dire exactement quelles opérations sont possibles et lesquelles ne le sont pas.

## Tranche mobile 0.2.0 — éditeur de scène

L'application Compose utilise Filament Android et le document local `kraft-project` v1. Une entité possède un nom et des composants sérialisés :

- `Transform` : position, rotation Euler en degrés et échelle ;
- `MeshRenderer` : primitive (`cube`, `plane`, `sphere`) et couleur ARGB ;
- `Spin` (facultatif) : rotation automatique en degrés par seconde dans l'aperçu Play ;
- `RigidBody` et `BoxCollider` (facultatifs) : composants physiques natifs de base, configurables dans l'inspecteur.

L'éditeur permet de créer/ouvrir des projets locaux, d'ajouter/sélectionner/dupliquer/supprimer des objets, d'éditer leurs champs, de sauvegarder et de prévisualiser les comportements `Spin`. La scène visible est générée depuis ces données en glTF/GLB, au lieu d'être une scène GLB fixe embarquée.

Les projets sont actuellement privés à l'application. Ils ne sont pas exportés vers un dossier choisi par l'utilisateur.

## Non livré dans cette tranche

Ce n'est pas encore un moteur capable de produire différents jeux autonomes. Un solveur physique natif AABB avec Rigidbody/BoxCollider et une liaison JNI depuis le mode Play sont maintenant présents dans le code; le build Android et le test sur téléphone restent à faire, donc cette liaison n'est pas encore validée. Le rendu Filament et les documents d'édition restent côté Kotlin. Il manque toujours les scripts, les actions joueur, l'audio, les animations, l'import d'assets, les gizmos tactiles et la compilation/export d'un jeu. Voir [`engine-scene-model.md`](engine-scene-model.md) et [`engine-physics.md`](engine-physics.md).

L'APK de Kraft Studio installe **l'éditeur prototype**. Elle ne transforme pas le projet édité en APK jouable autonome.

## Étapes suivantes et portes d'acceptation

1. **Stabiliser l'éditeur de scène** : tests round-trip du format v1, projets multiples, validations d'entrées, orientation/petit écran et sauvegardes robustes ; installation et essai manuel sur OnePlus 12R.
2. **Projets transportables** : import/export d'un fichier projet avec assets, versionnement/migrations du format et erreurs compréhensibles.
3. **Moteur natif partagé (en cours)** : la base C++ `engine/scene`, le format v1 commun, la physique AABB et une première liaison JNI du mode Play sont dans le code. Restent la compilation et la validation sur appareil, le raccordement du renderer et le remplacement progressif des modèles Kotlin par le runtime commun.
4. **Jeux interactifs (en cours)** : une première simulation physique AABB est présente en C++, mais reste à relier à l'éditeur/runtime. Restent le système d'entrée/action, la caméra joueur, les scripts/comportements extensibles, l'audio et un scénario jouable de bout en bout avec tests automatisés.
5. **Build de jeu** : séparer éditeur et runtime, empaqueter ressources et code, générer une APK autonome arm64, installer et lancer ce jeu exporté sur appareil réel.
6. **Outils avancés** : undo/redo, gizmos, import glTF, matériaux/lumières, diagnostics et optimisations mesurées.

Une étape n'est annoncée comme finie qu'après sa preuve dédiée. En particulier, « l'éditeur démarre », « le renderer s'affiche sur téléphone » et « un jeu créé peut être exporté en APK » sont trois critères différents.
