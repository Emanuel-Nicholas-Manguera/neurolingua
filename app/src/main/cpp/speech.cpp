#include <jni.h>
#include <android/asset_manager_jni.h>
#include <algorithm>
#include <cmath>
#include <mutex>
#include <string>
#include <vector>
#include "whisper.h"

namespace {
std::mutex engine_lock;
whisper_context *engine = nullptr;
whisper_vad_context *detector = nullptr;

size_t read_asset(void *ctx, void *out, size_t size) {
    const int count = AAsset_read(static_cast<AAsset *>(ctx), out, size);
    return count > 0 ? static_cast<size_t>(count) : 0;
}
bool at_end(void *ctx) {
    return AAsset_getRemainingLength64(static_cast<AAsset *>(ctx)) == 0;
}
void close_asset(void *ctx) { AAsset_close(static_cast<AAsset *>(ctx)); }

whisper_context *open_model(JNIEnv *env, jobject assets) {
    auto manager = AAssetManager_fromJava(env, assets);
    auto asset = AAssetManager_open(manager, MARIA_MODEL_ASSET, AASSET_MODE_STREAMING);
    if (!asset) return nullptr;
    whisper_model_loader loader{asset, read_asset, at_end, close_asset};
    auto config = whisper_context_default_params();
    config.use_gpu = false;
    return whisper_init_with_params(&loader, config);
}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_neurolingua_mobile_WhisperInput_decode(JNIEnv *env, jclass, jobject assets,
                                                 jshortArray pcm, jstring language) {
    const int count = env->GetArrayLength(pcm);
    if (count < 1 || count > 16000 * 30) return nullptr;
    std::vector<jshort> shorts(count);
    env->GetShortArrayRegion(pcm, 0, count, shorts.data());
    std::vector<float> samples(count);
    std::transform(shorts.begin(), shorts.end(), samples.begin(),
                   [](short value) { return static_cast<float>(value) / 32768.0f; });
    float peak = 0.0f;
    for (float sample : samples) peak = std::max(peak, std::abs(sample));
    if (peak > 0.0f && peak < 0.35f) {
        const float gain = std::min(12.0f, 0.35f / peak);
        for (float &sample : samples) sample *= gain;
    }
    // Allow a short spoken answer to end naturally when Finish recording is tapped immediately.
    samples.resize(std::max<size_t>(2 * WHISPER_SAMPLE_RATE, samples.size() + WHISPER_SAMPLE_RATE / 3), 0.0f);
    const char *utf = env->GetStringUTFChars(language, nullptr);
    if (!utf) return nullptr;
    std::string lang(utf);
    env->ReleaseStringUTFChars(language, utf);

    std::lock_guard<std::mutex> lock(engine_lock);
    if (!detector) {
        auto manager = AAssetManager_fromJava(env, assets);
        auto asset = AAssetManager_open(manager, "ggml-silero-v6.2.0.bin", AASSET_MODE_STREAMING);
        if (!asset) return nullptr;
        whisper_model_loader loader{asset, read_asset, at_end, close_asset};
        auto config = whisper_vad_default_context_params();
        config.use_gpu = false;
        detector = whisper_vad_init_with_params(&loader, config);
        if (!detector) return nullptr;
    }
    auto vad = whisper_vad_default_params();
    vad.threshold = count < 24000 ? 0.70f : 0.50f;
    vad.min_speech_duration_ms = 120;
    auto segments = whisper_vad_segments_from_samples(detector, vad, samples.data(), static_cast<int>(samples.size()));
    if (!segments) return nullptr;
    const int n_segments = whisper_vad_segments_n_segments(segments);
    if (n_segments == 0) {
        whisper_vad_free_segments(segments);
        return env->NewByteArray(0);
    }
    // Silero reports centiseconds. Keep soft onsets and endings, and leave every
    // pause between the first and last words intact, including a later correction.
    const float samples_per_cs = WHISPER_SAMPLE_RATE / 100.0f;
    const int start = std::clamp(static_cast<int>(std::floor(
            whisper_vad_segments_get_segment_t0(segments, 0) * samples_per_cs))
            - WHISPER_SAMPLE_RATE * 15 / 100, 0, count);
    const int end = std::clamp(static_cast<int>(std::ceil(
            whisper_vad_segments_get_segment_t1(segments, n_segments - 1) * samples_per_cs))
            + WHISPER_SAMPLE_RATE / 4, start, count);
    whisper_vad_free_segments(segments);
    if (end <= start) return env->NewByteArray(0);
    if (start > 0) std::move(samples.begin() + start, samples.begin() + end, samples.begin());
    samples.resize(end - start);
    samples.resize(std::max<size_t>(2 * WHISPER_SAMPLE_RATE, samples.size() + WHISPER_SAMPLE_RATE / 3), 0.0f);
    if (!engine) engine = open_model(env, assets);
    if (!engine) return nullptr;
    auto params = whisper_full_default_params(WHISPER_SAMPLING_BEAM_SEARCH);
    params.beam_search.beam_size = 3;
    params.n_threads = 4;
    params.translate = false;
    params.language = lang.c_str();
    params.no_context = true;
    if (lang == "tl") params.initial_prompt =
            "Usapan sa Filipino at English: assessment, last result, hindi, o, po. "
            "Linggo, Lunes, Martes, Miyerkules, Huwebes, Biyernes, Sabado. "
            "Enero, Pebrero, Marso, Abril, Mayo, Hunyo, Hulyo, Agosto, Setyembre, Oktubre, Nobyembre, Disyembre.";
    params.max_tokens = 88;
    params.no_timestamps = true;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.suppress_nst = true;
    params.temperature_inc = 0.0f;
    if (whisper_full(engine, params, samples.data(), static_cast<int>(samples.size())) != 0) return nullptr;
    std::string text;
    for (int i = 0; i < whisper_full_n_segments(engine); ++i) {
        if (whisper_full_get_segment_no_speech_prob(engine, i) < 0.60f) {
            text += whisper_full_get_segment_text(engine, i);
        }
    }
    auto output = env->NewByteArray(static_cast<jsize>(text.size()));
    if (output) env->SetByteArrayRegion(output, 0, static_cast<jsize>(text.size()),
                                         reinterpret_cast<const jbyte *>(text.data()));
    return output;
}
