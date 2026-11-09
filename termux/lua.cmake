if(NOT EXISTS "${VTM_LUA_SOURCE}/lua.h")
    message(FATAL_ERROR "VTM_LUA_SOURCE must point to verified Lua src")
endif()
file(TO_CMAKE_PATH "${VTM_LUA_SOURCE}" VTM_LUA_SOURCE)
# List the library sources explicitly: the Git checkout also includes onelua.c
# and test helpers, which must not be compiled into the library.
set(lua_sources
    lapi.c lcode.c lctype.c ldebug.c ldo.c ldump.c lfunc.c lgc.c llex.c
    lmem.c lobject.c lopcodes.c lparser.c lstate.c lstring.c ltable.c
    ltm.c lundump.c lvm.c lzio.c lauxlib.c lbaselib.c lcorolib.c ldblib.c
    liolib.c lmathlib.c loadlib.c loslib.c lstrlib.c ltablib.c lutf8lib.c linit.c)
list(TRANSFORM lua_sources PREPEND "${VTM_LUA_SOURCE}/")
add_library(termux_lua STATIC ${lua_sources})
target_compile_definitions(termux_lua PRIVATE LUA_USE_LINUX)
target_link_libraries(termux_lua PUBLIC dl m)
set(LUA_INCLUDE_DIR "${VTM_LUA_SOURCE}" "${CMAKE_CURRENT_LIST_DIR}/include")
set(LUA_LIBRARIES termux_lua)
