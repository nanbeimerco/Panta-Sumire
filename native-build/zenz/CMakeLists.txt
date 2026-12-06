# libzenz.so for Android (arm64-v8a): llama.cpp (CPU backend, static) + zenz_android.cpp.
cmake_minimum_required(VERSION 3.14)
project(zenz CXX C)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE ON CACHE BOOL "" FORCE)
add_subdirectory(llama.cpp)

add_library(zenz SHARED zenz_android.cpp)
target_link_libraries(zenz PRIVATE llama ggml log)
set_target_properties(zenz PROPERTIES CXX_VISIBILITY_PRESET hidden)
target_link_options(zenz PRIVATE -Wl,--gc-sections -Wl,-z,max-page-size=16384 -s)

add_executable(zenz_cli zenz_cli.cpp)
target_link_libraries(zenz_cli PRIVATE zenz)
