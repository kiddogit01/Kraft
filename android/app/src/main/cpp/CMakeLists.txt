cmake_minimum_required(VERSION 3.22)
project(kraft_android_runtime LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

get_filename_component(KRAFT_REPO_ROOT "${CMAKE_CURRENT_LIST_DIR}/../../../../../" ABSOLUTE)
set(KRAFT_JSON_INCLUDE_DIR "${KRAFT_REPO_ROOT}/third_party/json/single_include" CACHE PATH
    "nlohmann/json include directory")
set(KRAFT_LUA_SOURCE_DIR "${KRAFT_REPO_ROOT}/third_party/lua" CACHE PATH
    "Lua 5.4 source directory")

add_subdirectory("${KRAFT_REPO_ROOT}/engine/scene" "${CMAKE_CURRENT_BINARY_DIR}/kraft-scene")
add_subdirectory("${KRAFT_REPO_ROOT}/engine/physics" "${CMAKE_CURRENT_BINARY_DIR}/kraft-physics")
add_subdirectory("${KRAFT_REPO_ROOT}/engine/scripting" "${CMAKE_CURRENT_BINARY_DIR}/kraft-scripting")
add_subdirectory("${KRAFT_REPO_ROOT}/engine/play" "${CMAKE_CURRENT_BINARY_DIR}/kraft-play")

add_library(kraft_runtime SHARED
    NativeSceneRuntime.cpp
)
target_compile_features(kraft_runtime PRIVATE cxx_std_20)
target_link_libraries(kraft_runtime PRIVATE kraft::play)
