cmake_minimum_required(VERSION 3.22)
project(Kraft LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

option(KRAFT_BUILD_RENDERER "Construire le renderer Filament, ses tests et ses échantillons" ON)
option(KRAFT_BUILD_TESTS "Construire les tests unitaires" ON)
option(KRAFT_BUILD_SAMPLES "Construire les échantillons" ON)

if(NOT CMAKE_BUILD_TYPE AND NOT CMAKE_CONFIGURATION_TYPES)
    set(CMAKE_BUILD_TYPE Release CACHE STRING "Type de build" FORCE)
endif()

# Filament est compilé avec clang + libc++ (BUILDING.md) : tout ce qui lie contre
# ses statiques doit partager la même libc. Le modèle de scène seul n'en dépend pas.
if(KRAFT_BUILD_RENDERER AND CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options($<$<COMPILE_LANGUAGE:CXX>:-stdlib=libc++>)
    add_link_options(-stdlib=libc++)
endif()

# Racines Filament (voir scripts/build_filament.sh ; build séparé du projet principal).
set(FILAMENT_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/third_party/filament-install" CACHE PATH
    "Préfixe d'installation de Filament")
set(FILAMENT_BUILD_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/filament-build" CACHE PATH
    "Répertoire de build de Filament")

if(KRAFT_BUILD_RENDERER AND NOT EXISTS "${FILAMENT_ROOT}/include/filament/Engine.h")
    message(FATAL_ERROR
        "Filament introuvable dans ${FILAMENT_ROOT}.\n"
        "Étapes : ./scripts/setup_deps.sh && ./scripts/build_filament.sh")
endif()

# --- Dépendances ---------------------------------------------------------------

if(KRAFT_BUILD_TESTS)
    enable_testing()
    if(KRAFT_BUILD_RENDERER)
        add_subdirectory(third_party/googletest EXCLUDE_FROM_ALL)
    endif()
endif()

if(KRAFT_BUILD_RENDERER AND KRAFT_BUILD_SAMPLES)
    set(SDL_SHARED OFF CACHE BOOL "" FORCE)
    set(SDL_STATIC ON CACHE BOOL "" FORCE)
    set(SDL_TEST_LIBRARY OFF CACHE BOOL "" FORCE)
    # Autorise le build sans X11/Wayland (sandbox/CI sans paquets graphiques) ;
    # sur machine de dev avec les paquets installés, X11 est détecté normalement.
    set(SDL_UNIX_CONSOLE_BUILD ON CACHE BOOL "" FORCE)
    add_subdirectory(third_party/SDL EXCLUDE_FROM_ALL)
endif()

# --- Modules du moteur ---------------------------------------------------------

add_subdirectory(engine/core)
add_subdirectory(engine/scene)
add_subdirectory(engine/physics)
add_subdirectory(engine/scripting)
add_subdirectory(engine/play)
if(KRAFT_BUILD_RENDERER)
    add_subdirectory(engine/render)
endif()

if(KRAFT_BUILD_RENDERER AND KRAFT_BUILD_SAMPLES)
    add_subdirectory(samples/hello_cube)
endif()

if(KRAFT_BUILD_TESTS)
    add_subdirectory(engine/scene/tests)
    add_subdirectory(engine/physics/tests)
    if(KRAFT_BUILD_RENDERER)
        add_subdirectory(tests)
    endif()
endif()
