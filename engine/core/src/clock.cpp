#include "kraft/core/clock.h"

#include <chrono>

namespace kraft::core {

Clock::Clock() = default;

double Clock::nowSeconds() {
    using namespace std::chrono;
    return duration<double>(steady_clock::now().time_since_epoch()).count();
}

double Clock::tick() {
    return tick(nowSeconds());
}

double Clock::tick(double nowSeconds) {
    if (last_ < 0.0) {
        last_ = nowSeconds;
        delta_ = 0.0;
        frame_ = 1;
        return 0.0;
    }
    delta_ = nowSeconds - last_;
    // Plafond de sécurité : une frame ne doit pas "durer" plus de 1 seconde
    // (reprise après pause, changement d'horloge…).
    if (delta_ > 1.0) {
        delta_ = 1.0;
    }
    last_ = nowSeconds;
    elapsed_ += delta_;
    ++frame_;
    return delta_;
}

}  // namespace kraft::core
