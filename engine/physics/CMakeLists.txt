add_library(kraft_physics STATIC
    src/world.cpp
)
add_library(kraft::physics ALIAS kraft_physics)

target_include_directories(kraft_physics PUBLIC
    $<BUILD_INTERFACE:${CMAKE_CURRENT_SOURCE_DIR}/include>
)
target_compile_features(kraft_physics PUBLIC cxx_std_20)
set_target_properties(kraft_physics PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_link_libraries(kraft_physics PUBLIC kraft::scene)
