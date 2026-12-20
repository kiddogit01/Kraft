# Runtime physique natif — première tranche

`engine/physics` fournit un système C++ déterministe minimal branché sur `engine/scene`. Il lit les composants `RigidBody` et `BoxCollider`, intègre les corps dynamiques par Euler semi-implicite et teste les boîtes alignées sur les axes (AABB).

## Comportement actuel

- gravité configurable (par défaut : −9,81 unités/s² sur Y) ;
- corps statiques sans `RigidBody`, corps dynamiques avec masse positive, corps cinématiques immobiles ;
- détection de chevauchement AABB et événements `CollisionEvent` ;
- résolution par correction de pénétration et impulsion normale, avec restitution configurable ;
- `BoxCollider.isTrigger` émet un événement sans corriger la position ni la vitesse ;
- delta d'une frame plafonné par défaut à 50 ms, 4 itérations du solveur, limite de 32 itérations.

Le système a une complexité quadratique dans le nombre de colliders (jusqu'à 512 objets par scène actuellement). Les tests couvrent chute, plafonnement du delta, contact avec un sol statique, trigger, collision de deux corps égaux et validation de la configuration.

## Compilation et vérification

Le système est inclus dans la configuration native sans Filament :

```bash
./scripts/setup_deps.sh --scene-only
cmake -S . -B build-scene \
  -DKRAFT_BUILD_RENDERER=OFF -DKRAFT_BUILD_SAMPLES=OFF -DKRAFT_BUILD_TESTS=ON
cmake --build build-scene --parallel 2
ctest --test-dir build-scene --output-on-failure
```

Cette tranche a été compilée avec GCC 12.2/CMake 4.5.1, et les 2 exécutables de tests CTest sont passés. La CI a également un job séparé `scene-model` pour ce build sans Filament.

## Limites importantes

Ce n'est **pas** un moteur physique général : les rotations ne modifient pas les boîtes, aucun mesh collider, CCD, friction, contraintes/joints, sommeil, véhicule ou simulation de ragdoll n'est fourni. Il n'existe pas encore de callbacks de script sur collision ni d'éditeur de règles de jeu.

L'éditeur Android sait enregistrer les composants `RigidBody` et `BoxCollider`. Le contrôleur Play contient maintenant un pont JNI qui crée une session native à partir du JSON v1, appelle ce solveur par frame et applique les positions retournées au viewport Filament Kotlin. **Cette intégration n'a pas encore été compilée ni essayée sur appareil** : elle ne doit pas être considérée comme validée. Le rendu reste Kotlin/Filament et aucun APK de jeu autonome n'est produit.
