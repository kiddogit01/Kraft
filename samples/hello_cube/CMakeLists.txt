add_executable(hello_cube main.cpp)
target_link_libraries(hello_cube PRIVATE
    kraft::core
    kraft::render
)
if(TARGET SDL3::SDL3)
    target_link_libraries(hello_cube PRIVATE SDL3::SDL3)
else()
    target_link_libraries(hello_cube PRIVATE SDL3::SDL3-static)
endif()
target_compile_definitions(hello_cube PRIVATE
    KRAFT_DEFAULT_MATERIAL_PATH="${KRAFT_MATERIAL_OUT}"
)
add_dependencies(hello_cube kraft_material)
