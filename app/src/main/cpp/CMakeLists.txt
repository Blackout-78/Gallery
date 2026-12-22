cmake_minimum_required(VERSION 3.22)
project(enhance CXX)

# The ncnn library is downloaded by the build (see .github/workflows/build.yml) and checked against a fixed hash.
set(ncnn_DIR ${CMAKE_CURRENT_SOURCE_DIR}/ncnn/${ANDROID_ABI}/lib/cmake/ncnn)
find_package(ncnn REQUIRED)

add_library(enhance SHARED enhance.cpp)
target_link_libraries(enhance ncnn android jnigraphics)
target_link_options(enhance PRIVATE -static-openmp -fopenmp)
