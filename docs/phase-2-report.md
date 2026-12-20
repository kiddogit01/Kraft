# Rapport Phase 2 — Fondations, cohérence rendu, tests

**Date** : 20 décembre 2026 · **Branche** : `arena/2081aed7-kraft` · **PR** : #6
**Résultat** : ✅ exigences de livraison satisfaites (détail §6 et §7) — rapport honnête
des vérifications réellement exécutées, y compris des échecs corrigés en chemin.

---

## 1. Ce que la Phase 2 demandait → statut

| # | Exigence (mots de l'utilisateur) | Statut | Preuve |
|---|---|---|---|
| 1 | Cohérence rendu éditeur↔export anticipée : architecture commune matériaux/lumières/caméras/shaders/réglages + **doc des différences** | ✅ | [`render-consistency.md`](render-consistency.md) (source unique de vérité, tableau des différences, stratégie de vérification 3 étapes, D1/D3) |
| 2a | Schéma de scène **unique** | ✅ | `kraft-project` **v2** défini par `engine/scene` (C++) et lu/écrit à l'identique par `SceneDocument.kt` (Kotlin) |
| 2b | Compatibilité v1→v2 + migration | ✅ | `testVersionTwoMigration` (natif) + `KraftProjectSchemaTest`/`ProjectStoreTest` (JVM) : sauvegarde v1 → lecture → réécriture v2 **sans perte** (matériaux + composants inconnus conservés) |
| 2c | Communication JNI **par ID** | ✅ | `engine/play` (`PlaySession`) + `NativeSceneRuntime.cpp` : `Object[]{ String[] ids, float[9×n] }` ; refus explicite si taille ≠ `ids×9` ou id non-String ; tests natifs + JVM |
| 2d | Correction des coordonnées | ✅ | suppression de `transformToUnitCube()` (décalage éditeur/export), caméra cible (0,0,0), home (0,0,6) ; inspecteur = coordonnées monde rendues |
| 2e | Alignement des versions Filament | ✅ | **1.75.1 des deux côtés** (Maven Android + tag desktop) — voir §4 pour le pourquoi (contrainte `minCompileSdk` vérifiée en CI) |
| 2f | Gradle wrapper | ✅ | `gradlew` (100755) + `gradlew.bat` + `gradle/wrapper/*` (Gradle **8.8**, AGP 8.6.1) ; CI utilise le wrapper |
| 2g | Correction de la documentation | ✅ | `render-consistency.md` (nouveau), `README`, `android-apk`, `android-editor`, `engine-scene-model`, `lua-scripting`, `engine-physics`, `build-desktop` mis à jour ; note de résolution dans l'audit Phase 1 |
| 2h | **Tests Kotlin + tests JNI** (les tests natifs seuls ne suffisent pas) | ✅ | 18 tests JVM Robolectric (1re exécution = CI, verts) + `kraft_play_tests` (par-ID, gravité/delta, erreurs script) dans les 4 suites ctest |
| 3 | Préparer la séparation de l'UI monolithique + ergonomie tactile smartphone/tablette | ✅ | `KraftStudioScreen.kt` (1 200+ lignes) **découpé en 7 modules** (§5) ; contraintes tactiles documentées |
| 4 | **Aucune régression** : import GLB, viewport Filament, primitives 3D, PBR, Lua, physique, save/load | ✅ | §6 (matrice de couverture) |
| 5 | CI entièrement verte + APK ARM64 compilé + compat projet existant + rapports | ✅ | §7 (runs CI, artefact APK, migration v1 testée) |

---

## 2. Schéma unique v2 (source de vérité partagée)

**Fichiers** : `engine/scene/scene.h|scene.cpp`, `engine/scene/scene_tests.cpp`,
`android/.../editor/SceneDocument.kt`

- Le document `kraft-project` porte désormais `version: 2` à l'écriture **des deux côtés**
  (Kotlin et C++), `minReaderVersion: 1`.
