#include <jni.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <cmath>
#include <limits>
#include <memory>
#include <sstream>
#include <string>
#include <vector>
#include "kaldi-decoder/csrc/faster-decoder.h"

namespace {
constexpr int phones = 48;
using Graph = fst::VectorFst<fst::StdArc>;

class Scores final : public kaldi_decoder::DecodableInterface {
public:
    explicit Scores(const std::vector<float>& values) : data(values) {}
    float LogLikelihood(int32_t frame, int32_t label) override {
        return 0.7f * data.at(static_cast<size_t>(frame) * phones + label - 1);
    }
    int32_t NumFramesReady() const override { return static_cast<int32_t>(data.size() / phones); }
    bool IsLastFrame(int32_t frame) const override { return frame == NumFramesReady() - 1; }
    int32_t NumIndices() const override { return phones; }
private:
    const std::vector<float>& data;
};

std::unique_ptr<Graph> readGraph(AAssetManager* manager, const char* name) {
    std::unique_ptr<AAsset, decltype(&AAsset_close)> asset(
        AAssetManager_open(manager, name, AASSET_MODE_BUFFER), AAsset_close);
    if (!asset) return nullptr;
    const auto data = static_cast<const char*>(AAsset_getBuffer(asset.get()));
    if (!data) return nullptr;
    std::istringstream stream(std::string(data, AAsset_getLength(asset.get())));
    return std::unique_ptr<Graph>(Graph::Read(stream, fst::FstReadOptions(name)));
}

// All calls are serialized by VoiceDecoder. The original search is also used as the open-vocabulary competitor.
std::unique_ptr<Graph> general;
struct ContextGraphs { std::unique_ptr<Graph> phrases, others; };
ContextGraphs daypart, region;

struct Path {
    std::vector<jint> words;
    float cost = std::numeric_limits<float>::infinity();
};

Path search(const Graph& graph, Scores& input, bool focused, bool requireFinal) {
    kaldi_decoder::FasterDecoderOptions opts;
    opts.beam = focused ? 36.0f : 12.0f;
    opts.max_active = focused ? 1800 : 160;
    opts.min_active = focused ? 20 : 12;
    kaldi_decoder::FasterDecoder decoder(graph, opts);
    decoder.Decode(&input);
    Path path;
    fst::VectorFst<fst::LatticeArc> best;
    if ((requireFinal && !decoder.ReachedFinal()) || !decoder.GetBestPath(&best)) return path;
    float cost = 0;
    for (auto state = best.Start(); state != fst::kNoStateId;) {
        fst::ArcIterator<decltype(best)> arcs(best, state);
        if (arcs.Done()) {
            auto finalWeight = best.Final(state);
            path.cost = cost + finalWeight.Value1() + finalWeight.Value2();
            break;
        }
        const auto& arc = arcs.Value();
        if (arc.olabel) path.words.push_back(arc.olabel);
        cost += arc.weight.Value1() + arc.weight.Value2();
        state = arc.nextstate;
    }
    return path;
}

jintArray ids(JNIEnv* env, const std::vector<jint>& words) {
    auto result = env->NewIntArray(static_cast<jsize>(words.size()));
    if (result && !words.empty()) env->SetIntArrayRegion(result, 0, static_cast<jsize>(words.size()), words.data());
    return result;
}
} // namespace

extern "C" JNIEXPORT jintArray JNICALL
Java_app_neurolingua_mobile_VoiceDecoder_decodeWords(JNIEnv* env, jclass, jobject assets, jfloatArray scores) {
    try {
        if (!general) general = readGraph(AAssetManager_fromJava(env, assets), "words.fst");
        if (!general) return nullptr;
        const auto length = env->GetArrayLength(scores);
        if (length <= 0 || length % phones != 0) return nullptr;
        std::vector<float> values(length);
        env->GetFloatArrayRegion(scores, 0, length, values.data());
        if (env->ExceptionCheck()) return nullptr;
        Scores input(values);
        return ids(env, search(*general, input, false, false).words);
    } catch (const std::exception& e) {
        __android_log_print(ANDROID_LOG_ERROR, "Part1Speech", "Could not decode speech: %s", e.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jintArray JNICALL
Java_app_neurolingua_mobile_VoiceDecoder_matchOrientation(JNIEnv* env, jclass, jobject assets,
        jfloatArray scores, jboolean isRegion, jfloatArray margins) {
    try {
        auto* manager = AAssetManager_fromJava(env, assets);
        auto& context = isRegion ? region : daypart;
        const std::string prefix = isRegion ? "orientation-speech/region" : "orientation-speech/daypart";
        if (!context.phrases) context.phrases = readGraph(manager, (prefix + ".fst").c_str());
        if (!context.others) context.others = readGraph(manager, (prefix + "-other.fst").c_str());
        if (!general || !context.phrases || !context.others || env->GetArrayLength(margins) != 2) return nullptr;
        const auto n = env->GetArrayLength(scores);
        if (!n || n % phones) return nullptr;
        std::vector<float> values(n);
        env->GetFloatArrayRegion(scores, 0, n, values.data());
        if (env->ExceptionCheck()) return nullptr;
        Scores input(values);
        auto open = search(*general, input, false, true);
        auto phrase = search(*context.phrases, input, true, true);
        auto other = search(*context.others, input, true, true);
        if (phrase.words.size() != 1 || !std::isfinite(phrase.cost) || !std::isfinite(other.cost)
                || !std::isfinite(open.cost)) return ids(env, {});
        const jfloat differences[] = {open.cost - phrase.cost, other.cost - phrase.cost};
        env->SetFloatArrayRegion(margins, 0, 2, differences);
        open.words.insert(open.words.begin(), phrase.words.front());
        return ids(env, open.words);
    } catch (const std::exception& e) {
        __android_log_print(ANDROID_LOG_ERROR, "Part1Speech", "Could not compare orientation speech: %s", e.what());
        return nullptr;
    }
}
