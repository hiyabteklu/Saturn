#include <cassert>
#include <cmath>
#include <cstdio>

#include "DspChain.h"
#include "ParamStore.h"

int main() {
    saturn::ParamStore params;
    saturn::DspChain chain;
    chain.prepare(48000.0, 512);

    // S1.3: default gain is 1.0 (owner's choice) and limiter ceiling is -1.0 dBFS.
    assert(std::fabs(params.get(saturn::ParamId::OutputGain) - 1.0f) < 1e-6f);
    assert(std::fabs(params.get(saturn::ParamId::LimiterCeilingDb) - (-1.0f)) < 1e-6f);
    assert(std::fabs(params.get(saturn::ParamId::LimiterReleaseMs) - 120.0f) < 1e-4f);

    // 1. First master ON seeds clean Saturn V defaults on earphones:
    //    AGC, Dynamics, Power, Crystal, Clarity, SubBass, A/B loudness match all OFF;
    //    subtle Spatial Suite (Z-Surround 16, others 0) + Room Reverb (level 10, depth 40) ON;
    //    limiter -1.0 dBFS ON, EQ ON.
    chain.toggleMasterEffects(params, true, saturn::OutputClass::WiredOverEar);
    assert(params.getBool(saturn::ParamId::EnhancementEnabled));
    assert(!params.getBool(saturn::ParamId::PowerEnabled));
    assert(!params.getBool(saturn::ParamId::CrystalEnabled));
    assert(!params.getBool(saturn::ParamId::ClarityEnabled));
    assert(!params.getBool(saturn::ParamId::SubBassEnabled));
    assert(!params.getBool(saturn::ParamId::DynamicsEnabled));
    assert(!params.getBool(saturn::ParamId::AgcEnabled));
    assert(!params.getBool(saturn::ParamId::AbLoudnessMatch));
    assert(!params.getBool(saturn::ParamId::ConvolverEnabled));
    assert(params.getBool(saturn::ParamId::SpatialSuiteEnabled));
    assert(std::fabs(params.get(saturn::ParamId::ZSurround) - 16.0f) < 1e-4f);
    assert(std::fabs(params.get(saturn::ParamId::ZBass) - 0.0f) < 1e-4f);
    assert(std::fabs(params.get(saturn::ParamId::ZTreble) - 0.0f) < 1e-4f);
    assert(std::fabs(params.get(saturn::ParamId::ZBoost) - 0.0f) < 1e-4f);
    assert(params.getBool(saturn::ParamId::ReverbEnabled));
    assert(std::fabs(params.get(saturn::ParamId::ReverbLevel) - 10.0f) < 1e-4f);
    assert(std::fabs(params.get(saturn::ParamId::ReverbDepth) - 40.0f) < 1e-4f);
    assert(params.getBool(saturn::ParamId::LimiterEnabled));
    assert(std::fabs(params.get(saturn::ParamId::LimiterCeilingDb) - (-1.0f)) < 1e-4f);
    assert(params.getBool(saturn::ParamId::EqEnabled));
    assert(std::fabs(params.get(saturn::ParamId::OutputGain) - 1.0f) < 1e-6f);

    // 1b. Phone speaker Saturn V keeps both Spatial Suite and Reverb OFF.
    saturn::ParamStore spkParams;
    saturn::DspChain::applySaturnVToParams(spkParams, saturn::OutputClass::PhoneSpeaker);
    assert(!spkParams.getBool(saturn::ParamId::SpatialSuiteEnabled));
    assert(!spkParams.getBool(saturn::ParamId::ReverbEnabled));
    assert(std::fabs(spkParams.get(saturn::ParamId::ZSurround) - 0.0f) < 1e-4f);

    // 2. User customizes values.
    params.set(saturn::ParamId::PowerAmount, 33.0f);
    params.set(saturn::ParamId::CrystalAmount, 18.0f);
    params.set(saturn::ParamId::ReverbEnabled, 1.0f);
    params.set(saturn::ParamId::ReverbLevel, 42.0f);
    params.set(saturn::ParamId::OutputGain, 0.35f);

    // 3. Toggle master OFF then back ON -> must preserve user's edited values & output gain!
    chain.toggleMasterEffects(params, false, saturn::OutputClass::WiredOverEar);
    assert(!params.getBool(saturn::ParamId::EnhancementEnabled));

    // Even if another output class is active on re-enable, user's last edits win.
    chain.toggleMasterEffects(params, true, saturn::OutputClass::PhoneSpeaker);
    assert(params.getBool(saturn::ParamId::EnhancementEnabled));
    assert(std::fabs(params.get(saturn::ParamId::PowerAmount) - 33.0f) < 1e-4f);
    assert(std::fabs(params.get(saturn::ParamId::CrystalAmount) - 18.0f) < 1e-4f);
    assert(params.getBool(saturn::ParamId::ReverbEnabled));
    assert(std::fabs(params.get(saturn::ParamId::ReverbLevel) - 42.0f) < 1e-4f);
    assert(std::fabs(params.get(saturn::ParamId::OutputGain) - 0.35f) < 1e-4f);

    std::printf("effects_defaults_test PASS\n");
    return 0;
}