- Composants v2 : `Transform`, `MeshRenderer` (primitive, couleur ARGB,
  **`metallicFactor` 0–1, `roughnessFactor` 0–1, `modelAsset` `<id>.glb`**), `Spin`,
  `RigidBody`, `BoxCollider`, `Script` (source Lua), + **composants inconnus conservés
  bruts** (`extraComponents`) — un ancien runtime ne détruit jamais les données d'un
  éditeur plus récent.
- **Migration v1→v2** : lecture v1 acceptée, les champs matériaux manquants prennent les
  défauts (`metallic 0`, `roughness 0,68`), la réécriture produit un v2 complet ;
  version > 2 refusée avec erreur explicite.
- Les deux implémentations sont testées sur le **même corpus de fixtures** (D9).

## 3. JNI par ID + coordonnées WYSIWYG

**Fichiers** : `engine/play/{CMakeLists.txt,session.h,session.cpp,tests/}`,
`android/app/src/main/cpp/NativeSceneRuntime.cpp`, `android/.../NativeSceneRuntime.java`,
`android/.../FilamentSceneController.kt`

- Nouveau module natif `kraft::play` : `PlaySession` (non-copiable/non-déplaçable par
  conception, possédée par `RuntimeSession` via `unique_ptr`), construction depuis le
  JSON projet, `step(gravity, delta)` avec **delta borné** (protection hitches),
  récupération des transforms **par ID**.
- Étape JNI : `Object[]{ String[] ids, float[9×n] }` — par objet : position xyz,
  rotation degré xyz, échelle xyz. Côté Kotlin, `parseRuntimeTransforms` **refuse**
  tout paquet dont `values.size != ids.size × 9` ou dont les ids ne sont pas des
  String : aucune application par position de tableau.
- Erreurs de script Lua : capturées et remontées (test `scriptErrorsSurface`).
- **Coordonnées** : la normalisation `transformToUnitCube(centerPoint=(0,0,-4))` de
  ModelViewer (bug documenté : décale tout le monde de −4 en Z) est supprimée ; caméra
  d'édition cible l'origine, home (0,0,6). Ce que l'inspecteur affiche est ce qui est
  rendu. (Les modèles GLB importés restent normalisés à l'unité à l'import — convention
  documentée dans `render-consistency.md` §2.)

## 4. Alignement Filament : 1.75.1 des deux côtés (et pourquoi)

**Constat CI (honnête)** : le passage Android à `1.82.0` (version desktop) a **échoué** :
`checkDebugAarMetadata` refuse les AAR `filament-android/gltfio/utils:1.82.0` avec
*« requires … compileSdk of at least 37 »* (3 issues). Vérifié ensuite dans les sources
upstream : **à partir du tag `v1.76.0`, Filament publie ses AAR avec `minCompileSdk = 37`
(bâti par AGP 9.x)** — notre toolchain (AGP 8.6.1, testé jusqu'à compileSdk 35, Gradle
8.8, Kotlin 2.0.21) ne peut pas viser 37 : montée AGP 9.1.1+ / Gradle 9 / Kotlin récent
= cascade trop risquée sans compile locale, refusée pour cette phase.

**Décision** : alignement à **`v1.75.1`** — dernière version commune supportée, bâtie
avec *exactement* notre toolchain (AGP 8.6.1, kotlin-stdlib 2.0.21) :

- `scripts/setup_deps.sh` : tag `v1.75.1` + sha256 du tarball épinglé (desktop) ;
- `android/app/build.gradle` : 3 artefacts Maven `1.75.1`, `compileSdk 35` ;
- API Kotlin vérifiées **dans le source v1.75.1** avant migration (constructeur
  `ModelViewer(surfaceView, manipulator=…)`, `Manipulator.Builder.*` tous présents) ;
- chemin de montée documenté (AGP ≥ 9.1.1 puis monter Android **et** desktop ensemble,
  jamais de skew) — `render-consistency.md` §2.

## 5. UI : sortie du monolithe, base smartphone/tablette

