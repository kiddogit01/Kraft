#pragma once

#include <string>

#include "kraft/core/clock.h"
#include "kraft/core/config.h"

namespace kraft::core {

// Cycle de vie minimal d'une application Kraft (étape 1).
// Les sous-classes implémentent les hooks ; le run() gère la boucle et le compte de frames.
// engine/core ne dépend d'aucun autre module : le rendu est injecté par le moteur applicatif.
class Application {
public:
    explicit Application(AppConfig config);
    virtual ~Application() = default;

    Application(const Application&) = delete;
    Application& operator=(const Application&) = delete;

    // Démarre la boucle ; retourne un code retour (0 = succès).
    int run();

    // Un seul tour de boucle (utilisé par les tests pour piloter manuellement).
    void pump();

    const AppConfig& config() const { return config_; }
    const Clock& clock() const { return clock_; }
    bool isRunning() const { return running_; }
    void requestStop() { running_ = false; }

protected:
    virtual bool onCreate() { return true; }
    virtual void onUpdate(double /*deltaSeconds*/) {}
    virtual void onDestroy() {}

private:
    AppConfig config_;
    Clock clock_;
    bool running_ = false;
    bool created_ = false;
};

}  // namespace kraft::core
