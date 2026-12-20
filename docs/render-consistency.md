# Cohérence de rendu — éditeur Kraft Studio et futurs exports

> Phase 2 (2026-12-20) · Statut : **architecture validée, implémentation partielle**
> (l'éditeur Android est le seul runtime aujourd'hui ; le runtime d'export est la
> Phase 6). Ce document fixe les règles **dès maintenant** pour qu'un jeu visualisé
> dans l'éditeur garde le même rendu une fois exporté.

## 1. Principe : une seule description, deux exécutions

```
                kraft-project v2 (source de vérité — engine/scene, C++)
                 │  matériaux PBR · lumières · caméras · environnement · qualité
                 ├──────────────────────────────┬──────────────────────────────┐
                 ▼                              ▼                              ▼
        Éditeur Android                   Runtime d'export              Banc d'essai desktop
        (Filament 1.75.1 Kotlin)          (Filament 1.75.1 C++,          (engine/render C++,
        FilamentSceneController           Phase 6)                      hello_cube, CI)
```

Règles :

1. **Aucune décision visuelle n'est prise dans l'UI.** L'éditeur lit et écrit le
   document projet ; il n'a pas de réglage de rendu « privé » qui ne soit pas
   sérialisé. (Constat Phase 2 : le skybox actuel est une couleur codée en dur dans
   `FilamentSceneController` — ce sera migré dans le document projet dès l'étape
   lumières/caméras, Phase 3, pour respecter cette règle.)
2. **Même version de Filament des deux côtés** : `1.75.1` (Maven Android) et le tag
   `v1.75.1` (build desktop C++, sha256 épinglé dans `scripts/setup_deps.sh`).
   Toute montée de version se fait **des deux côtés dans la même livraison** — c'est
   la condition pour que le modèle d'éclairage, le tonemapping et les shaders glTF
   coïncident.

   **Pourquoi 1.75.1 (et non 1.82.0) — contrainte outillage Phase 2** : à partir du
   tag `v1.76.0`, les AAR Filament sont publiés avec `minCompileSdk = 37` (AGP 9.x) ;
   l'outilage du projet (AGP 8.6.1, Gradle 8.8, Kotlin 2.0.21) ne supporte pas
   `compileSdk 37` et le refuse au `checkDebugAarMetadata` — vérifié en CI sur
   1.82.0. La version `1.75.1` est construite avec exactement notre toolchain
   (AGP 8.6.1, kotlin-stdlib 2.0.21) : c'est la dernière version commune supportée.
   **Chemin de montée (Phase 3+)** : passer AGP ≥ 9.1.1 + Gradle 9 + Kotlin récent,
   puis monter Android **et** desktop ensemble vers la dernière version stable —
   jamais de skew.
3. **Même workflow de matériaux** : metallic-roughness glTF 2.0. Les primitives de
   l'éditeur sont générées en glTF (`GlbSceneBuilder`) avec exactement les factors
   `metallicFactor`/`roughnessFactor` du document ; les modèles importés passent par
   gltfio (UbershaderProvider côté éditeur, gltfio C++ côté export). Aucun matériau
   maison n'est introduit sans équivalent des deux côtés.
4. **Qualité par profil, pas par plateforme** : les profils (Performance /
   Équilibré / Élevé) sont décrits dans le document projet ; chaque runtime applique
   le profil courant à sa propre API (DRS, AA, ombres, post). Un profil ne doit pas
   être défini « à la main » dans le code de l'éditeur.

## 2. Différences connues et documentées (à ce jour)

| Sujet | Éditeur Android (Phase 2) | Export futur (Phase 6) | Impact visuel | Atténuation |
|---|---|---|---|---|
| API graphique | Vulkan 1.0 (ou GLES en repli) via Filament Android | Vulkan/GLES selon cible ; iOS = Metal | Faible : même modèle d'ombrage Filament | Profils + captures de référence comparées (golden images) |
| Backend par défaut | choisi par Filament Android (défini explicitement au choix du backend, étape 0 §3.1) | choisi dans le template d'export | Faible | Fixer le backend explicitement des deux côtés |
| Lumières | défaut `ModelViewer` corrigé : **1 soleil incliné** `(-0,45; -0,75; -0,49)` (6 500 K, 100 000 lx, ombres) + **remplissage ambiant uniforme** `IndirectLight` 20 000 lx + skybox `(0,05; 0,06; 0,085)` — correctif « viewport noir » (faces caméra à N·L = 0 sans cela) | à construire (Phase 3 : objets `Light` dans le document) ; doit **reproduire soleil + ambiant** tant que le document n'a pas de lumières | **Fort** tant que la scène n'a pas d'objets lumière | Phase 3 : lumières dans `kraft-project` + rendu symétrique ; retirer le corrigé par défaut à ce moment-là |
| Caméra | orbite éditeur (Manipulator, home = origine, distance 6) — **caméra d'édition, pas caméra de jeu** | caméra de jeu depuis le document (`Camera`, Phase 3) | Aucun : l'orbite n'est jamais exportée | La caméra d'édition n'est jamais sérialisée |
| Post-traitement | FXAA + post Filament activés (`view.isPostProcessingEnabled`) | selon profil qualité | Moyen si les profils diffèrent | Profils partagés (règle 4) |
| IBL / environnement | skybox couleur unie + **remplissage ambiant uniforme** (pas de cubemap d'IBL) | IBL livrée avec le jeu (cmgen/KTX) | **Fort** (reflets) | Phase 5 : environnement HDR dans le document, chargé des deux côtés |
| Coordinates | monde réel (WYSIWYG, Phase 2 — plus de `transformToUnitCube`) | identiques | aucun | conventions documentées dans `engine-scene-model.md` |
| Échelle des modèles importés | normalisation « fit unit cube » à l'import (convention conservée en Phase 2) | même matrice de normalisation calculée à partir du même GLB | Faible si la même convention est appliquée | Unifier : option d'import « échelle réelle / ajuster » en Phase 3 |
| Résolution / DRS | disponible (Filament Android) | disponible | aucun si réglé par profil | profil partagé |
| Mesure GPU | timer queries à valider sur Vulkan Android (étape 0) | idem | aucun | HUD + mesures Phase 5 |

## 3. Stratégie de vérification (avant de dire « même rendu »)

1. **Scène de référence unique** (étape 0 §9.1 « Bassin ») stockée dans le dépôt.
2. Captures **éditeur (device)** et **runtime desktop (CI, SwiftShader)** aux mêmes
   3 poses de caméra, même profil de qualité.
3. Comparaison : histogrammes/contraste automatisé en CI (comme `hello_cube`
   aujourd'hui) + validation visuelle par le porteur.
4. Le portier « cohérence de rendu » est atteint quand : mêmes matériaux lisibles,
   mêmes ombres directionnelles, même exposition/tonemapping sur les 3 poses.
   Sinon : écart documenté et corrigé — jamais « déclaré » sans preuve.

## 4. Décisions liées

- D1 (schéma unique C++) · D3 (une pile Filament par rôle, même tag) —
  `docs/phase-1-audit-architecture.md` §6.2.
- Lumières/caméras dans le document : Phase 3 (aucun composant fictif avant
  d'être réellement rendu et éditable).
- Environnement HDR/IBL : Phase 5.