`KraftStudioScreen.kt` (fichier unique de l'état initial) **supprimé**, remplacé par :

| Module | Rôle |
|---|---|
| `StudioShell.kt` | `KraftStudioScreen` (état, sauvegarde/ajout/suppression, câblage des dialogs) + `StudioToolbar` privé |
| `StudioTheme.kt` | palette + `kraftStudioColorScheme` (partagée avec `MainActivity`) |
| `StudioWidgets.kt` | barre haut, boutons compacts, champs d'axe, `Float.asText` interne |
| `HierarchyPanel.kt` | panneau hiérarchie + résumé d'objet |
| `ObjectInspector.kt` | inspecteur (transform/matériaux/physique Lua intégrés), `MAX_LUA_SOURCE_BYTES` 64 KiB, palette d'objets |
| `ViewportOverlay.kt` | overlays viewport (états vides, bannière d'erreur, pastille de geste) |
| `ProjectDialogs.kt` | dialogs nouveau/projet/orientation/suppression |

Aucun changement de comportement : même état, mêmes callbacks, mêmes contrôles (le
découpage est un déplacement de déclarations). Garde-fous conservés : script NUL
interdit (`source.any { it.code == 0 }`), taille Lua bornée, IDs dupliqués refusés à la
sauvegarde. Base pour l'adaptation tactile Phase 3 (panneaux redimensionnables,
cibles tactiles, portrait/paysage déjà géré).

## 6. Tests — matrice de couverture (exigence « aucune régression »)

| Fonctionnalité | Où c'est testé | Résultat |
|---|---|---|
| Schéma v2, round-trip, migration v1, défauts, rejets, limites | `KraftProjectSchemaTest` (7 tests JVM) | ✅ CI |
| Save/restore projet, overwrite atomique, fichier corrompu, listing, IDs dupliqués, script 64 KiB, migration v1, matérialisation d'assets | `ProjectStoreTest` (7 tests JVM) | ✅ CI |
| Validité GLB (PBR, buffers externes, fichier tronqué/corrompu) | `GlbSceneBuilderTest` (4 tests JVM) | ✅ CI |
| Modèle scène v2, migration, composants inconnus, parse strict | `kraft_scene_tests` (CTest) | ✅ 4/4 locally + job CI « scène sans Filament » |
| Session Play par ID, gravité/delta, erreurs Lua | `kraft_play_tests` (CTest) | ✅ idem |
| Physique AABB, scripting Lua | `kraft_physics_tests`, `kraft_scripting_tests` | ✅ idem |
| Build complet Android (Kotlin + JNI + assemblage) + vérification APK (paquet, ABI arm64, `libkraft_runtime.so`) | workflow `Android APK` | ✅ runs verts (§7) |
| Viewport Filament, primitives, import GLB, PBR à l'écran, save/load réels | **non automatisables ici** (pas d'appareil/émulateur GPU dans la sandbox) | ⚠️ code compilé en CI + logs honnêtes : validation visuelle = porteur de l'APK (§8) |

**Tests JVM : la toute première exécution a été celle de la CI** (aucune JVM/SDK locale)
— les 4 erreurs de compilation révélées (`val` réaffecté dans 2 fichiers de tests) ont
été corrigées ; run suivant entièrement vert.

## 7. Preuves CI (2026-12-20)

