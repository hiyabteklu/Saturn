// Host test for the SPSC ring buffer (runs on any PC/CI, no Android needed).
// Build & run:  g++ -std=c++17 -O2 -pthread -Iapp/src/main/cpp/engine tests/ring_buffer_test.cpp -o rb_test && ./rb_test
#include <algorithm>
#include <cstdio>
#include <thread>
#include <vector>

#include "SpscRingBuffer.h"

int main() {
    saturn::SpscRingBuffer<float> rb(1000);  // rounds up to 1024
    const size_t total = 5'000'000;
    std::thread producer([&] {
        std::vector<float> buf(97);
        size_t sent = 0;
        while (sent < total) {
            size_t n = std::min<size_t>(buf.size(), total - sent);
            for (size_t i = 0; i < n; ++i) buf[i] = float(sent + i);
            size_t w = rb.push(buf.data(), n);
            sent += w;
            if (w == 0) std::this_thread::yield();
        }
    });
    size_t got = 0, bad = 0;
    std::vector<float> out(61);
    while (got < total) {
        size_t n = rb.pop(out.data(), out.size());
        for (size_t i = 0; i < n; ++i) if (out[i] != float(got + i)) ++bad;
        got += n;
        if (n == 0) std::this_thread::yield();
    }
    producer.join();
    std::printf("cap=%zu got=%zu bad=%zu\n", rb.capacity(), got, bad);
    return bad ? 1 : 0;
}
