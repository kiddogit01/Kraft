add_executable(kraft_tests
    test_core.cpp
    test_offscreen.cpp
)
target_link_libraries(kraft_tests PRIVATE
    kraft::core
    kraft::render
    GTest::gtest_main
)
target_include_directories(kraft_tests PRIVATE "${CMAKE_SOURCE_DIR}/third_party/stb")
target_compile_definitions(kraft_tests PRIVATE
    KRAFT_TEST_MATERIAL_PATH="${KRAFT_MATERIAL_OUT}"
    KRAFT_TEST_PNG_PATH="${CMAKE_CURRENT_BINARY_DIR}/test_offscreen.png"
)
add_dependencies(kraft_tests kraft_material)

# Environnement d'exécution : loader Vulkan local + ICD logiciel (SwiftShader) si présents.
set(_kraft_test_env "")
if(EXISTS "${CMAKE_SOURCE_DIR}/third_party/vulkan-install/lib/libvulkan.so.1")
    list(APPEND _kraft_test_env
         "LD_LIBRARY_PATH=${CMAKE_SOURCE_DIR}/third_party/vulkan-install/lib")
endif()
# L'ICD SwiftShader est dans build/Linux/ (ou un autre sous-répertoire selon la plateforme).
file(GLOB_RECURSE _kraft_icd_jsons
     "${CMAKE_SOURCE_DIR}/third_party/SwiftShader/build/vk_swiftshader_icd*.json")
if(_kraft_icd_jsons)
    list(GET _kraft_icd_jsons 0 _kraft_icd)
    list(APPEND _kraft_test_env "VK_ICD_FILENAMES=${_kraft_icd}")
endif()

add_test(
    NAME kraft_tests
    COMMAND ${CMAKE_COMMAND} -E env ${_kraft_test_env} $<TARGET_FILE:kraft_tests>
)