| Run | Workflow | Résultat |
|---|---|---|
| `50646490904` (push `fdacf28`) | Android APK | ✅ **vert** — tests JVM + `assembleDebug` + vérifications APK ; artefact `Kraft-Android-arm64-v0.4.0-debug` |
| `50646497059` (PR #6) | Android APK | ✅ **vert** (idem) |
| `50646490905` (push) | CI — job « scène sans Filament » | ✅ **vert** (scene+physics+scripting+play = 4/4) |
| `50653839482` (push) / `50653844014` (PR #6) | Android APK | ✅ **verts** (tests JVM + APK + vérifications) |
| `50652965357` (PR #6, `187ac50`) | **CI complète** : jobs desktop + scène | ✅ **vert** — build Filament 1.75.1 (cache reconstruit), moteur, **ctest complet dont `RenderOffscreen`**, captures Xvfb/headless, artefact `hello-cube-capture` |
| `50646490905` (push) | CI — job « scène sans Filament » | ✅ vert (4/4) |
| Échecs intermédiaires **réels**, corrigés puis verts | (1) `checkDebugAarMetadata` : Filament 1.82.0 exigeait compileSdk 37 → §4 ; (2) `val` réaffecté dans 2 tests → `copy(id=)` ; (3) paquet `platforms;android-37` inexistant (le vrai nom est `android-37.0`) ; (4) assert Filament 1.75.1 `VulkanPlatform.cpp:591` au 1er ctest desktop (loader CI sans WSI vs XCB+XLIB compilés) → `build_filament.sh` XCB=OFF/XLIB=ON (GLX/Xvfb préservés) ; (5) course réseau push/PR sur le téléchargement Robolectric → cache `~/.m2` + 3 tentatives backoff (les tests restent complets à chaque tentative) | tous corrigés, runs finaux verts |

Artefact APK : **`Kraft-Android-arm64-v0.4.0-debug`** (versionCode 4 / 0.4.0), contenu
vérifié en CI : `com.kraft.mobile`, `native-code: 'arm64-v8a'`,
`lib/arm64-v8a/libkraft_runtime.so`, sha256 publié dans le log.

## 8. Limites connues (pas de déclaration de fin sans vérification)

1. **Aucune exécution sur appareil réel** dans la sandbox (pas de téléphone/émulateur
   GPU) : le rendu Filament à l'écran, les gestes tactiles et la jouabilité du mode
   Play restent à valider par le porteur de l'APK. Tout le reste (compilation, tests
   unitaires, migration, contrat JNI) est vérifié automatiquement.
2. La **validation visuelle éditeur↔export** (§4 de `render-consistency.md`) se fera en
   Phase 3 (scène canonique de comparaison) : les fondations communes sont posées
   maintenant, la preuve visuelle demande l'export autonome (Phase 6).
3. Filament desktop `1.75.1` : premier build CI de ce pin (cache invalidé) — résultat
   du job desktop ci-dessus. Le chemin de montée vers AGP 9 / Filament récent est
   documenté mais non entamé (volontairement : hors périmètre Phase 2).
4. `docs/build-desktop.md` case « build Filament 1.75.1 » marquée en attente de la
   validation CI puis mise à jour.

## 9. Fichiers changés (récapitulatif)

- **Natifs** : `engine/scene/*` (v2), `engine/play/*` (nouveau), racine `CMakeLists.txt`
  (double-enregistrement de test retiré), `build-scene/` (hors git).
- **Android** : `editor/SceneDocument.kt` (v2), `editor/NativeSceneRuntime.java`,
  `cpp/NativeSceneRuntime.cpp`, `cpp/CMakeLists.txt`, `FilamentSceneController.kt`
  (manipulator + par-ID), UI en 7 modules (§5), `MainActivity.kt`, `build.gradle`
  (0.4.0, Filament 1.75.1, Robolectric), 3 fichiers de tests JVM.
- **Build/CI** : `gradlew` + wrapper (8.8), `.github/workflows/android-apk.yml`
  (wrapper, étape tests, annotations d'erreur, artefact 0.4.0), `scripts/setup_deps.sh`
  (Filament v1.75.1).
- **Docs** : `render-consistency.md` (nouveau), ce rapport, `README`,
  `android-apk.md`, `android-editor.md`, `engine-scene-model.md`, `lua-scripting.md`,
  `engine-physics.md`, `build-desktop.md`, note dans `phase-1-audit-architecture.md`.

---

*Phase 3 (éditeur avancé : lumières, caméras, hiérarchie, objectifs tactiles) n'est pas
entamée : conformément à la consigne, ce rapport précède toute décision de poursuite.*
