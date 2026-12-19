cmake_minimum_required(VERSION 3.22)
project(korean_patch_check C CXX)
add_library(log INTERFACE)
add_subdirectory("${CMAKE_CURRENT_SOURCE_DIR}/../../../app/src/main/cpp/offline-ai" offline-ai)
target_include_directories(droiddeck_offline_ai PRIVATE
    "$ENV{JAVA_HOME}/include" "$ENV{JAVA_HOME}/include/linux")
