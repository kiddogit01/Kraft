#pragma once

#include <cstdint>
#include <string>

namespace kraft::core {

// Configuration de base d'une application Kraft.
// Sérialisation volontairement simple (clé=valeur, un paramètre par ligne) à l'étape 1 ;
// le format de projet JSON versionné arrive à l'étape 2.
struct AppConfig {
    std::string appName = "kraft-app";
    std::uint32_t width = 1280;
    std::uint32_t height = 720;
    bool vsync = true;
    bool headless = false;          // rendu hors écran (tests, CI, sandbox sans GPU)
    std::uint32_t headlessFrames = 3;  // nombre de frames à rendre en mode headless
    std::string outputPng = "kraft_frame.png";  // capture en mode headless
    std::string backend = "default";  // "default" | "vulkan" | "opengl"

    // Sérialise en texte clé=valeur. Retourne false si le fichier n'est pas ouvrable.
    bool save(const std::string& path) const;
    // Charge depuis un texte clé=valeur ; les clés inconnues sont ignorées.
    // Retourne false si le fichier n'est pas ouvrable.
    bool load(const std::string& path);
};

}  // namespace kraft::core
