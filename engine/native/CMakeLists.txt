cmake_minimum_required(VERSION 3.25)
project(fanstype LANGUAGES C CXX)

# Everything ends up in one library, so nothing is shared, installed or tested here.
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_TEST OFF CACHE BOOL "" FORCE)
set(LEVELDB_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LEVELDB_BUILD_BENCHMARKS OFF CACHE BOOL "" FORCE)
set(LEVELDB_INSTALL OFF CACHE BOOL "" FORCE)
# Found on the computer that builds, these would be linked for the host and missing for Android
set(HAVE_SNAPPY OFF CACHE BOOL "" FORCE)
set(HAVE_ZSTD OFF CACHE BOOL "" FORCE)
set(HAVE_CRC32C OFF CACHE BOOL "" FORCE)
set(HAVE_TCMALLOC OFF CACHE BOOL "" FORCE)
set(YAML_CPP_BUILD_CONTRIB OFF CACHE BOOL "" FORCE)
set(YAML_CPP_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(YAML_CPP_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(YAML_CPP_INSTALL OFF CACHE BOOL "" FORCE)
set(ENABLE_TOOLS OFF CACHE BOOL "" FORCE)
set(OPENCC_ENABLE_INSTALL OFF CACHE BOOL "" FORCE)
set(BUILD_OPENCC_JIEBA_PLUGIN OFF CACHE BOOL "" FORCE)
set(USE_SYSTEM_MARISA ON CACHE BOOL "" FORCE)
set(LIBMARISA marisa CACHE STRING "" FORCE)

set(rime ${CMAKE_CURRENT_SOURCE_DIR}/src/librime)
set(boost ${CMAKE_CURRENT_SOURCE_DIR}/src/boost)
add_subdirectory(${rime}/deps/marisa-trie marisa EXCLUDE_FROM_ALL)
include_directories(SYSTEM ${rime}/deps/marisa-trie/include)
add_subdirectory(${rime}/deps/leveldb leveldb EXCLUDE_FROM_ALL)
add_subdirectory(${rime}/deps/yaml-cpp yaml-cpp EXCLUDE_FROM_ALL)
add_subdirectory(${rime}/deps/opencc opencc EXCLUDE_FROM_ALL)

# librime looks for installed libraries. These answers point it at the targets above instead.
# OpenCC includes its headers without a directory, librime with "opencc/"
file(MAKE_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/include)
file(CREATE_LINK ${rime}/deps/opencc/src ${CMAKE_CURRENT_BINARY_DIR}/include/opencc SYMBOLIC)
include_directories(SYSTEM ${CMAKE_CURRENT_BINARY_DIR}/include ${CMAKE_CURRENT_BINARY_DIR}/opencc/src)
foreach(entry
    "LevelDb|leveldb|${rime}/deps/leveldb/include"
    "Marisa|marisa|${rime}/deps/marisa-trie/include"
    "YamlCpp|yaml-cpp|${rime}/deps/yaml-cpp/include"
    "Opencc|libopencc|${CMAKE_CURRENT_BINARY_DIR}/include")
  string(REPLACE "|" ";" entry "${entry}")
  list(GET entry 0 name)
  list(GET entry 1 target)
  list(GET entry 2 include)
  add_library(${name}::${name} ALIAS ${target})
  set(${name}_LIBRARY ${target} CACHE STRING "" FORCE)
  set(${name}_INCLUDE_PATH ${include} CACHE PATH "" FORCE)
endforeach()
set(YamlCpp_NEW_API ${rime}/deps/yaml-cpp/include CACHE PATH "" FORCE)
set(BUILD_STATIC ON CACHE BOOL "" FORCE)
set(Boost_INCLUDE_DIR ${boost} CACHE PATH "" FORCE)
set(Boost_NO_BOOST_CMAKE ON)

# On a phone the log could contain what is typed, so it is left out altogether.
if(ANDROID)
  set(ENABLE_LOGGING OFF CACHE BOOL "" FORCE)
else()
  set(ENABLE_LOGGING ON CACHE BOOL "" FORCE)
endif()
add_subdirectory(${rime} librime EXCLUDE_FROM_ALL)

# librime's modules register themselves, which the linker cannot see: without the whole archive it drops them.
add_library(rime-all INTERFACE)
target_link_libraries(rime-all INTERFACE "$<LINK_LIBRARY:WHOLE_ARCHIVE,rime-static>")
target_include_directories(rime-all SYSTEM INTERFACE ${rime}/src ${rime}/include
  ${CMAKE_CURRENT_BINARY_DIR}/librime/src ${boost})

if(ANDROID)
  add_library(fanstype SHARED jni.cc session.cc dates.cc double_pinyin.cc mixed.cc phrases.cc pins.cc strokes.cc words.cc)
  target_compile_options(fanstype PRIVATE -Wall -Wextra -fvisibility=hidden)
  target_link_libraries(fanstype PRIVATE rime-all)
  target_link_options(fanstype PRIVATE
    -Wl,--exclude-libs,ALL -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,--no-undefined)
else()
  add_executable(rime_deployer ${rime}/tools/rime_deployer.cc)
  target_link_libraries(rime_deployer PRIVATE rime-all)
  # build.sh compiles the traditional characters with it
  add_custom_target(tools ALL DEPENDS opencc_dict)
  add_executable(session_test session_test.cc session.cc dates.cc double_pinyin.cc mixed.cc phrases.cc pins.cc strokes.cc words.cc)
  target_link_libraries(session_test PRIVATE rime-all)
endif()
