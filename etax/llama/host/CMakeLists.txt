# SPDX-License-Identifier: GPL-3.0-or-later
# 开发机（Linux / macOS）版的快手层打分库：同一份 pxp_scorer.cpp 和 JNI 入口，编成本机的 libpxpllama，
# 给 JVM 单元测试里的离线回放用（FastBenchTest），另带 score_cli 自测。不进 APK。
# 由 scripts/build-llama-host.sh 调用，LLAMA_SRC 指向固定版本的 llama.cpp 源码。
cmake_minimum_required(VERSION 3.22)
project(pxpllama_host C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT LLAMA_SRC)
    message(FATAL_ERROR "LLAMA_SRC is required")
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)

add_subdirectory(${LLAMA_SRC} llama EXCLUDE_FROM_ALL)

find_package(JNI REQUIRED COMPONENTS JVM)

add_library(pxpllama SHARED ../pxp_scorer.cpp ../pxp_llama_jni.cpp)
target_include_directories(pxpllama PRIVATE ${JNI_INCLUDE_DIRS})
target_link_libraries(pxpllama PRIVATE llama)

add_executable(score_cli score_cli.cpp ../pxp_scorer.cpp)
target_link_libraries(score_cli PRIVATE llama)
