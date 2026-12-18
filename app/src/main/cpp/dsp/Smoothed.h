#pragma once
// Lock-free, allocation-free parameter smoothing primitives for click-free DSP.

#include <cmath>

namespace saturn {

// Linear ramp smoother: reaches exact target in rampMs milliseconds.
class LinearSmoothed {
public:
    void prepare(double sampleRate, double rampMs) {
        mSampleRate = sampleRate > 1.0 ? sampleRate : 48000.0;
        const double samples = (rampMs * 0.001) * mSampleRate;
        mRampSamples = samples >= 1.0 ? static_cast<int>(std::llround(samples)) : 1;
        mStep = 0.0;
        mRemaining = 0;
    }

    void reset(double value) {
        mCurrent = value;
        mTarget = value;
        mStep = 0.0;
        mRemaining = 0;
    }

    void setTarget(double target) {
        if (std::fabs(target - mTarget) < 1e-12) return;
        mTarget = target;
        mStep = (mTarget - mCurrent) / static_cast<double>(mRampSamples);
        mRemaining = mRampSamples;
    }

    void setTargetImmediate(double target) {
        reset(target);
    }

    inline double next() {
        if (mRemaining > 0) {
            mCurrent += mStep;
            --mRemaining;
            if (mRemaining == 0) mCurrent = mTarget;
        }
        return mCurrent;
    }

    inline float nextF() { return static_cast<float>(next()); }

    inline void skip(int n) {
        if (n <= 0 || mRemaining == 0) return;
        if (n >= mRemaining) {
            mCurrent = mTarget;
            mRemaining = 0;
        } else {
            mCurrent += mStep * static_cast<double>(n);
            mRemaining -= n;
        }
    }

    double current() const { return mCurrent; }
    double target() const { return mTarget; }
    bool isSmoothing() const { return mRemaining > 0; }
    int rampSamples() const { return mRampSamples; }

private:
    double mSampleRate = 48000.0;
    int mRampSamples = 480;
    double mCurrent = 0.0;
    double mTarget = 0.0;
    double mStep = 0.0;
    int mRemaining = 0;
};

// One-pole exponential smoother: smooths smoothly toward target with tau ~ timeMs.
class OnePoleSmoothed {
public:
    void prepare(double sampleRate, double timeMs) {
        const double sr = sampleRate > 1.0 ? sampleRate : 48000.0;
        const double tau = timeMs * 0.001;
        mCoeff = (tau > 1e-6) ? (1.0 - std::exp(-1.0 / (tau * sr))) : 1.0;
    }

    void reset(double value) {
        mCurrent = value;
        mTarget = value;
    }

    void setTarget(double target) { mTarget = target; }

    inline double next() {
        const double diff = mTarget - mCurrent;
        if (std::fabs(diff) < 1e-12) {
            mCurrent = mTarget;
        } else {
            mCurrent += diff * mCoeff;
        }
        return mCurrent;
    }

    inline float nextF() { return static_cast<float>(next()); }

    double current() const { return mCurrent; }
    double target() const { return mTarget; }
    bool isSettled() const { return std::fabs(mTarget - mCurrent) < 1e-7; }

private:
    double mCoeff = 0.002;
    double mCurrent = 0.0;
    double mTarget = 0.0;
};

// Tracks bypass wet/dry mix (1.0 = active, 0.0 = bypassed) over ~10 ms.
class BypassFader {
public:
    void prepare(double sampleRate, double fadeMs = 10.0) {
        mMix.prepare(sampleRate, fadeMs);
        mMix.reset(1.0);
    }

    void reset(bool bypassed) {
        mMix.reset(bypassed ? 0.0 : 1.0);
    }

    void setBypass(bool bypassed) {
        mMix.setTarget(bypassed ? 0.0 : 1.0);
    }

    bool isFullyBypassed() const {
        return mMix.target() == 0.0 && mMix.current() == 0.0 && !mMix.isSmoothing();
    }

    bool isFullyActive() const {
        return mMix.target() == 1.0 && mMix.current() == 1.0 && !mMix.isSmoothing();
    }

    inline float nextWet() { return mMix.nextF(); }

    void skip(int n) { mMix.skip(n); }
    double current() const { return mMix.current(); }

private:
    LinearSmoothed mMix;
};

}  // namespace saturn
