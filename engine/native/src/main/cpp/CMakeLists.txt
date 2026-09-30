# CMake build for the FlutterBlutter native engine bridge.
#
# Produces libblutter_engine.so for arm64-v8a. Until M0, this is a stub that
# links cleanly and exposes the JNI entry points. M0 will:
#   - add the blutter_core static library (split from upstream add_executable)
#   - link Capstone/fmt/ICU built with the NDK
#   - bundle the Frida template as an APK asset
#   - implement the real blutter_analyze() behind the C ABI in blutter_engine.h

cmake_minimum_required(VERSION 3.22.1)

project(blutter_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(blutter_engine SHARED
    jni_bridge.cpp
)

target_link_options(blutter_engine PRIVATE "-Wl,-z,max-page-size=16384")

# Find Android log library (for future native logging).
find_library(log-lib log)

target_link_libraries(blutter_engine
    ${log-lib}
)

# M0 hook: when the blutter core is vendored here, add it as a static lib and link:
# add_subdirectory(blutter)  # provides blutter_core static target
# target_link_libraries(blutter_engine blutter_core capstone fmt icuuc icudata)
