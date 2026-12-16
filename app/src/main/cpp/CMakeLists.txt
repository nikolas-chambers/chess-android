# Standard NDK build path (x86_64 hosts with a regular NDK setup).
# On this ARM64 host the stable NDK toolchain is x86_64-only, so the .so is
# cross-compiled into jniLibs/arm64-v8a by ../../../build-native.sh instead.
# Either way the submodule source is compiled unmodified (-Dmain rename only).
cmake_minimum_required(VERSION 3.22.1)
project(quantumknight)

set(QK_ENGINE ${CMAKE_CURRENT_SOURCE_DIR}/../../../quantum-knight/chess.cpp)

add_library(qk_engine OBJECT ${QK_ENGINE})
target_compile_definitions(qk_engine PRIVATE main=qk_engine_unused_main)
target_include_directories(qk_engine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/shim_include)
target_compile_features(qk_engine PRIVATE cxx_std_17)

add_library(quantumknight SHARED quantumknight_jni.cpp $<TARGET_OBJECTS:qk_engine>)
target_link_libraries(quantumknight log)
