#include "kraft/core/application.h"

#include "kraft/core/log.h"

namespace kraft::core {

Application::Application(AppConfig config) : config_(std::move(config)) {}

int Application::run() {
    if (!created_) {
        if (!onCreate()) {
            KRAFT_LOG_ERROR("application: onCreate a échoué");
            return 1;
        }
        created_ = true;
    }
    running_ = true;
    KRAFT_LOG_INFO("application '%s' démarrée (%ux%u, backend=%s)", config_.appName.c_str(),
                   config_.width, config_.height, config_.backend.c_str());
    while (running_) {
        pump();
    }
    onDestroy();
    KRAFT_LOG_INFO("application arrêtée après %llu frames",
                   static_cast<unsigned long long>(clock_.frameIndex()));
    return 0;
}

void Application::pump() {
    if (!created_) {
        if (!onCreate()) {
            running_ = false;
            return;
        }
        created_ = true;
    }
    const double delta = clock_.tick();
    onUpdate(delta);
}

}  // namespace kraft::core
