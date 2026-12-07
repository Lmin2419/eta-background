# SPDX-License-Identifier: GPL-3.0-or-later
# 22 号方案快手层的本地打分库 libpxpllama.so（只编 arm64-v8a）。由 scripts/build-llama-native.sh 调用，
# LLAMA_SRC 指向固定版本的 llama.cpp 源码。
cmake_minimum_required(VERSION 3.22)
project(pxpllama C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT LLAMA_SRC)
    message(FATAL_ERROR "LLAMA_SRC is required")
endif()

# 只要库本身：静态链进一个 .so，不带命令行工具、网络和服务器。
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
# 基线 armv8.2-a + dotprod + fp16（2018 年以后的手机都有）；i8mm / SME 由 KleidiAI 运行时按 CPU 挑选。
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)

add_subdirectory(${LLAMA_SRC} llama EXCLUDE_FROM_ALL)

add_library(pxpllama SHARED pxp_scorer.cpp pxp_llama_jni.cpp)
target_link_libraries(pxpllama PRIVATE llama android log)
target_compile_options(pxpllama PRIVATE -ffunction-sections -fdata-sections)
# 16KB 页对齐（Android 15 起的设备要求）；只导出 JNI 入口。
target_link_options(pxpllama PRIVATE
    -Wl,-z,max-page-size=16384
    -Wl,--gc-sections
    -Wl,--exclude-libs,ALL
    -Wl,--build-id=none)
