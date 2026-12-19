// hello_cube — scène 3D de démonstration Kraft (étape 1).
//
// Modes :
//   • fenêtré (défaut) : ouvre une SDL_Window et rend via Filament (backend par défaut) ;
//     si aucune fenêtre native n'est disponible (sandbox sans affichage), bascule
//     automatiquement en mode headless avec un avertissement explicite.
//   • --headless        : rend N frames hors écran et écrit un PNG (tests, CI, sandbox).
//
// La scène est une scène technique générique (cube + sol + deux lumières) :
// ce n'est PAS un jeu et ne contient aucun asset externe.

#include <kraft/core/application.h>
#include <kraft/core/log.h>
#include <kraft/render/renderer.h>

#include <SDL3/SDL.h>

#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <string>

#ifndef KRAFT_DEFAULT_MATERIAL_PATH
#define KRAFT_DEFAULT_MATERIAL_PATH ""
#endif

namespace {

using kraft::core::AppConfig;
using kraft::core::Application;
using kraft::render::Backend;
using kraft::render::RendererConfig;

struct Options {
    bool headless = false;
    std::uint32_t frames = 180;          // frames avant arrêt (--frames)
    bool framesExplicit = false;         // --frames passé explicitement
    std::string output = "hello_cube.png";
    std::string material = KRAFT_DEFAULT_MATERIAL_PATH;
};

void printUsage() {
    std::printf(
            "usage: hello_cube [options]\n"
            "  --headless            rendu hors écran + capture PNG\n"
            "  --frames N            nombre de frames (défaut 180)\n"
            "  --out PATH            chemin du PNG headless (défaut hello_cube.png)\n"
            "  --width N --height N  résolution (défaut 1280x720)\n"
            "  --material PATH       matériau .filamat compilé\n"
            "  --backend B           default | vulkan | opengl\n"
            "  --help                cette aide\n");
}

class HelloCubeApp final : public Application {
public:
    HelloCubeApp(AppConfig config, Options options)
        : Application(std::move(config)), options_(std::move(options)) {}

    bool ok() const { return ok_; }

protected:
    bool onCreate() override {
        if (!options_.headless) {
            if (initWindow()) {
                headless_ = false;
            } else {
                KRAFT_LOG_WARN("hello_cube: fenêtre native indisponible → repli headless");
                cleanupWindow();
                headless_ = true;
            }
        }

        RendererConfig rc;
        rc.width = config().width;
        rc.height = config().height;
        rc.headless = headless_;
        rc.nativeWindow = headless_ ? nullptr : nativeWindow_;
        rc.materialPath = options_.material;
        if (config().backend == "vulkan") rc.backend = Backend::Vulkan;
        else if (config().backend == "opengl") rc.backend = Backend::OpenGL;
        else rc.backend = Backend::Default;

        renderer_ = kraft::render::createRenderer();
        if (!renderer_->init(rc)) {
            if (!headless_) {
                KRAFT_LOG_WARN("hello_cube: init fenêtré échoué → nouvelle tentative headless");
                cleanupWindow();
                headless_ = true;
                rc.headless = true;
                rc.nativeWindow = nullptr;
                if (!renderer_->init(rc)) {
                    return false;
                }
            } else {
                KRAFT_LOG_ERROR(
                        "hello_cube: init headless échouée (Vulkan disponible ? %s)",
                        kraft::render::isVulkanAvailable() ? "oui" : "non");
                return false;
            }
        }
        KRAFT_LOG_INFO("hello_cube: mode %s, backend %s", headless_ ? "headless" : "fenêtré",
                       renderer_->backendName());
        return true;
    }

    void onUpdate(double deltaSeconds) override {
        time_ += deltaSeconds;
        renderer_->renderFrame(time_);
        ++framesRendered_;
        if (headless_) {
            if (framesRendered_ >= options_.frames) {
                requestStop();
            }
        } else {
            pumpEvents();
            // Mode fenêtré interactif : s'arrête à la fermeture (SDL_EVENT_QUIT) ;
            // --frames explicitement passé → arrêt au bout de N frames (testable en CI).
            if (options_.framesExplicit && framesRendered_ >= options_.frames) {
                requestStop();
            }
        }
    }

