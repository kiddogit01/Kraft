add_library(kraft_core STATIC
    src/application.cpp
    src/clock.cpp
    src/config.cpp
    src/log.cpp
)
add_library(kraft::core ALIAS kraft_core)

target_include_directories(kraft_core PUBLIC
    $<BUILD_INTERFACE:${CMAKE_CURRENT_SOURCE_DIR}/include>
)
target_compile_features(kraft_core PUBLIC cxx_std_20)
