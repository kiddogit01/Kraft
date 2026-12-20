# third_party/

Dépendances externes récupérées par `scripts/setup_deps.sh` (tarballs épinglés par tag ou commit,
vérifiés en sha256). **Rien n'est versionné ici** sauf ce fichier — voir `.gitignore`.

| Dépendance | Version épinglée | Licence | Usage |
|---|---|---|---|
| google/filament | v1.82.0 | Apache-2.0 | rendu 3D |
| libsdl-org/SDL | release-3.4.22 | zlib | fenêtres, tactile, audio |
| google/googletest | v1.18.0 | BSD-3-Clause | tests unitaires |
| KhronosGroup/Vulkan-Headers | vulkan-sdk-1.4.370.0 | Apache-2.0/MIT | en-têtes Vulkan (build) |
| KhronosGroup/Vulkan-Loader | vulkan-sdk-1.4.370.0 | Apache-2.0/MIT | loader Vulkan (tests logiciels) |
| google/SwiftShader | commit `8c473a11…` | Apache-2.0 | rasteriseur logiciel (Vulkan ICD) pour vérification visuelle sans GPU |
| nlohmann/json | v3.11.3 | MIT | lecture/écriture du format de projet JSON versionné |
| nothings/stb | commit `21866938…` | MIT / domaine public | écriture PNG des captures |

Re-vérifier licence et état de maintenance de chaque dépendance au moment d'une mise à jour.
