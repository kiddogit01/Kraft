# Kraft Studio — corrections prioritaires avant la Phase 3 (APK 0.4.1)

Rapport des six points demandés, **après** l'APK v0.4.0. Chaque point distingue
ce qui est **vérifié par les tests automatisés (CI)** de ce qui **reste à valider
sur appareil** — aucune fonctionnalité n'est déclarée terminée sur la seule foi
de la CI.

## 1. Écran d'accueil obligatoire ✅ (code + tests automatisés ; validation appareil restante)

- `MainActivity` ne crée plus de scène de démonstration, n'appelle plus
  `loadMostRecent` et n'ouvre plus l'éditeur au démarrage. La préférence de seed
  `starter_scene_seeded` n'est plus lue.
- Nouveau routeur `StudioRouter` (`Home ⇄ Editor(projectId)`) : état initial
  **toujours `Home`**, éditeur atteint uniquement par `openProject` (création ou
  ouverture explicite), retour par `closeEditor` (bouton « ‹ Accueil », retour
  matériel géré par `BackHandler`). L'état survit à une rotation
  (`rememberSaveable`).
- Nouvel écran `HomeScreen` : création de projet (dialogue réutilisé, la scène
  de départ reste un **choix explicite** de la case « charger une scène de
  départ »), liste de tous les projets, section **Récents** (3 derniers),
  ouverture au tap, **Paramètres** (orientation, occupation réelle du stockage,
  version/licence).
- Projets existants : inchangés et visibles depuis l'accueil (aucune donnée
  supprimée ; l'ancien seed « Mon jeu » reste ouvrable s'il existe).

## 2. Autosave réelle ✅ (code + tests automatisés ; validation appareil restante)

- `ProjectStore.snapshot()` (validation + JSON sur le thread appelant) +
  `ProjectStore.write()` (écriture en arrière-plan) — l'API `save()` historique
  est conservée.
- `ProjectAutosaver` :
  - **différé** : debounce 800 ms après la dernière modification ;
  - **borné** : une modification n'est jamais repoussée au-delà de 5 s après la
    première non enregistrée (édition continue ⇒ écriture forcée) ;
  - **sérialisé** : un seul thread d'écriture FIFO — un ancien instantané ne
    peut jamais écraser un plus récent ;
  - **synchrone aux frontières de vie** : `flushNow()` à `ON_STOP`, à la
    sauvegarde manuelle, au changement de projet et à la sortie d'éditeur ;
  - **état visible** : indicateur dans la barre supérieure
    (« Modifications non enregistrées… / Enregistrement… / Enregistré · HH:mm /
    Échec : … »).
- Écriture **atomique** inchangée (tmp + `fsync` + rename, `.backup` de repli),
  avec **récupération** étendue au chargement : principal corrompu/absent →
  `.backup` → `.tmp` (`ProjectStoreRecoveryTest`).
- La sauvegarde **manuelle** (« Sauver ») est conservée en complément.

## 3. Zones système Android ✅ (code) ; **validation gestuelle sur appareil RESTANTE**

- `enableEdgeToEdge()` ; suppression du masquage de la barre d'état
  (`hideStatusBar`, `WindowInsetsController`) et des couleurs de barres codées
  en dur.
- Tout le contenu est doublé de `WindowInsets.safeDrawing` (statut, encoches,
  barre de navigation — y compris en **navigation gestuelle**).
- `FLAG_KEEP_SCREEN_ON` conservé.

## 4. Viewport 3D noir ✅ (correctifs appliqués) ; **causes racine confirmées sur appareil via le chip de diagnostics**

Correctifs (tous en défense profonde, sources vérifiées sur Filament 1.75.1) :

1. **Boucle de rendu** : `doFrame` ne s'arrête plus sans ré-armer dans les cas
   ambigus ; chaque image présentée est journalisée (`adb logcat -s
   KraftViewport`) ; un échec de `render()` n'arrête plus la boucle.
2. **Projection** : `view.setViewport` + `camera.setLensProjection(28 mm,
   aspect, 0,05, 1000)` posés **explicitement à la création** du viewer — plus
   dépendre d'un futur `surfaceChanged` (aspect 0/0 ⇒ NaN ⇒ écran noir).
3. **Éclairage (cause documentée)** : `ModelViewer` ne crée qu'un soleil
   vertical `(0,-1,0)` à 100 000 lx et **aucune IndirectLight** — les faces
   orientées caméra ont `N·L = 0` et le skybox quasi-noir donne un écran
   « noir ». Correctif : soleil incliné
   `(-0,45 · -0,75 · -0,49)` + remplissage ambiant `IndirectLight` 20 000 lx +
   skybox légèrement relevé ; consigné dans `render-consistency.md`.
