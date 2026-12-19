# Étape 0 — Audit du dépôt et proposition technique

> Date : 2026-12-18 · Branche : `arena/de317ddb-kraft` · **Révision 3**
> Statut : **CHOIX CONFIRMÉS par le porteur le 2026-12-18** (après révision 2) :
> 1. Socle : **Filament** (rendu) + **éditeur Compose natif** + validation sur **son appareil**.
> 2. Cible : **haut de gamme**, appareil de mesure réel = **OnePlus 12R (Snapdragon 8 Gen 2)** ;
>    seuils du portier (§9.3) et objectifs (§12) confirmés, sujets à révision après la première mesure.
> 3. Matrice d'effets (§6) confirmée, **avec amendement : motion blur ajouté** comme effet
>    à implémenter (§6.1, ligne dédiée).
>
> Motif de la révision 2 : cible visuelle/hardware recentrée sur le **haut de gamme**
> (matériaux réalistes, reflets, eau, éclairage dynamique, ombres), avec comparaison factuelle
> des capacités de Filament, niveaux de qualité et dégradation thermique, et portier de
> validation du renderer sur appareil réel.
> Référence de qualité citée (Payback 3) : cible visuelle/fluidité uniquement — **aucun code,
> asset, carte ou identité visuelle de ce jeu (ou d'un autre) ne sera copié.**

---

## 1. Audit de l'état réel du dépôt

| Élément | État vérifié (2026-12-18) |
|---|---|
| Commits | 1 seul : `013c526` « Initial commit » |
| Fichiers d'origine | `README.md` uniquement (8 octets : `# Kraft-`) |
| Code source, workflows CI, tests, `LICENSE` | **absents** (aucun workflow : `total_count: 0`) |
| Arbre de travail | propre ; seul `docs/` et le README ont été ajoutés à l'étape 0 |

**Conclusion :** dépôt vierge. Aucune réécriture en cours ; aucune fonctionnalité moteur n'existe.

## 2. Audit de l'environnement de build (sandbox)

### 2.1 Outils (testés)

| Outil | État |
|---|---|
| OS | Debian 12 x86_64 — **pas de macOS/Xcode** |
| Compilateur | `g++ 12.2` seul ; pas de clang/cmake/ninja préinstallés |
| Java / Gradle / Android SDK / NDK / `adb` | **tous absents** |
| `venv` + `pip install cmake ninja` | **fonctionne** (testé : cmake 4.5.1, ninja 1.13) |

### 2.2 Accès réseau (testé, pas supposé)

| Hôte | Accès |
|---|---|
| `github.com`, `api.github.com`, `codeload.github.com` | ✅ |
| `pypi.org`, `files.pythonhosted.org` | ✅ |
| `dl.google.com` (SDK/NDK), `services.gradle.org`, `repo.maven.apache.org` | ❌ |
| `raw.githubusercontent.com`, `release-assets.githubusercontent.com` | ❌ |

### 2.3 Conséquences honnêtes

1. **Aucun build Android/iOS possible dans la sandbox** (ni SDK, ni NDK, ni Gradle, ni Maven) → étapes 3 et 6 **via GitHub Actions** (runners avec SDK/NDK/Gradle préinstallés : `ANDROID_SDK_ROOT=/usr/local/lib/android/sdk`, NDK 27/29/30) [runner-images](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md).
2. Binaires prébuilt Filament inaccessibles ici (release assets bloqués) → build **depuis la source** (codeload ✅) pour le desktop local ; en CI : AAR Maven Central ou tgz `android-native`.
3. **Aucun appareil Android dans la sandbox** → les tests device réels passent par le porteur du projet ; jamais déclarés « réussis » sans preuve.
4. iOS uniquement via runner macOS + secrets Apple (aucun compte Apple déclaré à ce stade).

## 3. Cible matérielle et visuelle (révision 2)

### 3.1 Cible prioritaire : haut de gamme

La cible primaire n'est **pas** le milieu de gamme. Profil retenu pour l'optimisation et les
objectifs de qualité :

| Dimension | Cible prioritaire (confirmée) |
|---|---|
| **Appareil de mesure réel** | **OnePlus 12R** — Snapdragon 8 Gen 2, GPU Adreno 740, Vulkan 1.3, 8/12 Go RAM, Android 14+, écran 120 Hz |
| Positionnement | Flagship haut de gamme (génération 2023) : reste la cible prioritaire ; les seuils §12 sont ancrés sur cet appareil et seront révisés si la première mesure réelle l'exige |
| Android SoC (autres cibles ultérieures) | Snapdragon 8 Gen 3 / 8 Elite, Dimensity 9300/9400 pour les appareils récents |
| GPU | Adreno 7xx / Immortalis-G9xx — **Vulkan 1.1+** (Filament exige Vulkan 1.0 minimum) |
| iOS (ultérieur) | A17 Pro+ / M1+ avec Metal |

Conséquences : on optimise pour **Vulkan sur Android** (le backend OpenGL ES reste un repli
pour appareils plus anciens — les notes de version Filament indiquent que le défaut Android
était historiquement OpenGL, donc le backend sera **sélectionné explicitement** à l'étape 3,
à confirmer selon la version retenue). iOS = Metal (recommandé par Filament, iOS 11+).

### 3.2 Dégradation propre (malgré la cible haut de gamme)

Un appareil haut de gamme chauffe aussi. Deux couches sont prévues (détail §7) :

1. **Réglages de qualité utilisateur** : 4 niveaux (Ultra / High / Medium / Low), modifiables à tout moment.
2. **Adaptation automatique** : remontée/descente d'échelle de qualité selon le temps de frame et l'état thermique (ADPF Android), avec hystérésis pour éviter les oscillations.

## 4. Architecture modulaire visée

```
kraft/
├── engine/
│   ├── core/       # cycle de vie, horloge, config, journalisation, erreurs,
│   │               # mémoire, bus d'événements — AUCUNE dépendance vers les autres modules
│   ├── render/     # abstraction IRenderer + backend Filament, caméra de rendu,
│   │               # matériaux, lumières, meshs — dépend de core seulement
│   ├── scene/      # objets, transformées hiérarchiques, composants légers,
│   │               # sérialisation JSON versionnée — dépend de core seulement
│   ├── assets/     # import glTF/KTX, validation, cache, chargement progressif
│   ├── input/      # tactile / clavier / manette, abstraction au-dessus de SDL3
│   ├── physics/    # wrapper Jolt (optionnel, compilable OFF)
│   └── audio/      # abstraction au-dessus de SDL3 audio
├── tools/editor/   # éditeur mobile (Kotlin/Compose + JNI) — consomme engine/*, JAMAIS l'inverse
├── platform/
│   ├── android/    # projet Gradle + CMake externalNativeBuild, JNI, manifeste
│   └── ios/        # projet Xcode / généré, couches Metal
├── samples/        # scènes techniques génériques (cube, stress, LOD, streaming, référence)
├── docs/           # architecture, build, limitations, roadmap
└── tests/          # GoogleTest (unit) + scènes de référence (perf)
```

**Règles de dépendance :** `core` ne dépend de rien ; `scene` et `render` ne se connaissent
pas (le jeu/éditeur fait le pont) ; un build de jeu ne lie jamais `tools/editor` ; éditeur et
builds partagent les mêmes formats de projet/scène (JSON versionné).

## 5. Comparaison des options

### 5.1 Rendu — synthèse

| Option | Licence | Verdict |
|---|---|---|
| **Filament (Google)** — *proposition* | Apache-2.0 | Cible mobile assumée, PBR/ombres/post natifs, actif (v1.82.0, 14/12/2026) [repo](https://github.com/google/filament). Matrice détaillée §6. |
| bgfx | BSD-2-Clause | Rejeté : tout le pipeline de rendu à construire (contre la contrainte « ne pas réécrire un renderer bas niveau sans justification ») |
| SDL3 + renderer maison | zlib | Rejeté : risque maximal |
| Godot / Unity / Unreal | MIT / propriétaire | Rejeté : ne correspond pas à « construire notre moteur » / licence |
| Rust + wgpu | MIT/Apache-2.0 | Rejeté pour ce stade : Filament est C++ → FFI permanent, intégration mobile moins standard |

### 5.2 Interface éditeur — synthèse

| Option | Licence | Statut |
|---|---|---|
| **Jetpack Compose natif** au-dessus de la vue 3D Filament | Apache-2.0 | **Préférence exprimée par le porteur (2026-12-18), non validée** : meilleure UX tactile, mais double stack Kotlin+C++/JNI et pas d'éditeur desktop identique au départ (mitigation : viewer dans `samples/` + tests UI émulateur CI) |
| Dear ImGui in-engine | MIT | Alternative documentée : un seul code desktop+Android, mais multi-touch limité (position de l'auteur) [issue #7322](https://github.com/ocornut/imgui/issues/7322), UI dense sur petit écran |
| Qt Mobile | LGPL | Rejeté : lourd, contraintes licence |

## 6. Matrice des capacités de Filament vs effets demandés (fait vérifié)

Légende : **N** = natif (inclus dans Filament) · **C** = implémentation supplémentaire requise
(à notre charge, blocs natifs disponibles) · **P** = non prouvé / fragile — validation obligatoire
sur appareil avant de le présenter comme fonctionnel.

### 6.1 Tableau par effet demandé

| Effet demandé | État | Détail et preuves |
|---|---|---|
| **Matériaux réalistes** | **N** | PBR Cook-Torrance, workflow metallic-roughness, clear coat, IOR/reflectance physiques, specular anti-aliasing, glTF 2.0, textures ASTC/ETC2/KTX [README](https://github.com/google/filament) |
| **Reflets d'environnement (IBL)** | **N** | Image-based lighting + préfiltre d'environnement (`cmgen`). Qualité = celle de la carte d'env (CC0 fournie avec Filament) |
| **Reflets écran (SSR)** | **N** + **P** | API `View::setScreenSpaceReflectionsOptions` + matériau `reflections: screenspace` [issue #8891](https://github.com/google/filament/issues/8891). **Mais** : coût FPS important signalé, pas d'optimisation Hi-Z, « SSR work is generally not high priority » (mainteneur, 07/2025) ; bug connu SSR+mesh animé (v1.78.0, GL+Vulkan) [issue #10588](https://github.com/google/filament/issues/10588) fermée le 20/10/2026 **sans commentaire public de correctif** → **à re-vérifier sur la version retenue** ; aucun retour terrain mobile → **non prouvé** |
| **Reflets plans (miroirs, plan d'eau)** | **C** | Pas de passe planaire intégrée ; échantillon officiel à adapter (`samples/rendertarget.cpp`) [discussion #4518](https://github.com/google/filament/discussions/4518) → 2ᵉ rendu de scène, coût à mesurer |
| **Réfractions (verre, eau)** | **N** | Screen-space refraction inclus (matériau `refractionMode: screenspace`) [README](https://github.com/google/filament) |
| **Eau convaincante** | **C** + **P** | **Aucun système d'eau intégré** (absent de la liste officielle des fonctionnalités). Blocs natifs : réfraction SS, IBL, transparence, normal maps, SSR possible. **À implémenter** : vagues (vertex shader), mousse/écume, ripples animés, caustiques (approximation screenspace ou baked), passe de reflets plans, LOD de l'eau. Estimation : **effort significatif, planifié à l'étape 5** |
| **Éclairage dynamique** | **N** | Point/spot/directionnel, unités physiques, clustered forward renderer, caméra physique (ouverte/diafragme) [README](https://github.com/google/filament). Budget de lumières à ombres = à mesurer sur device |
| **Ombres** | **N** + **P** | CSM (cascades), EVSM/PCSS/DPCF/PCF, penumbrée colorée, ombres transparentes, contact shadows [README](https://github.com/google/filament). Prouvé sur desktop ; **qualité/perf mobile à mesurer** |
| **Éclairage ambiant crédible** | **N** partiel | IBL + SSAO natifs. **GI dynamique absente** (pas de lightmaps runtime, pas de RT, pas de SSGI, pas de lumière émissive rayonnante) → limite principale vs ambiance « AAA » ; workaround : env maps de qualité + IBL + SSAO + emissive + probes locales custom (plus tard) |
| **Post-traitement** | **N** | Bloom HDR, DOF (~4 ms sur Pixel 4 d'après les notes de version), tonemapping ACES/AgX/GT7/PBR Neutral, color grading, TAA/FXAA/MSAA, fog global, lens flares [README](https://github.com/google/filament) |
| **Motion blur** (amendement du porteur) | **C** + **P** | Absent de Filament → **à implémenter** : variante **caméra** par reprojection de profondeur d'abord (coût maîtrisé), variante **par objet** (buffer de vélocité) plus coûteuse, planifiée **étape 5** ; qualité/perf sur 8 Gen 2 = à mesurer ; **non promis avant mesure** |
| **Rendu Android/iOS** | **N** | Android : Vulkan 1.0 + GLES 3.0 (choix explicite du backend, §3.1) ; iOS 11+ : Metal (préféré) ou GLES [README](https://github.com/google/filament) |
| **Dynamique de résolution** | **N** | Dynamic resolution **sur Android et iOS** ; `beginFrame()` accepte un timestamp vsync pour la mesure de frame time et le frame pacing [README](https://github.com/google/filament) |
| **Mesure temps GPU** | **N** partiel | Timer queries supportées (Metal confirmé dans les notes de version) → **à vérifier sur Vulkan/GLES Android** |
| **Physique crédible** | hors Filament | Déléguée à **Jolt** (MIT, samples Android/iOS officiels) — module `engine/physics`, étape dédiée |
| **Volumétrie / rayons de lumière / RT** | **non couvert** | Hors scope actuel ; aucune promesse |

### 6.2 Ce que cette matrice implifie (lecture honnête)

- **Natif aujourd'hui** : matériaux PBR, IBL, lumières dynamiques, ombres (CSM + algorithmes avancés), réfraction écran, SSAO, bloom, DOF, tonemapping, AA, fog, dynamic resolution.
- **À notre charge mais raisonnable** : reflets plans (échantillon officiel), HUD de mesure, niveaux de qualité, remontée thermique.
- **À notre charge, effort significatif** : système d'eau (vagues, mousse, caustiques, LOD).
- **Fragile / à prouver sur device** : SSR (perf + bug skinning + priorité basse chez Google), budget de lumières à ombres mobile, temps GPU sur Vulkan.
- **Non couvert (pas de promesse)** : GI dynamique, volumétrie, ray tracing. (Motion blur : amendement du porteur → **à implémenter**, voir ligne dédiée du tableau.)

## 7. Niveaux de qualité et dégradation thermique (proposition)

### 7.1 Niveaux de qualité (réglables par l'utilisateur)

| Niveau | Résolution | AA | Ombres | Reflets | Eau | Post | Lumières |
|---|---|---|---|---|---|---|---|
| **Ultra** (cible haut de gamme) | native | TAA | EVSM/PCSS haute rés, CSM 4 cascades | SSR (si validé) + reflets plans | complet (reflets plans + réfrac. SS) | bloom, DOF, SSAO, grading | pleines |
| **High** | native ou DRS léger | TAA | médium, 3-4 cascades | IBL + reflets plans | reflets plans + réfrac. SS | bloom, SSAO, grading | pleines |
| **Medium** | DRS modéré | FXAA | basse rés, 2 cascades | IBL seul | simplifiée (IBL + réfrac. demi-rés) | bloom, grading | réduites |
| **Low** | DRS agressif | FXAA/off | off ou très bas | IBL seul | basique | sans DOF/SSAO | réduites |

### 7.2 Adaptation automatique (proposition)

1. **Signal thermique Android** : ADPF — `PowerManager.getCurrentThermalStatus()` (API 29+) et `getThermalHeadroom()` (API 30+) [doc Android ADPF/thermal](https://developer.android.com/games/optimize/adpf/thermal). iOS ultérieur : `ProcessInfo.thermalState`.
2. **Signal frame time** : moyenne mobile (EMA) du temps de frame vs budget (16,6 ms pour 60 FPS).
3. **Échelle avec hystérésis** : `LIGHT` thermique ou frame time > budget → descente d'un cran (d'abord DRS, puis SSR off, puis ombres, puis post) ; retour montant seulement après N secondes stables sous budget. Plancher visé : **30 FPS** (à confirmer §12).
4. **Réglages manuels prioritaires** sur l'automatique si l'utilisateur force un niveau.
5. Limite connue : certains appareils renvoient toujours `THERMAL_STATUS_NONE` → se baser aussi sur `getThermalHeadroom()` (doc Android, point 3 de la page citée).

## 8. Socle technologique et licences (vérifiées)

**C++17/20**, CMake + Ninja (pip ✅), Gradle (Android), Xcode (iOS).

| Bibliothèque | Usage | Licence | État vérifié |
|---|---|---|---|
| Filament + gltfio | rendu, glTF | Apache-2.0 | Très actif, Android+iOS (2026-12-18) |
| SDL3 | fenêtres, tactile, manette, audio | zlib | Actif, Android+iOS officiels |
| Jolt Physics | physique 3D | MIT | Actif (5.7.0), samples Android/iOS |
| glm / nlohmann-json / cgltf / spdlog / GoogleTest | maths / JSON / import / logs / tests | MIT / MIT / MIT / MIT / BSD-3 | permissifs — re-vérifier à chaque adoption |
| Textures/environnements scène de référence | assets de test | **CC0** (fournis avec Filament) | réutilisation autorisée, aucun asset de Payback 3 |

Toutes permissives → distribution Play Store / App Store sans contrainte copyleft.
**Aucun secret, certificat, keystore ou clé ne sera jamais versionné.**

## 9. Test visuel de référence et mesures (proposition) — avant toute déclaration de « renderer validé »

### 9.1 Scène Référence A — « Bassin » (générique, sans identité d'un jeu existant)

Géométrie procédurale/primitives + textures/environnements **CC0** (arbre Filament) :
plan d'eau (40×40) avec vagues ; quai en béton, escalier, muret ; 4 sphères de matériaux
(chrome poli, or, verre IOR 1.33, mat ciment) ; acier brossé ; 2 spot + 2 point lumineux
dynamiques ; soleil avec CSM 4 cascades ; sky IBL CC0 ; fog léger ; bloom + ACES + SSAO + TAA ;
réfraction SS sur l'eau ; reflets plans si disponibles.

**3 poses de caméra figées** : (a) rasse de terre face au plan d'eau (reflets), (b) contre-jour
soleil (ombres + bloom), (c) gros plan matériaux (PBR). Captures d'écran conservées comme
référence visuelle (golden images) — comparaison visuelle subjective par le porteur.

### 9.2 Mesures sur appareil réel (10 minutes minimum pour le thermique)

| Mesure | Méthode |
|---|---|
| FPS médian, p1 (1 % low), jank | HUD in-app + enregistrement CSV |
| Temps de frame CPU (EMA) | instrumentation `engine/core` |
| Temps GPU | timer queries Filament (à confirmer sur Vulkan Android) |
| Mémoire (PSS) | `adb shell dumpsys meminfo <package>` |
| Thermique | `adb shell dumpsys thermalservice` + statut ADPF lu par l'app |
| Objets / draw calls | HUD engine (stats Filament exposées + notre comptage ; à vérifier) |
| Stabilité | 10 min de scène Référence A en Ultra ; captures en fin de test |

### 9.3 Portier « renderer validé » (gate — ne pas sauter)

Le renderer ne sera présenté comme validé **que si les conditions suivantes sont toutes
atteintes** sur l'appareil réel du porteur (seuils proposés, à confirmer §11/§12) :

1. APK réel installé et lancé sur l'appareil (preuve : captures + logs).
2. Scène Référence A, niveau **Ultra** : **FPS médian ≥ 50**, **p1 ≥ 30**, sur 10 min.
3. Aucune descente thermique au-delà de `MODERATE` pendant le test **ou**, si elle survient,
   le ladder §7.2 maintient ≥ 30 FPS.
4. PSS application **< 400 Mo** en fin de test.
5. Checklist visuelle validée par le porteur : reflets d'eau lisibles, ombres douces et
   stables, matériaux métal/verre/ciment distincts, ambiance cohérente.
6. SSR activé sans crash ni artefact (sinon : SSR désactivé par défaut, limitation documentée).

Si un point échoue : le renderer n'est **pas** validé ; on documente l'écart et on itère.

## 10. Décisions CONFIRMÉES (2026-12-18, révision 3)

| # | Décision | Statut |
|---|---|---|
| 1 | Rendu : **Filament** derrière `engine/render` | ✅ confirmé |
| 2 | Éditeur : **Compose natif** (+ mitigation desktop : viewer `samples/`, tests émulateur CI) | ✅ confirmé |
| 3 | Validation : **appareil Android du porteur = OnePlus 12R (Snapdragon 8 Gen 2)** | ✅ confirmé |
| 4 | Cible prioritaire **haut de gamme** (§3) + seuils du portier (§9.3) et objectifs (§12) | ✅ confirmés (révisables après 1ʳᵉ mesure) |
| 5 | Matrice d'effets §6, **avec motion blur ajouté comme effet à implémenter** | ✅ confirmée avec amendement |
| 6 | Niveaux de qualité + ladder thermique ADPF (§7) | ✅ confirmé |
| 7 | Portier de validation du renderer (§9.3) | ✅ confirmé |
| 8 | iOS : chaîne non signée d'abord ; pas de compte Apple déclaré | ✅ confirmé |

## 11. Feuille de route révisée (critères de vérification)

| Étape | Contenu | Preuve de finition |
|---|---|---|
| **1. Socle compilable** | CMake + `engine/core` + SDL3 + Filament, **scène cube + caméra + lumière**, GoogleTest, CI Linux, README de compilation | `cmake && ninja && ctest` verts ici + CI verte ; scène visible desktop |
| **2. Scènes & ressources** | Transformées, sérialisation JSON versionnée, caméra, mesh test, import glTF minimal, cache assets | tests round-trip verts |
| **3. Test Android** | Gradle + CMake, **APK debug réel** via CI (scène cube → puis scène de base) | APK installé et vérifié par le porteur ; sinon limitation documentée |
| **3B. Portier renderer** | Scène Référence A (§9.1) + mesures §9.2 + seuils §9.3 sur l'appareil du porteur | **checklist complète satisfaite AVANT de dire « renderer validé »** ; sinon rapport d'écart |
| **4. Éditeur (Compose)** | 4a squelette Compose + viewport JNI + liste objets ; 4b propriétés + save/load ; 4c sélection/gizmos tactiles ; 4d import assets + logs build | chaque sous-étape testée (émulateur CI + device) et documentée |
| **5. Monde étendu & perf** | LOD, frustum culling, streaming par cellules, **système d'eau**, ladder thermique, benchmarks avant/après chiffrés sur scènes de référence | **mesures chiffrées** — pas d'optimisation déclarée sans chiffres |
| **6. Exports** | CI APK + AAB (debug puis release via secrets) ; iOS macOS : non signé d'abord, signé si secrets | workflows qui **échouent clairement** sans secrets ; IPA signée affirmée seulement après vérification réelle |

## 12. Objectifs de performance (confirmés — cible haut de gamme, révisables après 1ʳᵉ mesure)

Appareil : **OnePlus 12R (Snapdragon 8 Gen 2)**. Scène : Référence A.

| Indicateur | Seuil proposé (tier Ultra, 10 min) |
|---|---|
| FPS médian | **≥ 50** |
| p1 (1 % low) | **≥ 30** |
| Frames > 33 ms (jank) | **< 1 %** |
| PSS application | **< 400 Mo** |
| Stabilité thermique | pas de tier au-delà de `MODERATE`, ou ladder qui maintient ≥ 30 FPS |
| Tier plancher (tous niveaux) | ≥ 30 FPS atteints par la dégradation automatique |

Ces seuils sont des **propositions mesurables**, pas une équivalence promise à un jeu
quelconque ; ils seront ajustés après la première mesure réelle (les chiffres réels priment
sur les prévisions).

## 13. Inconnues bloquantes et risques

| # | Inconnue / risque | Impact | Atténuation |
|---|---|---|---|
| 1 | Build Android impossible dans la sandbox | Étapes 3/6/3B hors sandbox | CI GitHub Actions ; validation finale sur l'appareil du porteur |
| 2 | ~~Modèle de l'appareil de test inconnu~~ → **connu : OnePlus 12R (8 Gen 2)** | Seuils §12 ancrés sur ce SoC (flagship 2023) | Première mesure réelle fera foi pour ajuster si besoin |
| 3 | **SSR : perf, bug skinning, priorité basse chez Google** | Reflets écran peut être indisponible | Portier §9.3 point 6 ; repli reflets plans + IBL |
| 4 | **Eau 100 % custom** | Effort important, échéance étape 5 | Blocs natifs (réfrac. SS, IBL) d'abord ; vagues/mousse/caustiques ensuite |
| 5 | **Pas de GI dynamique** | Ambiance moins « AAA » que la référence | IBL de qualité + SSAO + emissive ; probes locales en itération future (hors promesse) |
| 6 | Temps GPU / draw calls : disponibilité des stats sur Vulkan Android | Mesures partielles | Compléter par FPS/CPU/PSS/gfxinfo ; documenter ce qui n'est pas mesurable |
| 7 | GCC 12 vs C++20 de Filament | Risque mineur de build | Repli : release antérieure ou clang en CI |
| 8 | Taille APK (Filament) | Distribution | À mesurer étape 3 ; ABI split, filamat hors runtime |
| 9 | Pas de compte Apple déclaré | IPA signée non vérifiable | Chaîne non signée vérifiable + workflow qui échoue proprement sans secrets |
| 10 | Licence du dépôt (`LICENSE` absent) | Réutilisation | À trancher à l'étape 1 (MIT ou Apache-2.0) |

## Sources principales (vérifiées le 2026-12-18)

- Filament, fonctionnalités et backends : https://github.com/google/filament
- SSR configuration et limites : https://github.com/google/filament/issues/8891
- Bug SSR + mesh animé (v1.78.0) : https://github.com/google/filament/issues/10588
- Reflets plans (échantillon) : https://github.com/google/filament/discussions/4518
- Thermique Android (ADPF) : https://developer.android.com/games/optimize/adpf/thermal
- Multi-touch ImGui (option écartée) : https://github.com/ocornut/imgui/issues/7322
- Jolt Physics : https://github.com/jrouwe/JoltPhysics/releases · SDL3 : https://www.libsdl.org/
- Runners GitHub (SDK Android préinstallé) : https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md
