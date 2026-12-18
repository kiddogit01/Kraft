#pragma once

#include <cstdint>

namespace kraft::core {

// Horloge de rendu : mesure le temps écoulé entre deux frames.
// Monotone (steady_clock). Testable : on peut injecter un temps fictif via tick(now).
class Clock {
public:
    Clock();

    // Passe à la frame suivante ; retourne le delta time en secondes (plafonné à maxDelta).
    double tick();
    double tick(double nowSeconds);

    double deltaSeconds() const { return delta_; }     // durée de la dernière frame
    double elapsedSeconds() const { return elapsed_; } // temps depuis le premier tick
    std::uint64_t frameIndex() const { return frame_; }

    static double nowSeconds();  // temps monotone en secondes

private:
    double last_ = -1.0;
    double delta_ = 0.0;
    double elapsed_ = 0.0;
    std::uint64_t frame_ = 0;
};

}  // namespace kraft::core
