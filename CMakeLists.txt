cmake_minimum_required(VERSION 3.22)
project(Kraft LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Filament est compilé avec clang + libc++ (BUILDING.md) : tout ce qui lie contre
# ses statiques doit partager la même libc. (zig c++ utilise déjà libc++ ; le
# drapeau y est alors ignoré sans conséquence.)
if(CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options($<$<COMPILE_LANGUAGE:CXX>:-stdlib=libc++>)
    add_link_options(-stdlib=libc++)
endif()

if(NOT CMAKE_BUILD_TYPE AND NOT CMAKE_CONFIGURATION_TYPES)
    set(CMAKE_BUILD_TYPE Release CACHE STRING "Type de build" FORCE)
endif()

option(KRAFT_BUILD_TESTS "Construire les tests unitaires" ON)
option(KRAFT_BUILD_SAMPLES "Construire les échantillons" ON)

# Racines Filament (voir scripts/build_filament.sh ; build séparé du projet principal).
set(FILAMENT_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/third_party/filament-install" CACHE PATH
    "Préfixe d'installation de Filament")
set(FILAMENT_BUILD_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/filament-build" CACHE PATH
    "Répertoire de build de Filament")

if(NOT EXISTS "${FILAMENT_ROOT}/include/filament/Engine.h")
    message(FATAL_ERROR
        "Filament introuvable dans ${FILAMENT_ROOT}.\n"
        "Étapes : ./scripts/setup_deps.sh && ./scripts/build_filament.sh")
endif()

# --- Dépendances ---------------------------------------------------------------

if(KRAFT_BUILD_TESTS)
    enable_testing()
    add_subdirectory(third_party/googletest EXCLUDE_FROM_ALL)
endif()

if(KRAFT_BUILD_SAMPLES)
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
add_subdirectory(engine/render)

if(KRAFT_BUILD_SAMPLES)
    add_subdirectory(samples/hello_cube)
endif()

if(KRAFT_BUILD_TESTS)
    add_subdirectory(tests)
endif()
