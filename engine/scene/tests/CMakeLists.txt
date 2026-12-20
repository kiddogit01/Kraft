add_executable(kraft_scene_tests
    scene_tests.cpp
)
target_link_libraries(kraft_scene_tests PRIVATE kraft::scene)
target_compile_features(kraft_scene_tests PRIVATE cxx_std_20)

add_test(NAME kraft_scene_tests COMMAND kraft_scene_tests)
