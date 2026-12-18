#pragma once

#include <cstdint>
#include <memory>
#include <string>

namespace kraft::render {

// Choix du backend de rendu (engine/render encapsule Filament derrière cette interface).
enum class Backend { Default, Vulkan, OpenGL };

struct RendererConfig {
    std::uint32_t width = 1280;
    std::uint32_t height = 720;
    Backend backend = Backend::Default;
    // true  : swapchain headless (offscreen) — tests, CI, sandbox sans affichage ;
    // false : swapchain sur fenêtre native (nativeWindow requis, handle OS fourni par la plateforme).
    bool headless = false;
    void* nativeWindow = nullptr;
    // Chemin vers le matériau compilé (.filamat, produit par matc — voir engine/render/materials).
    std::string materialPath;
};

// Abstraction minimale du rendu (étape 1).
// Le pont scène→rendu sera introduit à l'étape 2 ; pour l'instant la scène de démonstration
// (cube + sol + lumières) vit derrière cette interface.
class IRenderer {
public:
    virtual ~IRenderer() = default;

    virtual bool init(const RendererConfig& config) = 0;
    // Anime la scène de démo + rend une frame.
    virtual void renderFrame(double timeSeconds) = 0;
    // Lit les pixels de la dernière frame rendue et écrit un PNG (mode headless principalement).
    // Retourne false si la lecture ou l'écriture échoue.
    virtual bool capturePng(const std::string& path) = 0;
    virtual void shutdown() = 0;
    virtual const char* backendName() const = 0;
};

// Fabrique (implémentation Filament : src/filament_renderer.cpp).
std::unique_ptr<IRenderer> createRenderer();

// Vérifie qu'une instance Vulkan est créable (loader + ICD présents).
// Utilisé pour basculer proprement en mode non-Vulkan / sauter les tests concernés.
bool isVulkanAvailable();

}  // namespace kraft::render
