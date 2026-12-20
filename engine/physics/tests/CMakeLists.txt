add_executable(kraft_physics_tests
    physics_tests.cpp
)
target_link_libraries(kraft_physics_tests PRIVATE kraft::physics)
target_compile_features(kraft_physics_tests PRIVATE cxx_std_20)

add_test(NAME kraft_physics_tests COMMAND kraft_physics_tests)
