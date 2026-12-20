if(NOT DEFINED KRAFT_JSON_INCLUDE_DIR)
    set(KRAFT_JSON_INCLUDE_DIR "${CMAKE_SOURCE_DIR}/third_party/json/single_include")
endif()
if(NOT EXISTS "${KRAFT_JSON_INCLUDE_DIR}/nlohmann/json.hpp")
    message(FATAL_ERROR
        "nlohmann/json introuvable dans ${KRAFT_JSON_INCLUDE_DIR}. Exécutez ./scripts/setup_deps.sh (ou ./scripts/setup_deps.sh --scene-only).")
endif()

add_library(kraft_scene STATIC
    src/scene.cpp
)
add_library(kraft::scene ALIAS kraft_scene)

target_include_directories(kraft_scene PUBLIC
    $<BUILD_INTERFACE:${CMAKE_CURRENT_SOURCE_DIR}/include>
    $<BUILD_INTERFACE:${KRAFT_JSON_INCLUDE_DIR}>
)
target_compile_features(kraft_scene PUBLIC cxx_std_20)
set_target_properties(kraft_scene PROPERTIES POSITION_INDEPENDENT_CODE ON)
find_package(Threads REQUIRED)
target_link_libraries(kraft_scene PUBLIC Threads::Threads)
