#include <kraft/play/session.h>

#include <algorithm>
#include <cstddef>
#include <utility>

namespace kraft::play {
namespace {

constexpr std::size_t kMaxDiagnosticBytes = 8u * 1024u;

}  // namespace

PlaySession::PlaySession(scene::Project project)
    : project_(std::move(project)), scripts_(project_.scene) {}

std::unique_ptr<PlaySession> PlaySession::create(std::string_view projectJson, std::string* error) {
    scene::Project project;
    if (!scene::Project::fromJson(projectJson, project, error)) return nullptr;

    std::unique_ptr<PlaySession> session(new PlaySession(std::move(project)));
    std::vector<scripting::ScriptError> scriptErrors;
    static_cast<void>(session->scripts_.start(&scriptErrors));
    for (auto& scriptError : scriptErrors) {
        if (session->pendingScriptErrors_.size() >= kMaxDiagnosticBytes) break;
        session->pendingScriptErrors_.push_back(std::move(scriptError));
    }
    return session;
}

std::vector<TransformUpdate> PlaySession::step(double deltaSeconds) {
    std::vector<scripting::ScriptError> scriptErrors;
    static_cast<void>(scripts_.update(deltaSeconds, &scriptErrors));
    for (auto& scriptError : scriptErrors) {
        if (pendingScriptErrors_.size() >= kMaxDiagnosticBytes) break;
        pendingScriptErrors_.push_back(std::move(scriptError));
    }

    static_cast<void>(physics_.step(project_.scene, deltaSeconds));

    const auto& objects = project_.scene.objects();
    std::vector<TransformUpdate> updates;
    updates.reserve(objects.size());
    for (const auto& object : objects) {
        updates.push_back(TransformUpdate{
            object.id,
            object.transform.position,
            object.transform.rotationDegrees,
            object.transform.scale,
        });
    }
    return updates;
}

std::vector<scripting::ScriptError> PlaySession::takeScriptErrors() {
    return std::exchange(pendingScriptErrors_, std::vector<scripting::ScriptError>{});
}

}  // namespace kraft::play
