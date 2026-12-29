cmake_minimum_required(VERSION 3.22.1)
project(TifloAcostaChromaprint LANGUAGES C CXX)

include(FetchContent)
FetchContent_Declare(
    chromaprint
    URL https://codeload.github.com/acoustid/chromaprint/tar.gz/3b38c100022bdfb49be7797c4828a476f1621d55
    URL_HASH SHA256=c68c77e11c9afe905117e3af24eb1bd802342d19b6d4629bae3bebc912df1dc6
)
FetchContent_GetProperties(chromaprint)
if(NOT chromaprint_POPULATED)
    FetchContent_Populate(chromaprint)
endif()

set(FFT_LIB kissfft CACHE STRING "" FORCE)
set(KISSFFT_SOURCE_DIR "${chromaprint_SOURCE_DIR}/src/3rdparty/kissfft" CACHE PATH "" FORCE)
set(USE_INTERNAL_AVRESAMPLE ON CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(CMAKE_DISABLE_FIND_PACKAGE_FFmpeg TRUE)
add_subdirectory("${chromaprint_SOURCE_DIR}" "${chromaprint_BINARY_DIR}")

# Android packages and loads the unversioned libchromaprint.so.
set_property(TARGET chromaprint PROPERTY VERSION)
set_property(TARGET chromaprint PROPERTY SOVERSION)
if(ANDROID)
    target_link_options(chromaprint PRIVATE "-Wl,-z,max-page-size=16384")
endif()


# Optional development-only candidate; default builds are unchanged.
set(TIFLO_NEURAL_CANDIDATE_DIR "" CACHE PATH "Verified build-time candidate inputs")
if(ANDROID AND NOT TIFLO_NEURAL_CANDIDATE_DIR STREQUAL "")
    if(NOT EXISTS "${TIFLO_NEURAL_CANDIDATE_DIR}/headers/onnxruntime_c_api.h")
        message(FATAL_ERROR "Prepare the pinned neural candidate before building")
    endif()
    if(TIFLO_NEURAL_RELEASE_CANDIDATE)
        # Kitten uses the same pinned runtime and exact shared JNI helpers.
        add_library(tiflo_neural_g2p SHARED ../neural-runtime-candidate/src/main/cpp/combined.cpp)
    else()
        add_library(tiflo_neural_g2p SHARED ../neural-runtime-candidate/src/main/cpp/g2p.cpp)
    endif()
    target_compile_features(tiflo_neural_g2p PRIVATE cxx_std_17)
    target_include_directories(tiflo_neural_g2p PRIVATE "${TIFLO_NEURAL_CANDIDATE_DIR}/headers")
    target_link_libraries(tiflo_neural_g2p PRIVATE dl)
    target_link_options(tiflo_neural_g2p PRIVATE -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384)
endif()