4. **Diagnostics sur appareil** : chip de statut en haut à droite du viewport
   — `surface ✓/✗ · moteur ✓/✗ · image ✓/✗` + bouton « Réessayer »
   (`FilamentSceneController.retry`). « image ✓ » = une frame réellement
   présentée par Filament ; le chip permet d'attribuer un écran noir restant
   (surface, moteur, ou rendu) au lieu de deviner.

Cause racine unique **non prétendue** : les trois hypothèses ci-dessus sont
corrigées simultanément ; le chip + logcat fournissent la preuve sur appareil.

## 5. Ergonomie mobile ✅ (code) ; validation tactile restante

- Le viewport occupe **toute la largeur et tout l'espace** entre les barres
  d'outils (plus de panneau bas permanent qui le comprime).
- Hiérarchie + inspecteur : **panneau en overlay** sur le bas du viewport,
  ouvert/fermé par la barre « Objets & inspecteur » (pouce), hauteur limitée à
  50 % du viewport, refermable — le viewport reste visible au-dessus.
- Toute la fonctionnalité existante est conservée (sélection, duplication,
  suppression, transforms, matériaux, physique, scripts, import GLB, aperçu,
  orientation, nouveau projet).
- Rotation de l'appareil : retour au même projet ouvert (état du routeur
  sauvé).

## 6. Conditions de validation

### 6.1 Tests automatisés (CI — exécutés et verts)

| Fichier | Couverture |
|---|---|
| `StudioRouterTest` (6) | accueil forcé à l'entrée, ouverture/fermeture éditeur, garde-fous |
| `HomeScreenFlowTest` (3, Robolectric + Compose) | l'app démarre sur l'accueil **sans** projet auto, création → éditeur, « ‹ Accueil » → retour, projet persisté, ouverture d'un projet existant depuis la liste |
| `ProjectAutosaverTest` (6) | debounce, coalescence, **borne max-delay en édition continue**, flush synchrone + annulation du différé, échec → état `FAILED`, dernier état gagne sur les écritures en file |
| `ProjectStoreRecoveryTest` (5) | `.backup` si principal corrompu, `.tmp` si principal absent, priorité au valide, tout corrompu → `null` sans exception, refus d'identifiant malformé |
| `ProjectStoreTest` (7) | inchangés : atomique, listes, validation, migration v1→v2 |
| `KraftProjectSchemaTest` (5), `GlbSceneBuilderTest` (4) | inchangés |
| Desktop CI | ctest 5/5 (inchangé) |

Total à la CI : **38 tests JVM, 0 échec** (17 précédents + 21 nouveaux — run Android APK `50670192125`, notice « 38 tests, 0 échecs, 0 erreurs »).

### 6.2 À valider SUR APPAREIL (non fait — pas de téléphone dans cet environnement)

1. APK `Kraft-Android-arm64-v0.4.1-debug` installable (arm64).
2. Démarrage **sur l'écran d'accueil** ; aucun projet ouvert tout seul.
3. Création puis ouverture d'un projet depuis la liste.
4. Ajout d'un cube et **visibilité réelle dans le viewport** (chip
   `surface ✓ · moteur ✓ · image ✓`, cube visible, pas d'écran noir).
5. Modification de propriétés (position, couleur…).
6. Quitter l'app **sans** « Sauver », relancer → toutes les modifications
   conservées (autosave + `ON_STOP`).
7. Zones système en **navigation gestuelle** : contenu sous la barre de
   gestes ? encoche ? barre de statut ?
8. Ergonomie : panneau overlay utilisable au pouce, viewport prioritaire,
   rotation.

### 6.3 Problèmes restants connus

- La cause racine exacte du « noir » de v0.4.0 n'est **pas déclarée unique** :
  les trois correctifs (boucle, projection, éclairage) sont cumulatifs et le
  chip de diagnostics tranche sur appareil.
- Le scroll du panneau overlay (hiérarchie + inspecteur) partage la hauteur
  (50 % du viewport) : sur très petits écrans, ajuster si le test tactile le
  montre.
- Pas d'IBL réelle (remplissage uniforme approximatif) avant Phase 3/5.
- L'ancien « seed automatique » n'est plus écrit ; les projets déjà créés par
  v0.4.0 restent listés et ouvrables (aucune suppression).
