add_library(kraft_play STATIC
    src/session.cpp
)
add_library(kraft::play ALIAS kraft_play)

target_include_directories(kraft_play PUBLIC
    $<BUILD_INTERFACE:${CMAKE_CURRENT_SOURCE_DIR}/include>
)
target_compile_features(kraft_play PUBLIC cxx_std_20)
set_target_properties(kraft_play PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_link_libraries(kraft_play
    PUBLIC kraft::scene kraft::physics kraft::scripting
)

if(KRAFT_BUILD_TESTS)
    add_subdirectory(tests)
endif()
