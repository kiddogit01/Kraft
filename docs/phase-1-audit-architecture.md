# Phase 1 — Audit intégral, comparaison des architectures et plan de développement

> Date : 2026-12-20 · Branche : `arena/2081aed7-kraft` (base `a20396f` = `main`)
> Périmètre : **audit uniquement** — aucune reconstruction effectuée à ce stade.
> Méthode : lecture intégrale du dépôt (~8 000 lignes hors dépendances), exécution réelle
> des builds et tests disponibles dans la sandbox, vérification de la CI et des releases
> GitHub, recherche technique externe (licences et état des projets concurrents).

---

## 0. Résumé exécutif — verdict

**Le dépôt contient des fondations techniquement valables. Aucune destruction n'est justifiée.**

Kraft Studio n'est pas une maquette : c'est un noyau réel mais partiel — format de projet
versionné, persistance atomique, runtime C++ (scène, physique AABB, Lua sandbox) branché
par JNI, viewport Filament, import GLB, CI qui produit un APK arm64 installable
(release `v0.3.0` publiée le 2026-12-20). Environ 40 % du cahier des charges de l'éditeur
existe sous forme fonctionnelle ; les 60 % restants (hiérarchie, gizmos, lumières, caméras,
audio, entrées, export de jeu, outils avancés) sont absents — et **honnêtement documentés
comme absents**, ce qui est un atout, pas un défaut.

Décision d'architecture : **option C — hybride confirmée** (moteur personnalisé sur
bibliothèques spécialisées : Filament + Lua + Jolt à terme + éditeur Compose), avec
restructuration ciblée aux points faibles identifiés §4. Le fork de Godot (option A) est
rejeté pour des raisons de périmètre, d'identité du projet et de contrôle (détail §6).

---

## 1. Vérifications réellement exécutées (preuves)

