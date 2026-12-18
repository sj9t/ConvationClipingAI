cmake_minimum_required(VERSION 3.22.1)

project("convation_ai" VERSION 1.0.0 LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(DEFINED ANDROID_ABI)
    message(STATUS "ConvationClipingAI target Android ABI: ${ANDROID_ABI}")
    if(ANDROID_ABI STREQUAL "arm64-v8a")
        set(GGML_SYSTEM_ARCH "ARM")
        set(GGML_CPU_KLEIDIAI ON)
        set(GGML_OPENMP ON)
    elseif(ANDROID_ABI STREQUAL "x86_64")
        set(GGML_SYSTEM_ARCH "x86")
        set(GGML_CPU_KLEIDIAI OFF)
        set(GGML_OPENMP OFF)
    else()
        message(FATAL_ERROR "Unsupported ABI: ${ANDROID_ABI}")
    endif()
endif()

set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)

include(FetchContent)

set(LOCAL_LLAMA_DIR "${CMAKE_CURRENT_LIST_DIR}/third_party/llama.cpp")
if(EXISTS "${LOCAL_LLAMA_DIR}/CMakeLists.txt")
    set(LLAMA_SRC "${LOCAL_LLAMA_DIR}")
    add_subdirectory("${LLAMA_SRC}" build-llama)
else()
    FetchContent_Declare(
        llama_cpp
        GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
        GIT_TAG        b13435
        GIT_SHALLOW    TRUE
    )
    FetchContent_MakeAvailable(llama_cpp)
    set(LLAMA_SRC "${llama_cpp_SOURCE_DIR}")
endif()

set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_CURL OFF CACHE BOOL "" FORCE)
set(WHISPER_SDL2 OFF CACHE BOOL "" FORCE)

set(LOCAL_WHISPER_DIR "${CMAKE_CURRENT_LIST_DIR}/third_party/whisper.cpp")
if(EXISTS "${LOCAL_WHISPER_DIR}/CMakeLists.txt")
    set(WHISPER_SRC "${LOCAL_WHISPER_DIR}")
    add_subdirectory("${WHISPER_SRC}" build-whisper)
else()
    FetchContent_Declare(
        whisper_cpp
        GIT_REPOSITORY https://github.com/ggml-org/whisper.cpp.git
        GIT_TAG        v1.9.6
        GIT_SHALLOW    TRUE
    )
    FetchContent_MakeAvailable(whisper_cpp)
    set(WHISPER_SRC "${whisper_cpp_SOURCE_DIR}")
endif()

add_library(${CMAKE_PROJECT_NAME} SHARED
    whisper_jni.cpp
    vlm_jni.cpp
)

target_compile_definitions(${CMAKE_PROJECT_NAME} PRIVATE
    GGML_SYSTEM_ARCH=${GGML_SYSTEM_ARCH}
    GGML_CPU_KLEIDIAI=$<BOOL:${GGML_CPU_KLEIDIAI}>
    GGML_OPENMP=$<BOOL:${GGML_OPENMP}>
)

target_include_directories(${CMAKE_PROJECT_NAME} PRIVATE
    "${CMAKE_CURRENT_LIST_DIR}"
    "${LLAMA_SRC}"
    "${LLAMA_SRC}/common"
    "${LLAMA_SRC}/include"
    "${LLAMA_SRC}/ggml/include"
    "${LLAMA_SRC}/tools/mtmd"
    "${WHISPER_SRC}/include"
)

target_link_libraries(${CMAKE_PROJECT_NAME}
    llama
    llama-common
    mtmd
    whisper
    ggml
    android
    log
)
