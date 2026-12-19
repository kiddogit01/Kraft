#include "kraft/core/config.h"

#include <fstream>
#include <sstream>

namespace kraft::core {
namespace {

void setValue(AppConfig& cfg, const std::string& key, const std::string& value) {
    try {
        if (key == "appName") cfg.appName = value;
        else if (key == "width") cfg.width = static_cast<std::uint32_t>(std::stoul(value));
        else if (key == "height") cfg.height = static_cast<std::uint32_t>(std::stoul(value));
        else if (key == "vsync") cfg.vsync = (value == "1" || value == "true");
        else if (key == "headless") cfg.headless = (value == "1" || value == "true");
        else if (key == "headlessFrames") cfg.headlessFrames = static_cast<std::uint32_t>(std::stoul(value));
        else if (key == "outputPng") cfg.outputPng = value;
        else if (key == "backend") cfg.backend = value;
        // clé inconnue : ignorée (compatibilité ascendante)
    } catch (...) {
        // valeur mal formée : on garde la valeur par défaut
    }
}

}  // namespace

bool AppConfig::save(const std::string& path) const {
    std::ofstream out(path);
    if (!out) {
        return false;
    }
    out << "appName=" << appName << "\n"
        << "width=" << width << "\n"
        << "height=" << height << "\n"
        << "vsync=" << (vsync ? 1 : 0) << "\n"
        << "headless=" << (headless ? 1 : 0) << "\n"
        << "headlessFrames=" << headlessFrames << "\n"
        << "outputPng=" << outputPng << "\n"
        << "backend=" << backend << "\n";
    return static_cast<bool>(out);
}

bool AppConfig::load(const std::string& path) {
    std::ifstream in(path);
    if (!in) {
        return false;
    }
    std::string line;
    while (std::getline(in, line)) {
        if (line.empty() || line[0] == '#') {
            continue;
        }
        const auto eq = line.find('=');
        if (eq == std::string::npos) {
            continue;
        }
        setValue(*this, line.substr(0, eq), line.substr(eq + 1));
    }
    return true;
}

}  // namespace kraft::core
