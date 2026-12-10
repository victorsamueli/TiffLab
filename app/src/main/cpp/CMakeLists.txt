cmake_minimum_required(VERSION 3.22.1)
project(tifflab_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

include(FetchContent)

# Configure libtiff build options before FetchContent
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(tiff-tools OFF CACHE BOOL "" FORCE)
set(tiff-tests OFF CACHE BOOL "" FORCE)
set(tiff-contrib OFF CACHE BOOL "" FORCE)
set(tiff-docs OFF CACHE BOOL "" FORCE)
set(tiff-install OFF CACHE BOOL "" FORCE)
set(zlib ON CACHE BOOL "" FORCE)
set(libdeflate OFF CACHE BOOL "" FORCE)
set(jpeg OFF CACHE BOOL "" FORCE)
set(old-jpeg OFF CACHE BOOL "" FORCE)
set(jbig OFF CACHE BOOL "" FORCE)
set(lzma OFF CACHE BOOL "" FORCE)
set(zstd OFF CACHE BOOL "" FORCE)
set(webp OFF CACHE BOOL "" FORCE)
set(lerc OFF CACHE BOOL "" FORCE)
set(cxx OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    libtiff
    URL https://gitlab.com/libtiff/libtiff/-/archive/v4.7.0/libtiff-v4.7.0.tar.gz
    URL_HASH SHA256=e1d49a419f812cb81626a0c4b2bf0f13c10710fc329284dc9b6dad75b75764bc
)
FetchContent_MakeAvailable(libtiff)

find_library(log-lib log)

add_library(tifflab_native SHARED
    tiff_decoder.cpp
    jni_bridge.cpp
)

target_include_directories(tifflab_native PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${libtiff_SOURCE_DIR}/libtiff
    ${libtiff_BINARY_DIR}/libtiff
)

target_link_libraries(tifflab_native PRIVATE
    tiff
    z
    ${log-lib}
)
