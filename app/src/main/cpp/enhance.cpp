// The phone side: opens the model from the app, runs it on the graphics chip when there is one,
// and on the processor when there is not or when the graphics chip fails.
#include <jni.h>
#include <android/asset_manager_jni.h>
#include <android/bitmap.h>
#include <memory>
#include <string>
#include "gpu.h"
#include "clean.h"
#include "tiler.h"

// ncnn's shader compiler (glslang) was built with a newer C++ library than the NDK ships.
// It needs this one small hashing function, which the older library lacks. Any consistent hash works.
namespace std { inline namespace __ndk1 {
size_t __hash_memory(const void* data, size_t size) noexcept {
    const unsigned char* p = static_cast<const unsigned char*>(data);
    size_t h = 1469598103934665603ULL;
    for (size_t i = 0; i < size; i++) { h ^= p[i]; h *= 1099511628211ULL; }
    return h;
}
} }

static bool open_model(ncnn::Net& net, AAssetManager* am, const std::string& name, bool gpu) {
    net.opt.use_vulkan_compute = gpu;
    if (gpu) net.set_vulkan_device(0);
    return net.load_param(am, (name + ".param").c_str()) == 0 && net.load_model(am, (name + ".bin").c_str()) == 0;
}

// Returns 0 done, 1 stopped, -1 failed, -2 bad picture, -3 model missing.
extern "C" JNIEXPORT jint JNICALL
Java_com_blackout_gallery_enhance_Upscaler_nativeRun(JNIEnv* env, jobject, jobject assets, jstring model,
                                                    jobject src, jobject dst, jint scale, jint cleanLevel, jboolean tryGpu, jobject progress) {
    AndroidBitmapInfo si, di;
    if (AndroidBitmap_getInfo(env, src, &si) < 0 || AndroidBitmap_getInfo(env, dst, &di) < 0) return -2;
    if (si.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || di.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return -2;
    if ((scale != 2 && scale != 4) || di.width != si.width * scale || di.height != si.height * scale) return -2;

    const char* chars = env->GetStringUTFChars(model, nullptr);
    std::string name(chars);
    env->ReleaseStringUTFChars(model, chars);
    AAssetManager* am = AAssetManager_fromJava(env, assets);

    jclass cls = env->GetObjectClass(progress);
    jmethodID step = env->GetMethodID(cls, "step", "(II)Z");
    if (!step) return -2;
    auto report = [&](int done, int total) {
        bool go = env->CallBooleanMethod(progress, step, done, total) == JNI_TRUE;
        if (env->ExceptionCheck()) { env->ExceptionClear(); return false; }
        return go;
    };

    void *sp = nullptr, *dp = nullptr;
    if (AndroidBitmap_lockPixels(env, src, &sp) < 0) return -2;
    if (AndroidBitmap_lockPixels(env, dst, &dp) < 0) { AndroidBitmap_unlockPixels(env, src); return -2; }

    clean::apply((uint8_t*)sp, si.width, si.height, si.stride, cleanLevel);   // src is the app's own copy

    bool gpu = false;
    if (tryGpu) { ncnn::create_gpu_instance(); gpu = ncnn::get_gpu_count() > 0; }
    int result = -3;
    {
        auto net = std::make_unique<ncnn::Net>();
        if (open_model(*net, am, name, gpu)) {
            result = upscale(*net, (const uint8_t*)sp, si.width, si.height, si.stride, (uint8_t*)dp, di.stride, scale, report);
        }
        if (result < 0 && result != -3 && gpu) {   // the graphics chip failed: try again on the processor
            net = std::make_unique<ncnn::Net>();
            result = open_model(*net, am, name, false)
                         ? upscale(*net, (const uint8_t*)sp, si.width, si.height, si.stride, (uint8_t*)dp, di.stride, scale, report)
                         : -3;
        }
    }
    if (tryGpu) ncnn::destroy_gpu_instance();
    AndroidBitmap_unlockPixels(env, dst);
    AndroidBitmap_unlockPixels(env, src);
    return result;
}
