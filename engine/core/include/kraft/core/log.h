#pragma once

#include <cstdint>
#include <functional>
#include <mutex>
#include <string>

namespace kraft::core {

// Niveaux de journalisation (ordre croissant de sévérité).
enum class LogLevel : std::uint8_t { Trace = 0, Debug, Info, Warn, Error };

// Journalisation minimaliste de engine/core :
// - sortie stderr horodatée, thread-safe ;
// - callback optionnel (utilisé par les tests pour capturer les messages).
// Aucune dépendance vers les autres modules.
class Log {
public:
    using Sink = std::function<void(LogLevel, const std::string&)>;

    static void setLevel(LogLevel level);
    static LogLevel level();

    // Remplace la sortie par défaut (stderr). Passer nullptr pour restaurer stderr.
    static void setSink(Sink sink);

    static void write(LogLevel level, const char* fmt, ...)
#if defined(__GNUC__)
        __attribute__((format(printf, 2, 3)))
#endif
        ;

    static const char* levelName(LogLevel level);
};

}  // namespace kraft::core

#define KRAFT_LOG_TRACE(...) ::kraft::core::Log::write(::kraft::core::LogLevel::Trace, __VA_ARGS__)
#define KRAFT_LOG_DEBUG(...) ::kraft::core::Log::write(::kraft::core::LogLevel::Debug, __VA_ARGS__)
#define KRAFT_LOG_INFO(...)  ::kraft::core::Log::write(::kraft::core::LogLevel::Info, __VA_ARGS__)
#define KRAFT_LOG_WARN(...)  ::kraft::core::Log::write(::kraft::core::LogLevel::Warn, __VA_ARGS__)
#define KRAFT_LOG_ERROR(...) ::kraft::core::Log::write(::kraft::core::LogLevel::Error, __VA_ARGS__)
