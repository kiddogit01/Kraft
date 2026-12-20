if(NOT DEFINED KRAFT_LUA_SOURCE_DIR)
    set(KRAFT_LUA_SOURCE_DIR "${CMAKE_SOURCE_DIR}/third_party/lua" CACHE PATH "Lua 5.4 source directory")
endif()
if(NOT EXISTS "${KRAFT_LUA_SOURCE_DIR}/lua.h")
    message(FATAL_ERROR "Lua sources introuvables dans ${KRAFT_LUA_SOURCE_DIR}. Exécutez ./scripts/setup_deps.sh --scene-only.")
endif()

set(KRAFT_LUA_SOURCES
    lapi.c
    lauxlib.c
    lbaselib.c
    lcode.c
    lcorolib.c
    lctype.c
    ldebug.c
    ldo.c
    ldump.c
    lfunc.c
    llex.c
    lgc.c
    lmathlib.c
    lmem.c
    lobject.c
    lopcodes.c
    lparser.c
    lstate.c
    lstring.c
    lstrlib.c
    ltable.c
    ltablib.c
    ltm.c
    lundump.c
    lutf8lib.c
    lvm.c
    lzio.c
)
list(TRANSFORM KRAFT_LUA_SOURCES PREPEND "${KRAFT_LUA_SOURCE_DIR}/")

add_library(kraft_lua STATIC ${KRAFT_LUA_SOURCES})
set_target_properties(kraft_lua PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(kraft_lua PUBLIC "${KRAFT_LUA_SOURCE_DIR}")
target_compile_features(kraft_lua PRIVATE c_std_99)
if(UNIX)
    target_link_libraries(kraft_lua PUBLIC m)
endif()

add_library(kraft_scripting STATIC src/runtime.cpp)
add_library(kraft::scripting ALIAS kraft_scripting)
set_target_properties(kraft_scripting PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(kraft_scripting PUBLIC include)
target_compile_features(kraft_scripting PUBLIC cxx_std_20)
target_link_libraries(kraft_scripting PUBLIC kraft::scene PRIVATE kraft_lua)

if(KRAFT_BUILD_TESTS)
    add_subdirectory(tests)
endif()
