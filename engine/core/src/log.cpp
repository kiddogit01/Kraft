#include "kraft/core/log.h"

#include <cstdarg>
#include <cstdio>
#include <ctime>

namespace kraft::core {
namespace {

struct LogState {
    std::mutex mutex;
    LogLevel minLevel = LogLevel::Info;
    Log::Sink sink;  // vide = stderr
};

LogState& state() {
    static LogState s;
    return s;
}

}  // namespace

void Log::setLevel(LogLevel level) {
    std::lock_guard<std::mutex> lock(state().mutex);
    state().minLevel = level;
}

LogLevel Log::level() {
    std::lock_guard<std::mutex> lock(state().mutex);
    return state().minLevel;
}

void Log::setSink(Sink sink) {
    std::lock_guard<std::mutex> lock(state().mutex);
    state().sink = std::move(sink);
}

const char* Log::levelName(LogLevel level) {
    switch (level) {
        case LogLevel::Trace: return "TRACE";
        case LogLevel::Debug: return "DEBUG";
        case LogLevel::Info:  return "INFO";
        case LogLevel::Warn:  return "WARN";
        case LogLevel::Error: return "ERROR";
    }
    return "?";
}

void Log::write(LogLevel level, const char* fmt, ...) {
    LogState& s = state();
    std::lock_guard<std::mutex> lock(s.mutex);
    if (level < s.minLevel) {
        return;
    }

    char message[1024];
    va_list args;
    va_start(args, fmt);
    std::vsnprintf(message, sizeof(message), fmt, args);
    va_end(args);

    if (s.sink) {
        s.sink(level, message);
        return;
    }

    std::time_t now = std::time(nullptr);
    std::tm tm_buf{};
    localtime_r(&now, &tm_buf);
    char timestamp[32];
    std::strftime(timestamp, sizeof(timestamp), "%H:%M:%S", &tm_buf);
    std::fprintf(stderr, "[%s] [%s] %s\n", timestamp, levelName(level), message);
}

}  // namespace kraft::core
