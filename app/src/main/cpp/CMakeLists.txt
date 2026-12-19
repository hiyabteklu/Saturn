cmake_minimum_required(VERSION 3.22.1)
project(saturn_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(SATURN_FFMPEG "Enable optional FFmpeg decoder (ALAC/APE/WavPack/DSD)" OFF)

find_package(oboe REQUIRED CONFIG)

set(SATURN_SOURCES
    jni_bridge.cpp
    engine/AudioEngine.cpp
    engine/ParamStore.cpp
    engine/AnalyzerTap.cpp
    engine/Transport.cpp
    engine/PlayerCore.cpp
    decode/ReplayGain.cpp
    decode/Resampler.cpp
    decode/WavDecoder.cpp
    decode/MediaCodecDecoder.cpp
    decode/FfmpegDecoder.cpp
    dsp/Fft.cpp
    dsp/Biquad.cpp
    dsp/ParametricEq.cpp
    dsp/ClarityDsp.cpp
    dsp/SubBassDsp.cpp
    dsp/SpatialDsp.cpp
    dsp/SignatureTables.cpp
    dsp/SaturnPowerDsp.cpp
    dsp/SaturnSpatialSuiteDsp.cpp
    dsp/SaturnCrystalDsp.cpp
    dsp/ReverbDsp.cpp
    dsp/AgcDsp.cpp
    dsp/DynamicsDsp.cpp
    dsp/ConvolverDsp.cpp
    dsp/LookaheadLimiter.cpp
    dsp/TimeStretch.cpp
    dsp/DspChain.cpp
)

add_library(saturn_engine SHARED ${SATURN_SOURCES})

target_include_directories(saturn_engine PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/engine
    ${CMAKE_CURRENT_SOURCE_DIR}/decode
    ${CMAKE_CURRENT_SOURCE_DIR}/dsp
)

target_compile_options(saturn_engine PRIVATE -O3 -Wall -Wextra)
target_link_libraries(saturn_engine oboe::oboe log mediandk)

if(SATURN_FFMPEG)
    target_compile_definitions(saturn_engine PRIVATE SATURN_FFMPEG=1)
endif()
