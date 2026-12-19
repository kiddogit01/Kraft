// Tests unitaires de engine/core (étape 1).

#include <kraft/core/application.h>
#include <kraft/core/clock.h>
#include <kraft/core/config.h>
#include <kraft/core/log.h>

#include <gtest/gtest.h>

#include <cstdio>
#include <string>
#include <vector>

namespace {

using kraft::core::AppConfig;
using kraft::core::Application;
using kraft::core::Clock;
using kraft::core::Log;
using kraft::core::LogLevel;

// --- Log ---------------------------------------------------------------------

TEST(Log, SinkReceivesMessagesAboveLevel) {
    std::vector<std::pair<LogLevel, std::string>> captured;
    Log::setSink([&](LogLevel level, const std::string& msg) {
        captured.emplace_back(level, msg);
    });
    Log::setLevel(LogLevel::Info);

    KRAFT_LOG_DEBUG("ignoré");
    KRAFT_LOG_INFO("visible %d", 42);
    KRAFT_LOG_ERROR("erreur visible");

    ASSERT_EQ(captured.size(), 2u);
    EXPECT_EQ(captured[0].first, LogLevel::Info);
    EXPECT_EQ(captured[0].second, "visible 42");
    EXPECT_EQ(captured[1].first, LogLevel::Error);

    Log::setSink(nullptr);
    Log::setLevel(LogLevel::Info);
}

TEST(Log, LevelFiltering) {
    std::vector<std::string> captured;
    Log::setSink([&](LogLevel, const std::string& msg) { captured.push_back(msg); });
    Log::setLevel(LogLevel::Warn);

    KRAFT_LOG_INFO("non");
    KRAFT_LOG_WARN("oui");

    EXPECT_EQ(captured.size(), 1u);
    EXPECT_EQ(captured[0], "oui");

    Log::setSink(nullptr);
    Log::setLevel(LogLevel::Info);
}

// --- Clock -------------------------------------------------------------------

TEST(Clock, FirstTickHasZeroDelta) {
    Clock clock;
    EXPECT_DOUBLE_EQ(clock.tick(10.0), 0.0);
    EXPECT_EQ(clock.frameIndex(), 1u);
}

TEST(Clock, AccumulatesInjectedTime) {
    Clock clock;
    clock.tick(100.0);
    EXPECT_DOUBLE_EQ(clock.tick(100.5), 0.5);
    EXPECT_DOUBLE_EQ(clock.tick(101.25), 0.75);
    EXPECT_DOUBLE_EQ(clock.elapsedSeconds(), 1.25);
    EXPECT_EQ(clock.frameIndex(), 3u);
}

TEST(Clock, DeltaIsClampedToOneSecond) {
    Clock clock;
    clock.tick(0.0);
    EXPECT_DOUBLE_EQ(clock.tick(30.0), 1.0);  // reprise après pause
}

// --- Config ------------------------------------------------------------------

TEST(Config, SaveLoadRoundTrip) {
    AppConfig original;
    original.appName = "mon-jeu";
    original.width = 1920;
    original.height = 1080;
    original.vsync = false;
    original.headless = true;
    original.headlessFrames = 7;
    original.outputPng = "sortie.png";
    original.backend = "vulkan";

    const std::string path = "test_config_roundtrip.cfg";
    ASSERT_TRUE(original.save(path));

    AppConfig loaded;
    ASSERT_TRUE(loaded.load(path));
    EXPECT_EQ(loaded.appName, original.appName);
    EXPECT_EQ(loaded.width, original.width);
    EXPECT_EQ(loaded.height, original.height);
    EXPECT_EQ(loaded.vsync, original.vsync);
    EXPECT_EQ(loaded.headless, original.headless);
    EXPECT_EQ(loaded.headlessFrames, original.headlessFrames);
    EXPECT_EQ(loaded.outputPng, original.outputPng);
    EXPECT_EQ(loaded.backend, original.backend);

    std::remove(path.c_str());
}

TEST(Config, UnknownKeysAreIgnoredAndMissingFileFails) {
    const std::string path = "test_config_unknown.cfg";
    {
        std::FILE* f = std::fopen(path.c_str(), "w");
        ASSERT_NE(f, nullptr);
        std::fputs("cleInconnue=1\nwidth=800\n", f);
        std::fclose(f);
    }
    AppConfig cfg;
    ASSERT_TRUE(cfg.load(path));
    EXPECT_EQ(cfg.width, 800u);
    EXPECT_EQ(cfg.height, 720u);  // défaut préservé
    std::remove(path.c_str());

    AppConfig other;
    EXPECT_FALSE(other.load("fichier_absent.cfg"));
}

// --- Application --------------------------------------------------------------

class CountingApp final : public Application {
public:
    CountingApp() : Application(AppConfig{}) {}

    int creates = 0;
    int updates = 0;
    int destroys = 0;
    bool failCreate = false;

protected:
    bool onCreate() override {
        ++creates;
        return !failCreate;
    }
    void onUpdate(double) override {
        ++updates;
        if (updates >= 5) {
            requestStop();
        }
    }
    void onDestroy() override { ++destroys; }
};

TEST(Application, RunsLifecycleUntilStop) {
    CountingApp app;
    EXPECT_EQ(app.run(), 0);
    EXPECT_EQ(app.creates, 1);
    EXPECT_EQ(app.updates, 5);
    EXPECT_EQ(app.destroys, 1);
}

TEST(Application, FailedCreateReturnsError) {
    CountingApp app;
    app.failCreate = true;
    EXPECT_EQ(app.run(), 1);
    EXPECT_EQ(app.creates, 1);
    EXPECT_EQ(app.updates, 0);
    EXPECT_EQ(app.destroys, 0);
}

}  // namespace
