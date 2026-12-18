# engine/render : abstraction du rendu + backend Filament (étape 1).

# --- Matériau de démo (matc) ---------------------------------------------------
# matc est un outil hôte construit avec Filament. Localise-le (install puis arbre de build).
set(KRAFT_MATC "" CACHE FILEPATH "Chemin vers l'exécutable matc")
if(NOT KRAFT_MATC)
    if(EXISTS "${FILAMENT_ROOT}/bin/matc")
        set(KRAFT_MATC "${FILAMENT_ROOT}/bin/matc")
    elseif(EXISTS "${FILAMENT_BUILD_DIR}/tools/matc/matc")
        set(KRAFT_MATC "${FILAMENT_BUILD_DIR}/tools/matc/matc")
    else()
        message(FATAL_ERROR "matc introuvable — construire Filament d'abord (scripts/build_filament.sh)")
    endif()
endif()

# APIs cibles du matériau (séparées par des espaces). Local (sans backend OpenGL) :
# vulkan suffit pour les tests ; CI/desktop : "-a opengl -a vulkan -a metal".
set(KRAFT_MATC_APIS "-a vulkan" CACHE STRING "Arguments -a de matc (liste, séparés par espaces)")
separate_arguments(KRAFT_MATC_APIS_LIST UNIX_COMMAND "${KRAFT_MATC_APIS}")

set(KRAFT_MATERIAL_SRC "${CMAKE_CURRENT_SOURCE_DIR}/materials/kraft_lit.mat")
set(KRAFT_MATERIAL_OUT "${CMAKE_CURRENT_BINARY_DIR}/kraft_lit.filamat")

add_custom_command(
    OUTPUT ${KRAFT_MATERIAL_OUT}
    # -p all : shader models mobile (cibles téléphone) ET desktop (tests/CI).
    COMMAND ${KRAFT_MATC} -p all ${KRAFT_MATC_APIS_LIST} -o ${KRAFT_MATERIAL_OUT} ${KRAFT_MATERIAL_SRC}
    DEPENDS ${KRAFT_MATERIAL_SRC}
    COMMENT "matc : compilation du matériau kraft_lit"
    VERBATIM
)
add_custom_target(kraft_material DEPENDS ${KRAFT_MATERIAL_OUT})

# Exposé aux échantillons/tests (chemin du matériau compilé).
set(KRAFT_MATERIAL_OUT "${KRAFT_MATERIAL_OUT}" PARENT_SCOPE)

# --- Bibliothèque --------------------------------------------------------------
add_library(kraft_render STATIC
    src/filament_renderer.cpp
    src/vulkan_probe.cpp
)
add_library(kraft::render ALIAS kraft_render)

target_include_directories(kraft_render PUBLIC
    $<BUILD_INTERFACE:${CMAKE_CURRENT_SOURCE_DIR}/include>
)
target_compile_features(kraft_render PUBLIC cxx_std_20)
target_link_libraries(kraft_render PUBLIC kraft::core)
# zig c++ instrumente par défaut avec -fsanitize=undefined : les objs Filament
# construits par scripts/build_filament.sh (zig) référencent la runtime UBSan.
# Inoffensif avec clang/gcc classiques (ajoute simplement libubsan).
target_link_options(kraft_render INTERFACE -fsanitize=undefined)

# stb (écriture PNG)
target_include_directories(kraft_render PRIVATE "${CMAKE_SOURCE_DIR}/third_party/stb")

# Filament : en-têtes (layout : ${FILAMENT_ROOT}/include/{filament,backend,utils,math}).
target_include_directories(kraft_render SYSTEM PUBLIC "${FILAMENT_ROOT}/include")

# Liste des libs statiques Filament. glslang/SPIRV/bluegl ne sont pas installés
# par Filament : on les prend dans l'arbre de build (bluegl = loader GL du
# backend desktop, requis uniquement en mode --desktop ; absent en mode sandbox).
set(KRAFT_FILAMENT_LIBS
    filament backend bluevk filaflat filabridge shaders smol-v utils math
    image zstd matdbg filamat glslang SPIRV OSDependent SPIRV-Tools
    SPIRV-Tools-opt spirv-cross-core civetweb abseil perfetto bluegl
)
foreach(lib IN LISTS KRAFT_FILAMENT_LIBS)
    find_library(KRAFT_FIL_${lib} NAMES ${lib}
        HINTS "${FILAMENT_ROOT}/lib/x86_64" "${FILAMENT_ROOT}/lib"
              "${FILAMENT_BUILD_DIR}/libs/math"
              "${FILAMENT_BUILD_DIR}/filament" "${FILAMENT_BUILD_DIR}/filament/backend"
              "${FILAMENT_BUILD_DIR}/libs/utils"
              "${FILAMENT_BUILD_DIR}/libs/filabridge" "${FILAMENT_BUILD_DIR}/libs/filaflat"
              "${FILAMENT_BUILD_DIR}/libs/filamat"
              "${FILAMENT_BUILD_DIR}/shaders" "${FILAMENT_BUILD_DIR}/libs/image"
              "${FILAMENT_BUILD_DIR}/libs/bluevk"
              "${FILAMENT_BUILD_DIR}/libs/bluegl"
              "${FILAMENT_BUILD_DIR}/third_party/zstd/tnt"
              "${FILAMENT_BUILD_DIR}/third_party/glslang/tnt/glslang"
              "${FILAMENT_BUILD_DIR}/third_party/glslang/tnt/glslang/OSDependent/Unix"
              "${FILAMENT_BUILD_DIR}/third_party/glslang/tnt/SPIRV"
              "${FILAMENT_BUILD_DIR}/third_party/spirv-tools/source"
              "${FILAMENT_BUILD_DIR}/third_party/spirv-tools/source/opt"
              "${FILAMENT_BUILD_DIR}/third_party/spirv-cross/tnt"
        NO_DEFAULT_PATH)
    if(KRAFT_FIL_${lib})
        target_link_libraries(kraft_render PUBLIC ${KRAFT_FIL_${lib}})
    else()
        message(STATUS "kraft_render : lib '${lib}' introuvable (ignorée si optionnelle)")
    endif()
endforeach()

find_package(Threads REQUIRED)
target_link_libraries(kraft_render PUBLIC Threads::Threads ${CMAKE_DL_LIBS})

add_dependencies(kraft_render kraft_material)
