cmake_minimum_required(VERSION 3.22.1)

project(skyagent LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

# llama.cpp is built into this library from source, so the engine ships inside
# the APK and nothing is loaded at runtime.
#
# It is pinned to one release and fetched by hash. A checkout under
# third_party/llama.cpp wins if it is there, which is what a developer with the
# tree already cloned wants.
set(SKYAGENT_LLAMA_TAG "v1.2.0")
set(SKYAGENT_LLAMA_SHA256 "37b7738ab4410424bc0534720c39b9cfd0157f2ee99f971b2428f512c386f895")
set(SKYAGENT_LLAMA_LOCAL ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/llama.cpp)

# Everything the app does not need is off: no server, no tools, no tests, no
# HTTP client, no OpenMP, and only the CPU backend.
set(BUILD_SHARED_LIBS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES  OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP       OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL         OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL            OFF CACHE BOOL "" FORCE)
set(LLAMA_ALL_WARNINGS    OFF CACHE BOOL "" FORCE)
set(LLAMA_FATAL_WARNINGS  OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP           OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE        OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL       OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE           OFF CACHE BOOL "" FORCE)
set(GGML_ALL_WARNINGS     OFF CACHE BOOL "" FORCE)
set(GGML_FATAL_WARNINGS   OFF CACHE BOOL "" FORCE)

if (EXISTS ${SKYAGENT_LLAMA_LOCAL}/include/llama.h)
    message(STATUS "skyagent: using llama.cpp from ${SKYAGENT_LLAMA_LOCAL}")
    add_subdirectory(${SKYAGENT_LLAMA_LOCAL} ${CMAKE_CURRENT_BINARY_DIR}/llama.cpp)
    set(SKYAGENT_LLAMA_DIR ${SKYAGENT_LLAMA_LOCAL})
else ()
    include(FetchContent)
    message(STATUS "skyagent: fetching llama.cpp ${SKYAGENT_LLAMA_TAG}")
    FetchContent_Declare(llama_cpp
            URL https://github.com/ggml-org/llama.cpp/archive/refs/tags/${SKYAGENT_LLAMA_TAG}.tar.gz
            URL_HASH SHA256=${SKYAGENT_LLAMA_SHA256}
            DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
    FetchContent_MakeAvailable(llama_cpp)
    set(SKYAGENT_LLAMA_DIR ${llama_cpp_SOURCE_DIR})
endif ()

add_library(skyagent SHARED skyagent_llama.cpp)

target_link_libraries(skyagent
        llama
        android
        log)

target_include_directories(skyagent PRIVATE
        ${SKYAGENT_LLAMA_DIR}/include
        ${SKYAGENT_LLAMA_DIR}/ggml/include)

# llama_decode is marked deprecated in favour of the extended batch API; this
# wrapper fills the batch struct directly, so the notice is noise here.
target_compile_options(skyagent PRIVATE -Wno-deprecated-declarations -fexceptions)
