// Built only in the host scratch directory. The app owns inference and all limits.
#include <atomic>
#include <chrono>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <iterator>

using Timer = std::chrono::steady_clock;
struct Metrics {
    int input = 0, output = 0, context = 0, limit = 0;
    const char* stop = "incomplete";
    Timer::time_point prefill{}, generation{};
};
static Metrics metrics;
static std::atomic<int64_t> stage_peak{0};

#include "observed.cpp"

int main(int argc, char** argv) {
    if (argc != 3) return 2;
    // Exercise synthetic monotonic times before the actual three model samples.
    InferenceBudget slow(false, 0, true), stalled(false, 0, true);
    InferenceBudget plain(false, 0), graphics(true, 0);
    if (slow.loaded(0.5f, 100000) || !slow.observe(2, 0, 170000) ||
        !slow.observe(3, 0, 180000) || !slow.observe(4, 32, 300000) ||
        slow.observe(4, 32, 350000) || slow.observe(3, 0, 360000) ||
        slow.observe(5, 385, 400000) || !slow.observe(5, 0, 450000) ||
        !slow.observe(5, 10, 590000) || slow.expired(599999) ||
        !slow.expired(600000) || slow.observe(5, 11, 600000) ||
        !stalled.observe(4, 32, 100000) || stalled.observe(4, 32, 279999) ||
        !stalled.expired(280000) || stalled.observe(4, 64, 280000) ||
        plain.observe(2, 0, 100000) || !plain.expired(180000) ||
        !graphics.loaded(0.5f, 100000) || graphics.observe(5, 225, 200000) ||
        !graphics.expired(600000)) return 6;
    std::cerr << "Verification measured-progress deadline and hard cap passed" << std::endl;
    VerificationModel session;
    int calls = 0;
    for (const char* stage : {"NAME", "COUNT", "EDIT"}) {
        const auto base = std::string(argv[2]) + "/" + stage;
        std::ifstream file(base);
        const std::string prompt{std::istreambuf_iterator<char>(file), {}};
        if (prompt.empty()) return 3;
        metrics = {};
        stage_peak.store(0);
        const auto start = Timer::now();
        std::string answer, failure;
        try {
            answer = infer(argv[1], prompt, 1024, true, &session);
            session.memory.check();
        } catch (const std::exception& error) {
            failure = error.what();
        }
        const auto end = Timer::now();
        const auto elapsed = [](auto a, auto b) {
            return std::chrono::duration<double, std::milli>(b - a).count();
        };
        const bool decoding = metrics.generation != Timer::time_point{};
        const auto peak = stage_peak.load();
        std::cerr << stage << " elapsed_ms=" << elapsed(start, end)
                  << " prefill_ms=" << (metrics.prefill == Timer::time_point{} ? -1 :
                      elapsed(metrics.prefill, decoding ? metrics.generation : end))
                  << " generation_ms=" << (decoding ? elapsed(metrics.generation, end) : -1)
                  << " context=" << metrics.context << " prompt_tokens=" << metrics.input
                  << " output_tokens=" << metrics.output << " limit=" << metrics.limit
                  << " stage_peak_bytes=" << peak << " session_peak_bytes=" << last_peak_rss.load()
                  << " stop=" << (failure.empty() ? metrics.stop : failure) << std::endl;
        if (!failure.empty() || session.uses != ++calls || metrics.context != 1024 ||
            metrics.limit != (calls == 1 ? 384 : 48) || metrics.input <= 0 || metrics.output <= 0 ||
            peak <= 0 || peak >= rss_budget || end - start >= std::chrono::seconds(180) ||
            std::string_view(metrics.stop) == "incomplete") return 4;
        std::ofstream out(base + ".out", std::ios::binary);
        if (!(out << answer << std::flush)) return 5;
    }
}
