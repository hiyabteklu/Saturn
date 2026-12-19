#include <cassert>
#include <cmath>
#include <cstdio>

#include "DspChain.h"
#include "ParamStore.h"

int main() {
    saturn::ParamStore params;
    saturn::DspChain chain;
    chain.prepare(48000.0, 512);

    // Safety invariant: default gain starts low (0.2).
    assert(std::fabs(params.get(saturn::ParamId::OutputGain) - 0.2f) < 1e-6f);

    // 1. First master ON seeds Signature defaults (Power/Spatial/Crystal on, room off, AGC on, A/B match on, limiter on).
    chain.toggleMasterEffects(params, true, saturn::OutputClass::WiredOverEar);
    assert(params.getBool(saturn::ParamId::EnhancementEnabled));
    assert(params.getBool(saturn::ParamId::PowerEnabled));
    assert(params.getBool(saturn::ParamId::SpatialSuiteEnabled));
    assert(params.getBool(saturn::ParamId::CrystalEnabled));
    assert(!params.getBool(saturn::ParamId::ReverbEnabled));
    assert(!params.getBool(saturn::ParamId::ConvolverEnabled));
    assert(params.getBool(saturn::ParamId::AgcEnabled));
    assert(params.getBool(saturn::ParamId::AbLoudnessMatch));
    assert(params.getBool(saturn::ParamId::LimiterEnabled));
    assert(params.getBool(saturn::ParamId::EqEnabled));
    assert(std::fabs(params.get(saturn::ParamId::OutputGain) - 0.2f) < 1e-6f);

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
