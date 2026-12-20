add_executable(kraft_scripting_tests
    scripting_tests.cpp
)
target_link_libraries(kraft_scripting_tests PRIVATE kraft::scripting)
target_compile_features(kraft_scripting_tests PRIVATE cxx_std_20)

add_test(NAME kraft_scripting_tests COMMAND kraft_scripting_tests)
