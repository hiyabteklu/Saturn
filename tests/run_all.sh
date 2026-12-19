#!/usr/bin/env bash
set -euo pipefail

CXX="${CXX:-g++}"
FLAGS="-std=c++17 -O2 -Wall -Wextra -pthread"
INC="-Iapp/src/main/cpp/engine -Iapp/src/main/cpp/decode -Iapp/src/main/cpp/dsp"
OUT_DIR="$(mktemp -d)"
trap 'rm -rf "$OUT_DIR"' EXIT

DSP_CORE="app/src/main/cpp/dsp/Fft.cpp app/src/main/cpp/dsp/Biquad.cpp app/src/main/cpp/dsp/ParametricEq.cpp app/src/main/cpp/dsp/LookaheadLimiter.cpp app/src/main/cpp/dsp/ClarityDsp.cpp app/src/main/cpp/dsp/SubBassDsp.cpp app/src/main/cpp/dsp/SpatialDsp.cpp app/src/main/cpp/dsp/SignatureTables.cpp app/src/main/cpp/dsp/SaturnPowerDsp.cpp app/src/main/cpp/dsp/SaturnSpatialSuiteDsp.cpp app/src/main/cpp/dsp/SaturnCrystalDsp.cpp app/src/main/cpp/dsp/ReverbDsp.cpp app/src/main/cpp/dsp/AgcDsp.cpp app/src/main/cpp/dsp/DynamicsDsp.cpp app/src/main/cpp/dsp/ConvolverDsp.cpp app/src/main/cpp/dsp/TimeStretch.cpp app/src/main/cpp/dsp/DspChain.cpp"
DEC_CORE="app/src/main/cpp/decode/ReplayGain.cpp app/src/main/cpp/decode/Resampler.cpp app/src/main/cpp/decode/WavDecoder.cpp app/src/main/cpp/decode/MediaCodecDecoder.cpp app/src/main/cpp/decode/FfmpegDecoder.cpp"
ENG_CORE="app/src/main/cpp/engine/ParamStore.cpp app/src/main/cpp/engine/AnalyzerTap.cpp app/src/main/cpp/engine/Transport.cpp app/src/main/cpp/engine/PlayerCore.cpp"

run_test() {
    local name="$1"
    shift
    "$CXX" $FLAGS $INC "$@" -o "$OUT_DIR/$name"
    "$OUT_DIR/$name"
}

run_test ring_buffer_test tests/ring_buffer_test.cpp
run_test biquad_test tests/biquad_test.cpp app/src/main/cpp/dsp/Biquad.cpp
run_test eq_test tests/eq_test.cpp app/src/main/cpp/dsp/Biquad.cpp app/src/main/cpp/dsp/ParametricEq.cpp
run_test limiter_test tests/limiter_test.cpp app/src/main/cpp/dsp/LookaheadLimiter.cpp
run_test fft_test tests/fft_test.cpp app/src/main/cpp/dsp/Fft.cpp
run_test clarity_test tests/clarity_test.cpp app/src/main/cpp/dsp/Biquad.cpp app/src/main/cpp/dsp/ClarityDsp.cpp
run_test sub_bass_test tests/sub_bass_test.cpp app/src/main/cpp/dsp/Biquad.cpp app/src/main/cpp/dsp/SubBassDsp.cpp
run_test spatial_test tests/spatial_test.cpp app/src/main/cpp/dsp/Biquad.cpp app/src/main/cpp/dsp/SpatialDsp.cpp
run_test dynamics_test tests/dynamics_test.cpp app/src/main/cpp/dsp/Biquad.cpp app/src/main/cpp/dsp/DynamicsDsp.cpp
run_test convolver_test tests/convolver_test.cpp app/src/main/cpp/dsp/Fft.cpp app/src/main/cpp/dsp/ConvolverDsp.cpp $DEC_CORE
run_test resampler_test tests/resampler_test.cpp app/src/main/cpp/decode/Resampler.cpp
run_test wav_decoder_test tests/wav_decoder_test.cpp app/src/main/cpp/decode/WavDecoder.cpp app/src/main/cpp/decode/ReplayGain.cpp
run_test time_stretch_test tests/time_stretch_test.cpp app/src/main/cpp/dsp/TimeStretch.cpp
run_test gapless_test tests/gapless_test.cpp app/src/main/cpp/decode/WavDecoder.cpp app/src/main/cpp/decode/ReplayGain.cpp app/src/main/cpp/engine/Transport.cpp app/src/main/cpp/engine/ParamStore.cpp
run_test signature_sound_test tests/signature_sound_test.cpp $DSP_CORE $DEC_CORE $ENG_CORE
run_test chain_test tests/chain_test.cpp $DSP_CORE $DEC_CORE $ENG_CORE
run_test eof_replay_test tests/eof_replay_test.cpp $DEC_CORE $ENG_CORE app/src/main/cpp/dsp/TimeStretch.cpp app/src/main/cpp/dsp/Fft.cpp
run_test effects_defaults_test tests/effects_defaults_test.cpp $DSP_CORE $DEC_CORE $ENG_CORE
run_test seek_and_load_race_test tests/seek_and_load_race_test.cpp $DEC_CORE $ENG_CORE app/src/main/cpp/dsp/TimeStretch.cpp app/src/main/cpp/dsp/Fft.cpp

echo "ALL SATURN HOST TESTS PASSED"
