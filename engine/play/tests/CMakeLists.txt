add_executable(kraft_play_tests play_tests.cpp)
target_link_libraries(kraft_play_tests PRIVATE kraft::play)
add_test(NAME kraft_play_tests COMMAND kraft_play_tests)
