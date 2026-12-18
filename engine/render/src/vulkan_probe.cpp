#include "kraft/render/renderer.h"

#include <dlfcn.h>

#include <cstdint>

namespace kraft::render {
namespace {

// Minimal Vulkan bootstrap : on charge le loader (libvulkan.so.1) et on tente de créer
// une instance. Sans loader ou sans ICD (pilote logiciel ou matériel), ça échoue proprement.
struct VkInstanceCreateInfoLite {
    std::uint32_t sType;      // VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO = 1
    const void* pNext;
    std::uint32_t flags;
    const void* pApplicationInfo;
    std::uint32_t enabledLayerCount;
    const char* const* ppEnabledLayerNames;
    std::uint32_t enabledExtensionCount;
    const char* const* ppEnabledExtensionNames;
};

}  // namespace

bool isVulkanAvailable() {
    void* loader = dlopen("libvulkan.so.1", RTLD_NOW | RTLD_LOCAL);
    if (!loader) {
        loader = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    }
    if (!loader) {
        return false;
    }

    using CreateFn = int (*)(const VkInstanceCreateInfoLite*, const void*, void**);
    using DestroyFn = void (*)(void*, const void*);
    auto create = reinterpret_cast<CreateFn>(dlsym(loader, "vkCreateInstance"));
    auto destroy = reinterpret_cast<DestroyFn>(dlsym(loader, "vkDestroyInstance"));
    if (!create || !destroy) {
        dlclose(loader);
        return false;
    }

    VkInstanceCreateInfoLite info{};
    info.sType = 1;  // VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO
    void* instance = nullptr;
    const int result = create(&info, nullptr, &instance);
    const bool ok = (result == 0) && (instance != nullptr);
    if (ok) {
        destroy(instance, nullptr);
    }
    dlclose(loader);
    return ok;
}

}  // namespace kraft::render