    void onDestroy() override {
        if (renderer_) {
            if (headless_) {
                ok_ = renderer_->capturePng(options_.output);
            } else {
                ok_ = true;  // boucle fenêtrée terminée sans crash
            }
            renderer_->shutdown();
            renderer_.reset();
        }
        cleanupWindow();
    }

private:
    bool initWindow() {
        if (!SDL_Init(SDL_INIT_VIDEO)) {
            KRAFT_LOG_WARN("hello_cube: SDL_Init a échoué : %s", SDL_GetError());
            return false;
        }
        window_ = SDL_CreateWindow("Kraft — hello_cube", static_cast<int>(config().width),
                                   static_cast<int>(config().height), 0);
        if (!window_) {
            KRAFT_LOG_WARN("hello_cube: SDL_CreateWindow a échoué : %s", SDL_GetError());
            return false;
        }
        const SDL_PropertiesID props = SDL_GetWindowProperties(window_);
        nativeWindow_ = reinterpret_cast<void*>(static_cast<std::uintptr_t>(
                SDL_GetNumberProperty(props, SDL_PROP_WINDOW_X11_WINDOW_NUMBER, 0)));
        if (!nativeWindow_) {
            nativeWindow_ = SDL_GetPointerProperty(props, SDL_PROP_WINDOW_WAYLAND_SURFACE_POINTER,
                                                   nullptr);
        }
        if (!nativeWindow_) {
            KRAFT_LOG_WARN("hello_cube: aucun handle natif X11/Wayland (pilote vidéo : %s)",
                           SDL_GetCurrentVideoDriver() ? SDL_GetCurrentVideoDriver() : "?");
            return false;
        }
        return true;
    }

    void pumpEvents() {
        SDL_Event event;
        while (SDL_PollEvent(&event)) {
            if (event.type == SDL_EVENT_QUIT) {
                requestStop();
            }
        }
    }

    void cleanupWindow() {
        if (window_) {
            SDL_DestroyWindow(window_);
            window_ = nullptr;
        }
        SDL_QuitSubSystem(SDL_INIT_VIDEO);
    }

    Options options_;
    bool headless_ = true;
    bool ok_ = false;
    double time_ = 0.0;
    std::uint32_t framesRendered_ = 0;
    std::unique_ptr<kraft::render::IRenderer> renderer_;
    SDL_Window* window_ = nullptr;
    void* nativeWindow_ = nullptr;
};

}  // namespace

int main(int argc, char** argv) {
    AppConfig config;
    Options options;

    for (int i = 1; i < argc; ++i) {
        const std::string arg = argv[i];
        auto next = [&]() -> const char* {
            return (i + 1 < argc) ? argv[++i] : nullptr;
        };
        if (arg == "--headless") {
            options.headless = true;
        } else if (arg == "--frames") {
            if (const char* v = next()) {
                options.frames = static_cast<std::uint32_t>(std::atoi(v));
                options.framesExplicit = true;
            }
        } else if (arg == "--out") {
            if (const char* v = next()) options.output = v;
        } else if (arg == "--width") {
            if (const char* v = next()) config.width = static_cast<std::uint32_t>(std::atoi(v));
        } else if (arg == "--height") {
            if (const char* v = next()) config.height = static_cast<std::uint32_t>(std::atoi(v));
        } else if (arg == "--material") {
            if (const char* v = next()) options.material = v;
        } else if (arg == "--backend") {
            if (const char* v = next()) config.backend = v;
        } else if (arg == "--help" || arg == "-h") {
            printUsage();
            return 0;
        } else {
            std::fprintf(stderr, "option inconnue : %s\n", arg.c_str());
            printUsage();
            return 2;
        }
    }

    config.headless = options.headless;
    config.appName = "hello_cube";
    config.outputPng = options.output;
    config.headlessFrames = options.frames;

    HelloCubeApp app(std::move(config), std::move(options));
    const int rc = app.run();
    return (rc == 0 && app.ok()) ? 0 : 1;
}