| Vérification | Résultat | Quand |
|---|---|---|
| `./scripts/setup_deps.sh --scene-only` (json + lua, sha256) | **OK** — dépendances épinglées vérifiées | 2026-12-20 |
| `cmake -G Ninja -DKRAFT_BUILD_RENDERER=OFF` + build | **OK** — 45 cibles, 0 erreur (g++ 12.2, CMake 4.5.1) | 2026-12-20 |
| `ctest --test-dir build-scene` | **3/3 verts** (scène, physique, scripting Lua) | 2026-12-20 |
| CI `Android APK` sur `main` (run `50635359694`, après merge PR #5) | **success** — APK 0.3.0 compilé avec le JNI Lua | 2026-12-20 |
| CI `Android APK` workflow_dispatch (run `50635664861`) | **success** — artefact + release | 2026-12-20 |
| CI `Linux` sur `main` (run `50635359707`) | scène-model **success** ; job renderer en cours au moment de l'audit | 2026-12-20 |
| Release GitHub `v0.3.0` | **publiée** avec `Kraft-Studio-v0.3.0-arm64-debug.apk` | 2026-12-20 14:11 UTC |
| Historique git | branche locale basée sur `main` (`a20396f`) ; 5 PR fusionnées | — |

**Non vérifiable dans la sandbox** (honnêteté) : build Gradle local (pas de JDK/SDK/NDK),
exécution sur appareil Android (aucun device), rendu réel sans GPU. Le build APK prouvé
ici passe par GitHub Actions ; l'usage réel sur OnePlus 12R reste à valider par le porteur.

**Découverte importante — décalage documentaire** : `README.md`, `docs/android-editor.md`
et `docs/android-apk.md` affirment que « les sources Android/JNI du scripting ne sont pas
encore compilées dans cette révision » et que « le dernier succès CI connu concerne 0.2.0 ».
**C'est faux depuis le merge de la PR #5** : le run `50635359694` a compilé avec succès
l'intégralité du code 0.3.0 (JNI Lua compris) et l'APK `v0.3.0` est publié. La doc doit
être corrigée (voir §8, Phase 2).

---

## 2. Cartographie du dépôt

| Module | Rôle | Lignes (approx.) | État |
|---|---|---|---|
| `engine/core` | journal, horloge, config, cycle de vie | 400 | Fonctionnel ; **non utilisé par l'app Android** |
| `engine/scene` | modèle `kraft-project` v1 C++, validation, JSON | 630 + 280 tests | Fonctionnel, testé |
| `engine/physics` | solveur AABB, événements de collision | 185 + 155 tests | Fonctionnel, testé, limité (documenté) |
| `engine/scripting` | Lua 5.4.9, VM isolée/budgetisé | 395 + 170 tests | Fonctionnel, testé, API minimale |
| `engine/render` | wrapper Filament C++, `hello_cube`, capture PNG | 550 + tests | Fonctionnel en desktop/CI ; **désynchronisé du rendu Android** |
| `android/…/editor` | document projet Kotlin, store atomique, GLB, JNI | 900 | Fonctionnel |
| `android/…/FilamentSceneController` | viewport, boucle Choreographer, session native | 480 | Fonctionnel |
| `android/…/KraftStudioScreen` + `PhysicsInspector` | UI éditeur (Compose) | 935 | Fonctionnel mais monolithique |
| `android/app/src/main/cpp` | pont JNI `kraft_runtime` | 170 | Compilé en CI ; **non testé unitairement** |
| `scripts/` | deps épinglées sha256, build Filament/SwiftShader | 400 | Fonctionnel |
| `.github/workflows` | CI Linux complète + APK arm64 | 280 | Fonctionnel |
| `docs/` | 8 documents d'état et de build | — | Honnêtes mais **partiellement en décalage** (§1) |

Aucun wrapper Gradle (`gradle` 8.8 doit être installé à la main) · aucun test Kotlin/JNI ·
aucun secret ou certificat dans le dépôt (`.gitignore` le garantit).

---

## 3. Rapport technique — les 8 catégories demandées

### 3.1 Ce qui fonctionne réellement (prouvé)

1. **Format de projet `kraft-project` v1** : JSON versionné, validé des deux côtés
   (Kotlin et C++), round-trip testé, fixture de compatibilité Android chargée en C++.
2. **Persistance** : écriture atomique (temp + backup + fallback), limites (512 objets,
   8 Mio JSON, 128 Mio/GLB, 256 Mio/projet, 64 scripts), autosauvegarde à l'arrêt
   (`ON_STOP`), reprise du projet le plus récent au démarrage.
3. **Runtime natif C++ via JNI** : `create/step/consumeScriptErrors/destroy`, physique
   AABB intégrée, scripts Lua démarrés/mis à jour avec budget d'instructions et mémoire,
   diagnostics remontés à l'UI. Session isolée par preview.
4. **Scripting Lua réel** : exécuté par le runtime (pas décoratif), VM par objet,
   bibliothèques dangereuses retirées, script en erreur désactivé sans tuer les autres.
5. **Viewport Filament** : boucle Choreographer, orbite/pinch (ModelViewer), gestion de
   vie propre (attach/detach/resume/pause), skybox, FXAA, post-processing.
6. **Import GLB autonome** : validation d'en-tête glTF 2.0, refus des ressources
   externes, copie dans le stockage projet, chargement Filament avec vérification des
   URI manquantes, normalisation d'échelle, premier clip d'animation joué en preview.
7. **Primitives + matériaux PBR** : cube/plan/sphère générés en glTF procédural
   (`GlbSceneBuilder`), couleur/métallique/rugosité éditables.
8. **Chaîne de build** : deps épinglées sha256, CI Linux (build Filament + SwiftShader +
   ctest + captures vérifiées), CI APK avec contrôle package/ABI/lib native, releases
   GitHub. **Un APK arm64 réel existe et est téléchargeable (`v0.3.0`).**

### 3.2 Ce qui fonctionne partiellement

1. **Mode Play** : la physique et les scripts pilotent bien les transforms via JNI, mais
   le couplage se fait **par index d'objet** (9 flottants/objet, ordre du JSON) — fragile.
   Aucune entrée joueur, aucune caméra de jeu, aucun callback de collision vers Lua.
2. **Hiérarchie** : liste **plate** de cartes horizontales (`LazyRow`) — pas un arbre.
   Aucun groupement, parent/enfant, masquage ou verrouillage.
3. **Animations** : premier clip en boucle uniquement — pas de timeline, sélecteur, retargeting.
4. **Matériaux des modèles importés** : non éditables (les contrôles PBR ne s'appliquent
   qu'aux primitives).
5. **Coordonnées d'édition** : `transformToUnitCube()` normalise la scène de primitives —
   les valeurs saisies dans l'inspecteur ne correspondent pas à l'échelle affichée, et la
   gravité (9,81 u/s²) s'applique dans l'espace non normalisé. Bug de cohérence latent.
6. **Documentation** : fidèle sur les limites, mais **en décalage sur l'état CI/APK** (§1).
7. **`engine/core` et `engine/render` C++** : existants et testés, mais **bypassés par
   l'application Android** qui utilise l'API Kotlin de Filament (1.75.1) directement.

### 3.3 Ce qui ne fonctionne pas (ou n'existe pas)

Absents du produit aujourd'hui — **aucun bouton factice n'existe, ce qui est conforme aux
règles du projet** ; ces fonctions sont simplement non implémentées :

- Export d'un jeu utilisateur : **APK / AAB / IPA, gestionnaire de builds, signature,
  iOS distant** — rien (seul l'APK de l'éditeur lui-même est compilé, en CI).
- Sélection d'objet dans le viewport, gizmos de translation/rotation/échelle, grille,
  snap, vues orthogonales, focalisation, sélection multiple, **undo/redo**.
- Objets **Camera** et **Light** dans la scène (le modèle de scène n'a ni composant
  caméra ni composant lumière — l'éclairage vient des défauts de ModelViewer).
- Audio, système d'entrée, terrain, particules, éditeur de shaders, LOD, culling,
  instancing, profils de qualité, streaming.
- Arborescence de scènes multiples, navigateur d'assets, partage/import de projet.
- Tests : **aucun test Kotlin, aucun test JNI, aucun test d'UI** ; la couverture JNI est
  uniquement indirecte (compilation CI).
- Physique au-delà des AABB : pas de rotation des colliders, joints, CCD, friction,
  sommeil ; complexité O(n²) (documenté).

### 3.4 Ce qui est mal conçu (dette architecturale prioritaire)

1. **Double vérité du modèle de scène** — `SceneDocument.kt` et `kraft::scene` dupliquent
   le schéma **et** la validation. **Dérive déjà prouvée** : le C++ ignore
   `metallicFactor`, `roughnessFactor` et `modelAsset` du composant `MeshRenderer`, et
   `Project::toJson()` C++ les **supprimerait** si une sauvegarde native était un jour
   utilisée. Risque de perte de données silencieuse.
2. **Couplage JNI par index** — `step()` renvoie un tableau plat indexé ; tout réordonnance
   du JSON casse la correspondance sans erreur visible. Doit être remplacé par un
   couplage par **ID d'objet**.
3. **Deux piles de rendu et deux versions de Filament** — C++ 1.82.0 (desktop, CI) vs
   Kotlin 1.75.1 (Android). *(Résolu en Phase 2 : alignement à **1.75.1** des deux
   côtés — seule version commune compatible de l'outilage AGP 8.6.1 ; voir
   `render-consistency.md` §2 pour le chemin de montée.)* Double maintenance, skew de versions, `engine/render` mort
   côté mobile.
4. **Pont ModelViewer + GLB régénéré intégralement** — chaque édition re-génère le GLB
   complet de la scène (`GlbSceneBuilder`) puis le recharge : O(scène) par frappe de
   touche, impossible à étendre à la lumière/caméra/hiérarchie en l'état.
5. **UI monolithique** — un fichier de 816 lignes + panneau bas unique ; pas
   d'architecture de panneaux/tiroirs, inadaptée au paysage tablette, hiérarchie en
   cartes non scalable à 512 objets.
6. **Absence totale de tests côté Kotlin/JNI** alors que c'est la couche qui porte
   l'essentiel des fonctionnalités visibles.
7. **Pas de wrapper Gradle** : build non reproductible « à la lettre » hors CI.
8. **Tests natifs sur harness maison** (`check()` + `main`) là où GoogleTest est déjà
   une dépendance — incohérence mineure.

### 3.5 Ce qui doit être amélioré

- Synchronisation doc/CI (correction du décalage §1).
- Alignement des versions Filament et choix explicite du backend Vulkan sur Android.
- Mapping des transforms par ID ; compteur de stats (FPS, draw calls) en preview.
- Limites du runtime (512 objets, O(n²)) : structures spatiales simples avant Jolt.
- Éditeur Lua : coloration syntaxique, erreurs de compilation à chaud, console.
- Qualité du rendu des primitives : sortir de `transformToUnitCube`.
- Rejouabilité des tests : mêmes fixtures partagées Kotlin/C++ (schéma généré ou corpus
  commun de documents JSON).

### 3.6 Ce qui doit être supprimé (après audit, sans perte)

- **Les doubles validations Kotlin/C++** : une seule autorité (§7, décision D1).
- **Le pont « primitives → GLB → ModelViewer »** : remplacé par une gestion directe des
  entités Filament (nécessaire de toute façon pour lumières, caméras, hiérarchie).
- **Les affirmations doc obsolètes** sur l'état CI/APK 0.3.0.
- Rien d'autre : aucun module fonctionnel n'est supprimable aujourd'hui.

### 3.7 Ce qui mérite d'être conservé (inventaire de préservation)

- `engine/scene` + `engine/physics` + `engine/scripting` **avec leurs tests** (noyau
  runtime le plus solide du dépôt).
- Le format `kraft-project` v1 et `ProjectStore` (persistance atomique) — étendu, pas remplacé.
- Le design de sandbox Lua (VM/isolation/budgets) — excellent fond pour l'étape gameplay.
- La session JNI (cycle create/step/destroy + diagnostics) — à durcir par ID, pas rejeter.
- `FilamentSceneController` (cycle de vie, attach/detach) — à étendre, pas réécrire.
- Les deux workflows CI, les deps épinglées sha256, les garde-fous de validation.
- La culture de documentation honnête (limites explicites) — à maintenir.

### 3.8 Ce qui doit être entièrement reconstruit

1. **La coquille UI de l'éditeur** : architecture panneaux/tiroirs (portrait téléphone /
   multipanneau tablette), hiérarchie en arbre réelle, inspector modulaire par
   composant — sur la base des composants Compose existants (reconstruction par
   extension, pas jet de code).
2. **Le modèle de scène version 2** : composants Camera, Light, parent/enfants,
   référence de matériau, source unique C++ (§7 D1).
3. **Le pipeline d'export de jeu** (APK/AAB d'abord, iOS distant ensuite) : entièrement
   neuf, Phase 6.
4. **Le système d'entrée + caméra de jeu + boucle de gameplay** : entièrement neuf, Phase 4.

---

## 4. Recherche technique et licences (vérifiées 2026-12-20)

| Technologie | Licence | Compat. Android | Coût perf. | Maintenance | Verdict |
|---|---|---|---|---|---|
| **Filament** (Google) | Apache-2.0 | Vulkan 1.0 + GLES 3.0, iOS Metal | Faible (rendu mobile natif) | Très actif (v1.82.0) | **Retenu** — déjà en place, matrice d'effets documentée dans `etape-0` §6 |
| **Godot** (fork/adapter) | MIT | Éditeur Android **expérimental** : UI non adaptée au tactil, clavier/souris recommandés, sans C# ; GABE (juin 2026) a ajouté l'export APK/AAB Gradle depuis Android [doc officielle](https://docs.godotengine.org/en/latest/tutorials/editor/using_the_android_editor.html) [annonce GABE](https://godotengine.org/article/gabe-stable-release/) | Élevé (fork à maintenir) | Très actif (4.8, déc. 2026) | **Écarté** — voir §6.1 ; à étudier comme référence UX et pipeline d'export |
| **Jolt Physics** | MIT | **ARM64 Android supporté officiellement**, C++17, sans RTTI/exceptions, NEON [repo](https://github.com/jrouwe/JoltPhysics) | Faible/мoyen, déterministe | Actif (5.x) | **Retenu en Phase 4** (remplacement de l'AABB maison) |
| **Bullet** | zlib | Bon support Android | Plus lourd, moins déterministe | Moins actif que Jolt | Écarté au profit de Jolt (déjà le choix de l'étape 0) |
| **bgfx** | BSD-2-Clause [licence](https://github.com/bkaradzic/bgfx/blob/master/LICENSE) | Excellent | — | Actif | Écarté : tout le pipeline PBR/ombres/post à construire (contre-productif vs Filament) |
| **Dear ImGui** | MIT | Multi-touch limité (position de l'auteur, [issue #7322](https://github.com/ocornut/imgui/issues/7322)) | Très faible | Actif | Écarté pour l'éditeur mobile ; utile éventuellement en overlay de debug desktop |
| **Lua 5.4.9** | MIT | C pur, embarqué déjà | Très faible, sandbox prouvé | Stable | **Retenu** (en place) |
| **SDL3** | zlib | Officiel | — | Actif | Retenu plus tard (entrée + audio), pas encore intégré |
| **glTF 2.0 / GLB** | spécification Khronos (libre) | Natif Filament/gltfio | — | Standard | **Retenu** (en place) |
| **Jetpack Compose** | Apache-2.0 | Natif | — | Actif | **Retenu** (en place) |

Toutes les dépendances retenues sont permissives (MIT/Apache/zlib/BSD) → distribution
Play Store/App Store sans copyleft. **Aucun code Unity/Unreal/Payback 3 n'est utilisé ;
Payback 3 reste une référence de qualité visuelle uniquement** (règle maintenue).

---

## 5. Comparaison des trois architectures

### A. Adapter ou forker un moteur existant (Godot)

**Forces** : éditeur 3D complet quasi immédiat (hiérarchie, inspector, gizmos, undo,
terrain, particules, animation), export APK/AAB désormais possible depuis Android via
GABE, MIT, communauté massive, GDScript mature.
**Faiblesses** : l'éditeur Android **officiel** reste expérimental et **non pensé pour le
tactil** (clavier/souris recommandés) — or l'objectif premier de KRAFT est justement une
UX mobile native ; un fork se résume à maintenir un diff permanent contre un moteur de
2 M+ lignes (coût de merge croissant, aucun contrôle de l'roadmap) ; le rendu mobile
(Forward+) est signalé comme problématique en perfs ; **l'identité du projet** (« construire
notre moteur », ambition Payback 3 maîtrisée technique) et les choix déjà confirmés du
porteur (étape 0, rév. 3) orientent autrement.
**Coût total** : élevé en maintenance, faible en fonctionnalités de départ.
**Verdict** : écarté comme fondation. **Mais** : références à emprunter sans copier —
structure du pipeline d'export GABE, ergonomie tree/inspector, modèle de composants.

### B. Moteur personnalisé pur (bgfx + ImGui + libs maison)

**Forces** : contrôle total, une seule pile, pas de dépendance lourde.
**Faiblesses** : PBR + ombres CSM + IBL + post-traitement + glTF = **mois de travail
avant le premier pixel comparable à Filament** ; risque maximal sur la qualité visuelle
(l'objectif réalisme) ; ImGui inadapté au multi-touch.
**Verdict** : écarté — contredit la règle « ne réécris pas un renderer bas niveau sans
justification » et l'ambition graphique.

### C. Hybride — moteur personnalisé sur bibliothèques spécialisées *(proposé)*

**Forces** : chaque brique est la meilleure de sa catégorie avec une licence permissive —
Filament (rendu PBR mobile), Jolt (physique déterministe, ARM64 officiel), Lua
(scripting sandboxé), glTF (interchange), Compose (UX tactile native), SDL3 (entrée/audio
à venir). L'éditeur est **nôtre** : on peut le concevoir pour le doigt dès la ligne 1.
Architecture déjà amorcée et partiellement prouvée dans le dépôt.
**Faiblesses** : tout construire nous-mêmes entre les briques (hiérarchie, undo, export,
outils) ; double stack Kotlin/C++ à discipliner ; portage iOS à planifier.
**Coût** : moyen, progressif, chaque phase livre quelque chose d'utilisable.
**Verdict** : **retenue**. Elle correspond à ce qui existe déjà et maximise le rapport
fonctionnalité/risque pour l'objectif final.

### Matrice de décision

| Critère (poids) | A — fork Godot | B — pur maison | **C — hybride** |
|---|---|---|---|
| Qualité visuelle mobile (25 %) | 3/5 | 2/5 | **5/5** (Filament) |
| UX éditeur tactile (25 %) | 2/5 (officiel non adapté) | 2/5 (ImGui) | **5/5** (Compose sur mesure) |
| Contrôle / identité du projet (15 %) | 1/5 | 5/5 | **4/5** |
| Coût initial (15 %) | 4/5 | 1/5 | 3/5 |
| Maintenance long terme (10 %) | 2/5 (diff permanent) | 3/5 | **4/5** |
| Licences / conformité (10 %) | 5/5 | 4/5 | **5/5** |
| **Total pondéré** | 2,85 | 2,65 | **4,35** |

---

## 6. Architecture définitive proposée (option C corrigée)

### 6.1 Règles de dépendance (inviolables)

```
kraft/
├── engine/
│   ├── core/        # AUCUNE dépendance vers les autres modules
│   ├── scene/       # SOURCE UNIQUE de vérité du modèle projet (v2) — dépend de core
│   ├── physics/     # dépend de scene (AABB → Jolt en Phase 4)
│   ├── scripting/   # dépend de scene (Lua sandbox — API croissante)
│   ├── render/      # couche de rendu — UNE SEULE pile retenue (voir D3)
│   ├── assets/      # import/validation/cache glTF, textures (Phase 3)
│   ├── input/       # tactile/clavier/manette (Phase 4)
│   └── audio/       # (Phase 4)
├── tools/editor/    # éditeur Compose — CONSOMME engine/*, JAMAIS l'inverse
├── platform/android/# Gradle + CMake + JNI (existe)
├── platform/ios/    # (Phase 6, via CI macOS)
├── export/          # pipeline de build de jeu APK/AAB/IPA (Phase 6)
├── samples/ tests/ docs/
```

### 6.2 Décisions architecturales (D1–D10)

| # | Décision | Justification |
|---|---|---|
| **D1** | **Le C++ `kraft::scene` devient l'autorité unique du schéma** ; le modèle Kotlin se génère/valide contre le même corpus de fixtures. Format `kraft-project` **v2** ajoutant : `Camera`, `Light` (directionnelle/ponctuelle/spot), `parent` (hiérarchie), `modelAsset` + matériaux dans `MeshRenderer` — **v1 reste lisible** (migration à la lecture) | Supprime la dérive prouvée §3.4-1 sans casser les projets existants |
| **D2** | Couplage JNI **par ID d'objet** (tableaux `id + 9 floats`), jamais par index | Supprime le risque de décalage silencieux |
| **D3** | **Une seule pile de rendu côté Android** : l'API Kotlin de Filament reste le moteur de l'éditeur et du runtime mobile (elle est prouvée) ; `engine/render` C++ reste le banc d'essai desktop/CI et le futur export standalone. Versions Filament **alignées** (même tag) | Deux stacks coexistent avec des rôles distincts et documentés, plus de skew |
| **D4** | Remplacement du pont « primitives → GLB régénéré » par une **gestion directe des entités Filament** (meshes procéduraux créés une fois, transforms mis à jour incrémentalement) | Fini le rechargement O(scène) ; précondition de lumière/caméra/hierarchie |
| **D5** | **Coquille d'éditeur en architecture de panneaux** : `EditorShell` (portrait : viewport + tiroirs ; tablette : multipaneaux) avec `HierarchyPanel`, `InspectorPanel`, `AssetsPanel`, `ConsolePanel`, `Toolbar` — composants découpés, thème unique dark | Reconstruction ciblée du fichier monolithique, UX tactile dès le départ |
| **D6** | Physique : garder l'AABB maison **comme repli compilable OFF**, introduire **Jolt** derrière la même interface `PhysicsWorld` en Phase 4 | Zéro réécriture du reste du runtime |
| **D7** | Scripting : Lua conservé ; API étendue **par événements** (`on_collision`, entrée, instanciation) avec les mêmes budgets sandbox | Pas de nouveau langage (règle : ne multiplie pas les libs) |
| **D8** | Export : **générateur de projet Gradle template** embarqué (APK debug d'abord) + **CI GitHub Actions** pour AAB et iOS (runners macOS, échec propre sans secrets) ; jamais de simulation locale iOS | Conforme à la règle « aucun bouton de compilation factice » |
| **D9** | Tests : corpus JSON partagé Kotlin/C++ ; tests JVM pour `SceneDocument`/`ProjectStore` ; tests JNI via l'existant harness natif ; UI testable en émulateur CI | Couvre la couche aujourd'hui sans tests |
| **D10** | Qualité : 3 profils (Performance/Équilibré/Élevé) branchés sur les réglages réels de Filament + DRS, avec ladder ADPF (déjà conçu en étape 0 §7) | Aucun bridage artificiel |

### 6.3 Conformité licence et règles absolues

- Notice MIT du dépôt conservée ; chaque dépendance est listée avec sa licence dans
  `third_party/README.md` (existant) et re-vérifiée à chaque mise à jour.
- Aucun asset/code Unity, Unreal, Payback 3 ; assets de démo uniquement CC0 ou générés.
- Aucun secret/keystore/versionné (déjà garanti par `.gitignore`) — jamais de clé privée
  dans GitHub, y compris pour la signature d'export (secret CI uniquement).

---

## 7. Plan de développement par phases — étapes vérifiables

> Chaque phase se termine par : build vert + tests verts + preuve fonctionnelle.
> « Terminé » ne se déclare jamais sans la preuve listée.

### PHASE 1 — Audit et architecture ✅ *(cette livraison)*
- [x] Audit intégral du dépôt, preuves d'exécution (§1)
- [x] Comparaison A/B/C + matrice de décision (§5)
- [x] Architecture définitive D1–D10 (§6)
- [x] Plan de phases vérifiables (§7)
- **Preuve de finition** : ce document + aucun code détruit + `main` intact.

### PHASE 2 — Fondations corrigées (Prochain chantier)
1. Corriger le décalage doc/CI (README, android-editor, android-apk).
2. **D1** : corpus de fixtures JSON partagé + alignement du modèle C++ (ajouter
   `metallic`, `roughness`, `modelAsset` à `MeshRenderer` + tests round-trip).
3. **D2** : couplage JNI par ID + test natif du mapping.
4. Wrapper Gradle (gradle 8.8) pour build reproductible ; alignement version Filament.
5. Sortie de `transformToUnitCube` (coordonnées éditables = coordonnées monde).
- **Preuve** : `ctest` vert localement, CI verte, APK régénéré en CI et installable,
  test de round-trip v1↔v2 sur un projet existant.

### PHASE 3 — Éditeur
1. **D5** : `EditorShell` + panneaux découpés (hiérarchie en arbre réelle).
2. Sélection dans le viewport + gizmos tactiles (translate/rotate/scale), grille, snap,
   vues orthogonales, focalisation, **undo/redo** (pile de commandes sur le document).
3. Inspector modulaire : Transform, MeshRenderer, RigidBody, BoxCollider, Script,
   **Camera**, **Light** (composants v2).
4. **D4** : entités Filament directes, matériaux éditables y compris modèles importés.
5. Import : GLB d'abord, glTF+bin ensuite ; navigateur d'assets du projet.
- **Preuve** : tests JVM du document + undo/redo ; captures CI émulateur ; scènes
  créées/dupliquées/sauvegardées/redémarrées sans perte sur device.

### PHASE 4 — Gameplay
1. **D6** : Jolt derrière `PhysicsWorld` (feature flag), colliders orientés, triggers.
2. **D7** : API Lua étendue (entrée, collisions, temps, instanciation, services).
3. Système d'entrée + caméra de jeu + boucle Play/Pause/Stop/Restart avec stats
   (FPS, mémoire, draw calls) et console runtime.
4. Audio (SDL3 ou AudioTrack), animations : sélecteur de clips, timeline simple.
- **Preuve** : tests natifs Jolt/Lua étendus ; jeu de démo (cube + physique + script
  d'entrée) jouable sur device ; erreurs de script visibles en console.

### PHASE 5 — Outils avancés et rendu
1. Terrain (sculpt/paint) + végétation ; LOD, frustum culling, instancing.
2. Matrice d'effets étape 0 §6 : IBL/ombres CSM/bloom/DOF/tonemapping activés par
   profil **D10** ; eau et motion blur aux étapes avancées ; SSR seulement si validé.
3. Profils de qualité + ladder thermique ADPF ; mesures chiffrées avant/après.
- **Preuve** : portier de validation renderer étape 0 §9.3 sur le OnePlus 12R
  (FPS médian ≥ 50, p1 ≥ 30, PSS < 400 Mo) — sinon rapport d'écart.

### PHASE 6 — Exportation
1. **D8** : générateur Gradle template → **APK du jeu utilisateur** (debug), icône,
   nom, package, version, permissions, ABI.
2. AAB + signature via secrets CI (échec propre et explicite si secrets absents).
3. iOS : workflow macOS (projet Xcode généré, IPA non signée d'abord) ; jamais de
   simulation locale ; affichage clair des éléments de signature manquants.
4. Gestionnaire de builds dans l'éditeur : plateforme/format/profil/logs/historique/
   téléchargement — relié à des workflows réels.
- **Preuve** : APK de jeu installé sur device, AAB téléchargeable depuis un run CI,
  workflow iOS vert sur runner macOS (ou échec documenté sans secrets Apple).

### PHASE 7 — Polissage
Interface, performance (mesures §12 étape 0), couverture de tests Kotlin/JNI,
documentation à jour, APK de release signé.
- **Preuve** : checklist de release + APK final + doc synchronisée.

---

## 8. Livrables de cette étape (rapport de fin de Phase 1)

- **Modifications** : création de ce document ; lien ajouté au README. Aucun code
  supprimé, aucune reconstruction, `main` non touchée (récupérable à tout instant via
  le dépôt principal + releases).
- **Fonctionnalités terminées** : audit, comparaison d'architectures, architecture
  cible, plan vérifiable.
- **Incomplet / à venir** : tout le développement des Phases 2 à 7 (par design).
- **Tests exécutés** : `setup_deps --scene-only` + build CMake + **ctest 3/3** ; revue
  des runs CI (`50635359694` APK success, `50635664861` success, `50635359707` en cours).
- **Résultats de compilation** : natif vert localement ; APK 0.3.0 vert en CI et publié
  en release `v0.3.0`.
- **Limitations** : pas de build Gradle local, pas de device, pas de mesure de perf
  réelle — les seuils de performance restent non validés en conditions réelles.
- **Décisions architecturales** : **C (hybride) retenue**, D1–D10 (§6.2), fork Godot et
  bgfx écartés avec justification documentée (§5).

**Prochaine étape recommandée : Phase 2** (fondations corrigées — D1/D2, doc, wrapper
Gradle, coordonnées monde), livrable vérifiable par `ctest` + APK CI.
