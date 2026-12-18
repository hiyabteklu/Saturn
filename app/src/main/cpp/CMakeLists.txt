cmake_minimum_required(VERSION 3.22.1)
project(saturn_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(saturn_engine SHARED
    jni_bridge.cpp
    engine/AudioEngine.cpp)

target_include_directories(saturn_engine PRIVATE engine)
target_compile_options(saturn_engine PRIVATE -O3 -Wall -Wextra)
target_link_libraries(saturn_engine oboe::oboe log)
