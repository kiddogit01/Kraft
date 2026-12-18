// Test de rendu hors écran (étape 1) : vérifie que la scène de démonstration
// produit réellement des pixels non uniformes via le backend Vulkan.
//
// Sans Vulkan utilisable (loader ou ICD absent), le test est SKIPPÉ — il ne ment pas :
// il ne valide le rendu que quand un backend logiciel ou matériel est disponible.

#include <kraft/render/renderer.h>

#include <gtest/gtest.h>

#define STB_IMAGE_IMPLEMENTATION
#include <stb_image.h>

#include <cstdio>
#include <string>

#ifndef KRAFT_TEST_MATERIAL_PATH
#define KRAFT_TEST_MATERIAL_PATH ""
#endif
#ifndef KRAFT_TEST_PNG_PATH
#define KRAFT_TEST_PNG_PATH "test_offscreen.png"
#endif

namespace {

using kraft::render::Backend;
using kraft::render::RendererConfig;

TEST(RenderOffscreen, CubeSceneProducesNonUniformFrame) {
    if (!kraft::render::isVulkanAvailable()) {
        GTEST_SKIP() << "Vulkan indisponible (pas de loader/ICD) — test de rendu non exécuté";
    }

    RendererConfig config;
    config.headless = true;
    config.width = 320;
    config.height = 180;
    config.backend = Backend::Vulkan;
    config.materialPath = KRAFT_TEST_MATERIAL_PATH;

    auto renderer = kraft::render::createRenderer();
    ASSERT_TRUE(renderer->init(config)) << "initialisation du renderer headless échouée";

    for (int i = 0; i < 10; ++i) {
        renderer->renderFrame(i * 0.05);
    }

    const std::string pngPath = KRAFT_TEST_PNG_PATH;
    ASSERT_TRUE(renderer->capturePng(pngPath)) << "capture PNG échouée";
    renderer->shutdown();

    int width = 0;
    int height = 0;
    int channels = 0;
    unsigned char* pixels =
            stbi_load(pngPath.c_str(), &width, &height, &channels, 3);
    ASSERT_NE(pixels, nullptr) << "PNG illisible : " << pngPath;
    EXPECT_EQ(width, 320);
    EXPECT_EQ(height, 180);

    // La scène (cube clair + sol + fond sombre) doit produire un contraste net :
    // on mesure l'écart de luminance min/max sur l'image.
    unsigned char lo = 255;
    unsigned char hi = 0;
    const std::size_t count = static_cast<std::size_t>(width) * height * 3;
    for (std::size_t i = 0; i < count; ++i) {
        lo = pixels[i] < lo ? pixels[i] : lo;
        hi = pixels[i] > hi ? pixels[i] : hi;
    }
    stbi_image_free(pixels);

    EXPECT_GE(static_cast<int>(hi) - static_cast<int>(lo), 40)
            << "image quasi uniforme : la scène ne semble pas rendue (lo="
            << static_cast<int>(lo) << ", hi=" << static_cast<int>(hi) << ")";
    // Le PNG est conservé (KRAFT_TEST_PNG_PATH) comme preuve visuelle du rendu.
}

}  // namespace
