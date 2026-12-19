#include "kraft/render/renderer.h"

#include "kraft/core/log.h"

#include <filament/Camera.h>
#include <filament/Engine.h>
#include <filament/IndexBuffer.h>
#include <filament/LightManager.h>
#include <filament/Material.h>
#include <filament/MaterialInstance.h>
#include <filament/RenderableManager.h>
#include <filament/Renderer.h>
#include <filament/Scene.h>
#include <filament/SwapChain.h>
#include <filament/TransformManager.h>
#include <filament/VertexBuffer.h>
#include <filament/View.h>
#include <filament/Viewport.h>

#include <backend/PixelBufferDescriptor.h>
#include <math/mat4.h>
#include <math/vec3.h>
#include <utils/EntityManager.h>

#define STB_IMAGE_WRITE_IMPLEMENTATION
#include <stb_image_write.h>

#include <chrono>
#include <condition_variable>
#include <cstring>
#include <fstream>
#include <mutex>
#include <vector>

#if defined(__linux__)
#include <dlfcn.h>
#endif

namespace kraft::render {
namespace {

using filament::Engine;
using filament::Camera;
using filament::IndexBuffer;
using filament::LightManager;
using filament::Material;
using filament::MaterialInstance;
using filament::RenderableManager;
using filament::Renderer;
using filament::Scene;
using filament::SwapChain;
using filament::VertexAttribute;
using filament::VertexBuffer;
using filament::View;
using filament::math::float3;
using filament::math::mat4f;

filament::backend::Backend toFilamentBackend(Backend backend) {
    switch (backend) {
        case Backend::Vulkan:  return filament::backend::Backend::VULKAN;
        case Backend::OpenGL:  return filament::backend::Backend::OPENGL;
        case Backend::Default: return filament::backend::Backend::DEFAULT;
    }
    return filament::backend::Backend::DEFAULT;
}

// --- Handler d'erreurs X11 (Linux) -------------------------------------------
// PlatformGLX (Filament) tente GL 4.6 → 4.1 : sous Mesa, la tentative 4.6
// (non supportée par llvmpipe) lève une erreur X asynchrone GLXBadFBConfig.
// Sans handler, le handler par défaut de Xlib TERMINE le process avant que
// Filament n'essaie 4.5 (vérifié par tests/glx_probe.c : 4.5 fonctionne).
// On installe donc un handler global (XSetErrorHandler est par processus) qui
// absorbe uniquement cette erreur attendue et délègue les autres au handler
// précédemment installé (souvent le handler Xlib par défaut).
#if defined(__linux__)
// Layout ABI stable de XErrorEvent (Xlib) — évite de dépendre des en-têtes X.
struct XErrorEventABI {
    int type;
    void* display;
    unsigned long resourceid;
    unsigned long serial;
    unsigned char error_code;
    unsigned char major_code;
    unsigned char minor_code;
};

using XErrorHandlerFn = int (*)(void*, void*);
using XGetErrorTextFn = int (*)(void*, int, char*, int);
XErrorHandlerFn previousX11ErrorHandler = nullptr;
XGetErrorTextFn getX11ErrorText = nullptr;

int kraftX11ErrorHandler(void* display, void* event) {
    const auto* ev = static_cast<const XErrorEventABI*>(event);
    char errorName[256] = {};
    if (getX11ErrorText) {
        getX11ErrorText(display, ev->error_code, errorName,
                        static_cast<int>(sizeof(errorName)));
    }
    KRAFT_LOG_WARN("render: erreur X11 %s (code=%u major=%u minor=%u serial=%lu)",
                   errorName[0] ? errorName : "inconnue",
                   static_cast<unsigned>(ev->error_code),
                   static_cast<unsigned>(ev->major_code),
                   static_cast<unsigned>(ev->minor_code), ev->serial);

    // PlatformGLX essaie plusieurs versions ; GLXBadFBConfig pour 4.6 est
    // attendue sur les pilotes plafonnés à 4.5. Ne masquer aucune autre erreur.
    if (std::strcmp(errorName, "GLXBadFBConfig") == 0) {
        return 0;
    }
    return previousX11ErrorHandler ? previousX11ErrorHandler(display, event) : 0;
}

void installX11ErrorHandler() {
    static std::once_flag once;
    std::call_once(once, [] {
        void* lib = dlopen("libX11.so.6", RTLD_LAZY | RTLD_LOCAL);
        if (!lib) {
            return;  // pas de libX11 (headless pur) : rien à protéger
        }
        using SetErrorHandler = XErrorHandlerFn (*)(XErrorHandlerFn);
        auto setter = reinterpret_cast<SetErrorHandler>(dlsym(lib, "XSetErrorHandler"));
        getX11ErrorText = reinterpret_cast<XGetErrorTextFn>(dlsym(lib, "XGetErrorText"));
        if (setter) {
            previousX11ErrorHandler = setter(&kraftX11ErrorHandler);
        }
        // Pas de dlclose : le handler reste installé pour la durée du processus.
    });
}
#else
void installX11ErrorHandler() {}
#endif

// --- Géométrie de démonstration (étape 1) -----------------------------------
// Cube 24 sommets + sol. Données procédurales, aucun asset externe.
// Filament n'a pas d'attribut NORMAL : les normales sont portées par TANGENTS,
// un quaternion (x,y,z,w) encadrant (tangent, bitangent, normale) par face.
// Valeurs générées puis vérifiées contre toTangentFrame() de Filament.

struct VertexPT {  // position + quaternion de normale, entrelacées
    float px, py, pz;
    float qx, qy, qz, qw;
};

const VertexPT kCubeVerts[24] = {
    // +X  q = (0.5, 0.5, 0.5, 0.5)
    { 0.5f,-0.5f,-0.5f,  0.5f, 0.5f, 0.5f, 0.5f},
    { 0.5f, 0.5f,-0.5f,  0.5f, 0.5f, 0.5f, 0.5f},
    { 0.5f, 0.5f, 0.5f,  0.5f, 0.5f, 0.5f, 0.5f},
    { 0.5f,-0.5f, 0.5f,  0.5f, 0.5f, 0.5f, 0.5f},
    // -X  q = (-0.5, -0.5, 0.5, 0.5)
    {-0.5f,-0.5f, 0.5f, -0.5f,-0.5f, 0.5f, 0.5f},
    {-0.5f, 0.5f, 0.5f, -0.5f,-0.5f, 0.5f, 0.5f},
    {-0.5f, 0.5f,-0.5f, -0.5f,-0.5f, 0.5f, 0.5f},
    {-0.5f,-0.5f,-0.5f, -0.5f,-0.5f, 0.5f, 0.5f},
    // +Y  q = (-0.7071068, 0, 0, 0.7071068)
    {-0.5f, 0.5f, 0.5f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    { 0.5f, 0.5f, 0.5f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    { 0.5f, 0.5f,-0.5f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    {-0.5f, 0.5f,-0.5f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    // -Y  q = (0.7071068, 0, 0, 0.7071068)
    {-0.5f,-0.5f,-0.5f,  0.7071068f, 0.f, 0.f, 0.7071068f},
    { 0.5f,-0.5f,-0.5f,  0.7071068f, 0.f, 0.f, 0.7071068f},
    { 0.5f,-0.5f, 0.5f,  0.7071068f, 0.f, 0.f, 0.7071068f},
    {-0.5f,-0.5f, 0.5f,  0.7071068f, 0.f, 0.f, 0.7071068f},
    // +Z  q = (0, 0, 0, 1)
    {-0.5f,-0.5f, 0.5f,  0.f, 0.f, 0.f, 1.f},
    { 0.5f,-0.5f, 0.5f,  0.f, 0.f, 0.f, 1.f},
    { 0.5f, 0.5f, 0.5f,  0.f, 0.f, 0.f, 1.f},
    {-0.5f, 0.5f, 0.5f,  0.f, 0.f, 0.f, 1.f},
    // -Z  q = (1, 0, 0, 0)
    { 0.5f,-0.5f,-0.5f,  1.f, 0.f, 0.f, 0.f},
    {-0.5f,-0.5f,-0.5f,  1.f, 0.f, 0.f, 0.f},
    {-0.5f, 0.5f,-0.5f,  1.f, 0.f, 0.f, 0.f},
    { 0.5f, 0.5f,-0.5f,  1.f, 0.f, 0.f, 0.f},
};

const std::uint16_t kCubeIdx[36] = {
    0,1,2, 0,2,3,   4,5,6, 4,6,7,   8,9,10, 8,10,11,
    12,13,14, 12,14,15,  16,17,18, 16,18,19,  20,21,22, 20,22,23,
};

const VertexPT kGroundVerts[4] = {
    {-20.0f,-0.5f, 20.0f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    { 20.0f,-0.5f, 20.0f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    { 20.0f,-0.5f,-20.0f, -0.7071068f, 0.f, 0.f, 0.7071068f},
    {-20.0f,-0.5f,-20.0f, -0.7071068f, 0.f, 0.f, 0.7071068f},
};
const std::uint16_t kGroundIdx[6] = {0,1,2, 0,2,3};

std::vector<std::uint8_t> readBinaryFile(const std::string& path) {
    std::ifstream in(path, std::ios::binary | std::ios::ate);
    if (!in) {
        return {};
    }
    const auto size = in.tellg();
    in.seekg(0);
    std::vector<std::uint8_t> data(static_cast<std::size_t>(size));
    if (!in.read(reinterpret_cast<char*>(data.data()), size)) {
        return {};
    }
    return data;
}

// --- Implémentation Filament -------------------------------------------------

class FilamentRenderer final : public IRenderer {
public:
    bool init(const RendererConfig& config) override {
        config_ = config;
        installX11ErrorHandler();
        if (!config_.headless && config_.nativeWindow == nullptr) {
            KRAFT_LOG_ERROR("render: nativeWindow requis hors mode headless");
            return false;
        }
        if (config_.materialPath.empty()) {
            KRAFT_LOG_ERROR("render: materialPath (.filamat) requis");
            return false;
        }

        engine_ = Engine::create(toFilamentBackend(config_.backend));
        if (!engine_) {
            KRAFT_LOG_ERROR("render: Engine::create a échoué (backend=%s)",
                            config_.backend == Backend::Vulkan ? "vulkan" :
                            config_.backend == Backend::OpenGL ? "opengl" : "default");
            return false;
        }
        renderer_ = engine_->createRenderer();
        swapChain_ = config_.headless
                ? engine_->createSwapChain(config_.width, config_.height)
                : engine_->createSwapChain(config_.nativeWindow);
        if (!swapChain_) {
            KRAFT_LOG_ERROR("render: création du swapchain échouée");
            shutdown();
            return false;
        }

        if (!createScene()) {
            shutdown();
            return false;
        }

        Renderer::ClearOptions clear;
        clear.clearColor = {0.07, 0.08, 0.10, 1.0};
        clear.clear = true;
        clear.discard = true;
        renderer_->setClearOptions(clear);

        KRAFT_LOG_INFO("render: initialisé (%ux%u, backend=%s, mode=%s)", config_.width,
                       config_.height, backendName(), config_.headless ? "headless" : "fenêtre");
        inited_ = true;
        return true;
    }

    void renderFrame(double timeSeconds) override {
        if (!inited_) {
            return;
        }
        // Animation : rotation du cube.
        auto& tcm = engine_->getTransformManager();
        tcm.setTransform(tcm.getInstance(cube_), mat4f::rotation(static_cast<float>(timeSeconds),
                                                                 float3{0, 1, 0}));
        if (renderer_->beginFrame(swapChain_)) {
            renderer_->render(view_);
            renderer_->endFrame();
        }
    }

    bool capturePng(const std::string& path) override {
        if (!inited_) {
            return false;
        }
        const std::uint32_t w = config_.width;
        const std::uint32_t h = config_.height;

        struct CaptureCtx {
            std::vector<std::uint8_t>* pixels;
            std::mutex* mutex;
            std::condition_variable* cv;
            bool* done;
        };

        auto* pixels = new std::vector<std::uint8_t>(std::size_t(w) * h * 3, 0);
        std::mutex mutex;
        std::condition_variable cv;
        bool done = false;
        auto* ctx = new CaptureCtx{pixels, &mutex, &cv, &done};

        filament::backend::PixelBufferDescriptor buffer(
                pixels->data(), pixels->size(),
                filament::backend::PixelBufferDescriptor::PixelDataFormat::RGB,
                filament::backend::PixelBufferDescriptor::PixelDataType::UBYTE,
                [](void* data, std::size_t, void* user) {
                    auto* c = static_cast<CaptureCtx*>(user);
                    {
                        std::lock_guard<std::mutex> lock(*c->mutex);
                        *c->done = true;
                    }
                    c->cv->notify_one();
                    delete c;
                },
                ctx);

        bool issued = false;
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(20);
        while (!done && std::chrono::steady_clock::now() < deadline) {
            if (renderer_->beginFrame(swapChain_)) {
                renderer_->render(view_);
                if (!issued) {
                    renderer_->readPixels(0, 0, w, h, std::move(buffer));
                    issued = true;
                }
                renderer_->endFrame();
            }
            std::unique_lock<std::mutex> lock(mutex);
            cv.wait_for(lock, std::chrono::milliseconds(50), [&] { return done; });
        }

        if (!issued || !done) {
            KRAFT_LOG_ERROR("render: capturePng timeout/échec (issued=%d)", issued ? 1 : 0);
            if (!issued) {
                delete ctx;   // le callback ne sera jamais invoqué
                delete pixels;
            } else {
                // le buffer est en cours de lecture côté driver : ne pas libérer prématurément
            }
            return false;
        }

        // Vérifié empiriquement (capture + orientation de l'éclairage) : le backend
        // Vulkan de Filament renvoie les lignes du haut vers le bas, prêt pour le PNG.
        const std::size_t rowSize = std::size_t(w) * 3;
        const bool written = stbi_write_png(path.c_str(), static_cast<int>(w),
                                            static_cast<int>(h), 3, pixels->data(),
                                            static_cast<int>(rowSize)) != 0;
        delete pixels;
        if (!written) {
            KRAFT_LOG_ERROR("render: écriture PNG impossible : %s", path.c_str());
            return false;
        }
        KRAFT_LOG_INFO("render: capture écrite → %s (%ux%u)", path.c_str(), w, h);
        return true;
    }

    void shutdown() override {
        if (!engine_) {
            return;
        }
        if (view_) { engine_->destroy(view_); view_ = nullptr; }
        if (scene_) { engine_->destroy(scene_); scene_ = nullptr; }
        if (renderer_) { engine_->destroy(renderer_); renderer_ = nullptr; }
        if (swapChain_) { engine_->destroy(swapChain_); swapChain_ = nullptr; }

        auto& em = utils::EntityManager::get();
        if (cube_.isNull() == false) { engine_->destroy(cube_); em.destroy(cube_); cube_ = {}; }
        if (ground_.isNull() == false) { engine_->destroy(ground_); em.destroy(ground_); ground_ = {}; }
        if (light_.isNull() == false) { engine_->destroy(light_); em.destroy(light_); light_ = {}; }
        if (fillLight_.isNull() == false) { engine_->destroy(fillLight_); em.destroy(fillLight_); fillLight_ = {}; }
        if (cameraEntity_.isNull() == false) {
            engine_->destroyCameraComponent(cameraEntity_);
            em.destroy(cameraEntity_);
            cameraEntity_ = {};
        }

        for (MaterialInstance* mi : {cubeMi_, groundMi_}) {
            if (mi) { engine_->destroy(mi); }
        }
        cubeMi_ = groundMi_ = nullptr;
        if (material_) { engine_->destroy(material_); material_ = nullptr; }
        for (VertexBuffer* vb : {cubeVb_, groundVb_}) {
            if (vb) { engine_->destroy(vb); }
        }
        cubeVb_ = groundVb_ = nullptr;
        for (IndexBuffer* ib : {cubeIb_, groundIb_}) {
            if (ib) { engine_->destroy(ib); }
        }
        cubeIb_ = groundIb_ = nullptr;

        Engine::destroy(engine_);
        engine_ = nullptr;
        inited_ = false;
        KRAFT_LOG_INFO("render: arrêté et libéré");
    }

    const char* backendName() const override {
        if (!engine_) {
            return "none";
        }
        switch (engine_->getBackend()) {
            case Engine::Backend::VULKAN: return "vulkan";
            case Engine::Backend::OPENGL: return "opengl";
            case Engine::Backend::METAL:  return "metal";
            default: return "default";
        }
    }

private:
    bool createScene() {
        // Matériau compilé (matc) chargé depuis le disque.
        const auto package = readBinaryFile(config_.materialPath);
        if (package.empty()) {
            KRAFT_LOG_ERROR("render: matériau introuvable : %s", config_.materialPath.c_str());
            return false;
        }
        material_ = Material::Builder().package(package.data(), package.size()).build(*engine_);
        if (!material_) {
            KRAFT_LOG_ERROR("render: Material::Builder a échoué");
            return false;
        }
        cubeMi_ = material_->createInstance();
        cubeMi_->setParameter("baseColor", float3{0.85f, 0.55f, 0.25f});
        cubeMi_->setParameter("metallic", 0.6f);
        cubeMi_->setParameter("roughness", 0.35f);
        groundMi_ = material_->createInstance();
        groundMi_->setParameter("baseColor", float3{0.45f, 0.45f, 0.48f});
        groundMi_->setParameter("metallic", 0.0f);
        groundMi_->setParameter("roughness", 0.85f);

        // Buffers de géométrie.
        cubeVb_ = VertexBuffer::Builder()
                          .vertexCount(24)
                          .bufferCount(1)
                          .attribute(VertexAttribute::POSITION, 0,
                                     VertexBuffer::AttributeType::FLOAT3, 0, sizeof(VertexPT))
                          .attribute(VertexAttribute::TANGENTS, 0,
                                     VertexBuffer::AttributeType::FLOAT4, 12, sizeof(VertexPT))
                          .build(*engine_);
        cubeVb_->setBufferAt(*engine_, 0,
                             filament::backend::BufferDescriptor(kCubeVerts, sizeof(kCubeVerts)));
        cubeIb_ = IndexBuffer::Builder()
                          .indexCount(36)
                          .bufferType(IndexBuffer::IndexType::USHORT)
                          .build(*engine_);
        cubeIb_->setBuffer(*engine_,
                           filament::backend::BufferDescriptor(kCubeIdx, sizeof(kCubeIdx)));

        groundVb_ = VertexBuffer::Builder()
                            .vertexCount(4)
                            .bufferCount(1)
                            .attribute(VertexAttribute::POSITION, 0,
                                       VertexBuffer::AttributeType::FLOAT3, 0, sizeof(VertexPT))
                            .attribute(VertexAttribute::TANGENTS, 0,
                                       VertexBuffer::AttributeType::FLOAT4, 12, sizeof(VertexPT))
                            .build(*engine_);
        groundVb_->setBufferAt(*engine_, 0,
                               filament::backend::BufferDescriptor(kGroundVerts,
                                                                   sizeof(kGroundVerts)));
        groundIb_ = IndexBuffer::Builder()
                            .indexCount(6)
                            .bufferType(IndexBuffer::IndexType::USHORT)
                            .build(*engine_);
        groundIb_->setBuffer(*engine_,
                             filament::backend::BufferDescriptor(kGroundIdx, sizeof(kGroundIdx)));

        // Entités scène.
        auto& em = utils::EntityManager::get();
        cube_ = em.create();
        ground_ = em.create();

        RenderableManager::Builder(1)
                .boundingBox({{-1, -1, -1}, {1, 1, 1}})
                .material(0, cubeMi_)
                .geometry(0, RenderableManager::PrimitiveType::TRIANGLES, cubeVb_, cubeIb_, 0, 36)
                .castShadows(true)
                .receiveShadows(true)
                .build(*engine_, cube_);

        RenderableManager::Builder(1)
                .boundingBox({{-20, -1, -20}, {20, 0, 20}})
                .material(0, groundMi_)
                .geometry(0, RenderableManager::PrimitiveType::TRIANGLES, groundVb_, groundIb_, 0, 6)
                .castShadows(false)
                .receiveShadows(true)
                .build(*engine_, ground_);

        scene_ = engine_->createScene();
        scene_->addEntity(cube_);
        scene_->addEntity(ground_);

        // Lumière principale (soleil, ombres) + remplissage (sans ombres) en l'absence d'IBL.
        light_ = em.create();
        LightManager::Builder(LightManager::Type::SUN)
                .color({0.98f, 0.92f, 0.89f})
                .intensity(110000.0f)
                .direction({-0.6f, -1.0f, -0.35f})
                .castShadows(true)
                .build(*engine_, light_);
        scene_->addEntity(light_);

        fillLight_ = em.create();
        LightManager::Builder(LightManager::Type::SUN)
                .color({0.55f, 0.62f, 0.75f})
                .intensity(25000.0f)
                .direction({0.7f, -0.3f, 0.6f})
                .castShadows(false)
                .build(*engine_, fillLight_);
        scene_->addEntity(fillLight_);

        // Caméra.
        cameraEntity_ = em.create();
        camera_ = engine_->createCamera(cameraEntity_);
        camera_->setProjection(45.0, static_cast<double>(config_.width) /
                                            static_cast<double>(config_.height),
                               0.1, 100.0, Camera::Fov::VERTICAL);
        camera_->lookAt({2.4, 1.7, 2.4}, {0.0, 0.0, 0.0}, {0.0, 1.0, 0.0});

        view_ = engine_->createView();
        view_->setCamera(camera_);
        view_->setScene(scene_);
        view_->setViewport({0, 0, config_.width, config_.height});
        return true;
    }

    RendererConfig config_;
    bool inited_ = false;

    Engine* engine_ = nullptr;
    Renderer* renderer_ = nullptr;
    SwapChain* swapChain_ = nullptr;
    Scene* scene_ = nullptr;
    View* view_ = nullptr;
    Camera* camera_ = nullptr;

    Material* material_ = nullptr;
    MaterialInstance* cubeMi_ = nullptr;
    MaterialInstance* groundMi_ = nullptr;
    VertexBuffer* cubeVb_ = nullptr;
    VertexBuffer* groundVb_ = nullptr;
    IndexBuffer* cubeIb_ = nullptr;
    IndexBuffer* groundIb_ = nullptr;

    utils::Entity cameraEntity_;
    utils::Entity cube_;
    utils::Entity ground_;
    utils::Entity light_;
    utils::Entity fillLight_;
};

}  // namespace

std::unique_ptr<IRenderer> createRenderer() {
    return std::make_unique<FilamentRenderer>();
}

}  // namespace kraft::render
