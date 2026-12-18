#pragma once
// Lock-free single-producer / single-consumer ring buffer.
// Producer = decoder thread, consumer = real-time audio callback.
// No allocation, locks or syscalls in push()/pop().

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <memory>

namespace saturn {

template <typename T>
class SpscRingBuffer {
public:
    // capacity is rounded up to the next power of two (usable size = capacity).
    explicit SpscRingBuffer(size_t minCapacity)
        : mCapacity(roundUpPow2(minCapacity < 2 ? 2 : minCapacity)),
          mMask(mCapacity - 1),
          mData(new T[mCapacity]) {}

    size_t capacity() const { return mCapacity; }

    // Elements currently readable (safe from consumer thread).
    size_t available() const {
        return mWrite.load(std::memory_order_acquire) - mRead.load(std::memory_order_relaxed);
    }

    // Free space (safe from producer thread).
    size_t space() const {
        return mCapacity - (mWrite.load(std::memory_order_relaxed) - mRead.load(std::memory_order_acquire));
    }

    // Producer: writes up to count elements, returns number written.
    size_t push(const T* src, size_t count) {
        const size_t w = mWrite.load(std::memory_order_relaxed);
        const size_t r = mRead.load(std::memory_order_acquire);
        const size_t free = mCapacity - (w - r);
        const size_t n = count < free ? count : free;
        const size_t idx = w & mMask;
        const size_t first = n < (mCapacity - idx) ? n : (mCapacity - idx);
        std::memcpy(mData.get() + idx, src, first * sizeof(T));
        std::memcpy(mData.get(), src + first, (n - first) * sizeof(T));
        mWrite.store(w + n, std::memory_order_release);
        return n;
    }

    // Consumer: reads up to count elements, returns number read.
    size_t pop(T* dst, size_t count) {
        const size_t r = mRead.load(std::memory_order_relaxed);
        const size_t w = mWrite.load(std::memory_order_acquire);
        const size_t avail = w - r;
        const size_t n = count < avail ? count : avail;
        const size_t idx = r & mMask;
        const size_t first = n < (mCapacity - idx) ? n : (mCapacity - idx);
        std::memcpy(dst, mData.get() + idx, first * sizeof(T));
        std::memcpy(dst + first, mData.get(), (n - first) * sizeof(T));
        mRead.store(r + n, std::memory_order_release);
        return n;
    }

    // Only call while neither thread is pushing/popping.
    void reset() {
        mRead.store(0, std::memory_order_relaxed);
        mWrite.store(0, std::memory_order_relaxed);
    }

private:
    static size_t roundUpPow2(size_t v) {
        size_t p = 1;
        while (p < v) p <<= 1;
        return p;
    }

    const size_t mCapacity;
    const size_t mMask;
    std::unique_ptr<T[]> mData;
    alignas(64) std::atomic<size_t> mWrite{0};
    alignas(64) std::atomic<size_t> mRead{0};
};

}  // namespace saturn
