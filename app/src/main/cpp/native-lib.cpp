#include <jni.h>
#include <oboe/Oboe.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <cstring>
#include <vector>
#include <atomic>
#include <cmath>
#include <algorithm>


// ---------------------------------------------------------------------------
// Callback audio : joue un sample chargé en mémoire
// ---------------------------------------------------------------------------
class SamplePlayer : public oboe::AudioStreamCallback {
public:
    static constexpr int32_t kMaxSteps = 32;

    oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream *stream,
            void *audioData,
            int32_t numFrames) override {

        auto *outputBuffer = static_cast<float *>(audioData);
        int32_t channels = stream->getChannelCount();

        for (int32_t frame = 0; frame < numFrames; frame++) {

            if (patternModeEnabled && framesPerStep > 0) {

                // Mode séquenceur pas à pas :
                // on avance case par case.
                currentStepFrameCounter++;

                if (currentStepFrameCounter >= framesPerStep) {
                    currentStepFrameCounter = 0;

                    int32_t total = numSteps.load();

                    if (total > 0) {
                        int32_t next =
                                (currentStepIndex.load() + 1) % total;

                        currentStepIndex = next;

                        if (next >= 0 &&
                            next < kMaxSteps &&
                            stepActive[next].load()) {

                            // La case est active :
                            // on rejoue le son depuis le début.
                            position = 0;
                        }
                    }
                }

            } else if (loopEnabled &&
                       framesPerBeat > 0 &&
                       channels > 0) {

                // Mode boucle simple à la vitesse du BPM.
                int32_t framesPlayed = position / channels;

                if (framesPlayed >= framesPerBeat) {
                    position = 0;
                }
            }

            for (int32_t ch = 0; ch < channels; ch++) {

                if (position < (int32_t) samples.size()) {
                    outputBuffer[frame * channels + ch] =
                            samples[position];

                    position++;
                } else {
                    outputBuffer[frame * channels + ch] = 0.0f;
                }
            }
        }

        return oboe::DataCallbackResult::Continue;
    }

    std::vector<float> samples;

    std::atomic<int32_t> position{0};

    int32_t sampleRate = 48000;
    int32_t channelCount = 1;

    // --- Boucle simple ---
    std::atomic<bool> loopEnabled{false};
    std::atomic<int32_t> framesPerBeat{0};

    // --- Séquenceur pas à pas ---
    std::atomic<bool> patternModeEnabled{false};
    std::atomic<int32_t> stepsPerGroup{3};
    std::atomic<int32_t> numSteps{6};
    std::atomic<int32_t> framesPerStep{0};
    std::atomic<int32_t> currentStepFrameCounter{0};
    std::atomic<int32_t> currentStepIndex{-1};

    std::atomic<bool> stepActive[kMaxSteps];
};


static oboe::AudioStream *stream = nullptr;
static SamplePlayer callback;

static std::atomic<int32_t> currentBpm{120};


// ---------------------------------------------------------------------------
// Recalcule les frames par battement / par pas
// ---------------------------------------------------------------------------
static void updateFramesPerBeat() {

    int32_t bpm = currentBpm.load();

    if (bpm > 0 && callback.sampleRate > 0) {

        callback.framesPerBeat =
                (int32_t) std::round(
                        callback.sampleRate * 60.0 / bpm
                );
    }

    int32_t spg = callback.stepsPerGroup.load();

    if (spg > 0 &&
        callback.framesPerBeat > 0) {

        callback.framesPerStep =
                callback.framesPerBeat / spg;
    }
}


// ---------------------------------------------------------------------------
// Parseur WAV universel & Égaliseur Biquad DSP
// ---------------------------------------------------------------------------
static constexpr int32_t kEngineSampleRate = 44100;

struct BiquadState {
    float x1 = 0.0f;
    float x2 = 0.0f;
    float y1 = 0.0f;
    float y2 = 0.0f;
    void reset() { x1 = x2 = y1 = y2 = 0.0f; }
};

struct BiquadCoeffs {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
    float a1 = 0.0f, a2 = 0.0f;
};

struct EqBand {
    int type = 2; // 0 = LPF, 1 = HPF, 2 = BPF/Peak, 3 = Notch
    float freq = 1000.0f;
    float gainDb = 0.0f;
    int slope = 1; // 0 = Petite, 1 = Moyenne, 2 = Grande
    bool enabled = true;
    BiquadCoeffs coeffs;
};

static void updateBiquadCoeffs(EqBand &band) {
    constexpr float kPi = 3.14159265358979323846f;
    float fs = static_cast<float>(kEngineSampleRate);
    float f0 = std::max(20.0f, std::min(fs * 0.49f, band.freq));
    float Q = 1.8f;
    if (band.slope == 0) Q = 0.707f;
    else if (band.slope == 2) Q = 5.0f;

    float w0 = 2.0f * kPi * f0 / fs;
    float cosw0 = std::cos(w0);
    float sinw0 = std::sin(w0);
    float alpha = sinw0 / (2.0f * Q);
    float A = std::pow(10.0f, band.gainDb / 40.0f);

    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a0 = 1.0f, a1 = 0.0f, a2 = 0.0f;

    switch (band.type) {
        case 0: // Passe-bas (LPF)
            b0 = (1.0f - cosw0) / 2.0f;
            b1 = 1.0f - cosw0;
            b2 = (1.0f - cosw0) / 2.0f;
            a0 = 1.0f + alpha;
            a1 = -2.0f * cosw0;
            a2 = 1.0f - alpha;
            break;
        case 1: // Passe-haut (HPF)
            b0 = (1.0f + cosw0) / 2.0f;
            b1 = -(1.0f + cosw0);
            b2 = (1.0f + cosw0) / 2.0f;
            a0 = 1.0f + alpha;
            a1 = -2.0f * cosw0;
            a2 = 1.0f - alpha;
            break;
        case 2: // Passe-bande / Peaking
            b0 = 1.0f + alpha * A;
            b1 = -2.0f * cosw0;
            b2 = 1.0f - alpha * A;
            a0 = 1.0f + alpha / A;
            a1 = -2.0f * cosw0;
            a2 = 1.0f - alpha / A;
            break;
        case 3: // Coupe-bande (Notch)
            b0 = 1.0f;
            b1 = -2.0f * cosw0;
            b2 = 1.0f;
            a0 = 1.0f + alpha;
            a1 = -2.0f * cosw0;
            a2 = 1.0f - alpha;
            break;
    }

    if (a0 != 0.0f) {
        band.coeffs.b0 = b0 / a0;
        band.coeffs.b1 = b1 / a0;
        band.coeffs.b2 = b2 / a0;
        band.coeffs.a1 = a1 / a0;
        band.coeffs.a2 = a2 / a0;
    }
}

inline float processBiquad(float x, BiquadState &st, const BiquadCoeffs &c) {
    float y = c.b0 * x + c.b1 * st.x1 + c.b2 * st.x2 - c.a1 * st.y1 - c.a2 * st.y2;
    st.x2 = st.x1;
    st.x1 = x;
    st.y2 = st.y1;
    st.y1 = y;
    return y;
}

// ---------------------------------------------------------------------------
// Structure Delay DSP
// ---------------------------------------------------------------------------
static constexpr size_t kDelayMaxBufferSize = 88200; // 2 secondes à 44.1kHz

struct DelayEffect {
    bool enabled = false;
    float mix = 0.3f; // 0.0 à 1.0
    float timeMs = 300.0f; // 20ms à 1000ms
    float feedback = 0.4f; // 0.0 à 0.85

    std::vector<float> bufferL;
    std::vector<float> bufferR;
    size_t writePosL = 0;
    size_t writePosR = 0;

    DelayEffect() {
        bufferL.resize(kDelayMaxBufferSize, 0.0f);
        bufferR.resize(kDelayMaxBufferSize, 0.0f);
    }

    void reset() {
        std::fill(bufferL.begin(), bufferL.end(), 0.0f);
        std::fill(bufferR.begin(), bufferR.end(), 0.0f);
        writePosL = 0;
        writePosR = 0;
    }

    void process(float &sampleL, float &sampleR) {
        if (!enabled || mix <= 0.001f) return;

        float fs = static_cast<float>(kEngineSampleRate);
        size_t delaySamples = static_cast<size_t>(std::max(1.0f, timeMs * fs / 1000.0f));
        if (delaySamples >= kDelayMaxBufferSize) delaySamples = kDelayMaxBufferSize - 1;

        size_t readPosL = (writePosL + kDelayMaxBufferSize - delaySamples) % kDelayMaxBufferSize;
        size_t readPosR = (writePosR + kDelayMaxBufferSize - delaySamples) % kDelayMaxBufferSize;

        float delayedL = bufferL[readPosL];
        float delayedR = bufferR[readPosR];

        bufferL[writePosL] = sampleL + delayedL * feedback;
        bufferR[writePosR] = sampleR + delayedR * feedback;

        writePosL = (writePosL + 1) % kDelayMaxBufferSize;
        writePosR = (writePosR + 1) % kDelayMaxBufferSize;

        sampleL = (1.0f - mix) * sampleL + mix * delayedL;
        sampleR = (1.0f - mix) * sampleR + mix * delayedR;
    }
};

// ---------------------------------------------------------------------------
// Structure Reverb DSP (Freeverb / Algorithme Schroeder)
// ---------------------------------------------------------------------------
struct CombFilter {
    std::vector<float> buffer;
    size_t bufSize = 0;
    size_t pos = 0;
    float store = 0.0f;

    void init(size_t size) {
        bufSize = size;
        buffer.assign(size, 0.0f);
        pos = 0;
        store = 0.0f;
    }

    float process(float input, float feedback, float damp) {
        if (bufSize == 0) return 0.0f;
        float output = buffer[pos];
        store = (output * (1.0f - damp)) + (store * damp);
        buffer[pos] = input + (store * feedback);
        pos = (pos + 1) % bufSize;
        return output;
    }
};

struct AllpassFilter {
    std::vector<float> buffer;
    size_t bufSize = 0;
    size_t pos = 0;

    void init(size_t size) {
        bufSize = size;
        buffer.assign(size, 0.0f);
        pos = 0;
    }

    float process(float input) {
        if (bufSize == 0) return 0.0f;
        float bufout = buffer[pos];
        float output = -input + bufout;
        buffer[pos] = input + (bufout * 0.5f);
        pos = (pos + 1) % bufSize;
        return output;
    }
};

struct ReverbEffect {
    bool enabled = false;
    float mix = 0.35f; // 0.0 à 1.0
    float roomSize = 0.8f; // 0.1 à 0.98
    float damping = 0.4f; // 0.0 à 1.0

    CombFilter combL[4];
    CombFilter combR[4];
    AllpassFilter allpassL[2];
    AllpassFilter allpassR[2];

    ReverbEffect() {
        combL[0].init(1116); combL[1].init(1188); combL[2].init(1277); combL[3].init(1356);
        combR[0].init(1139); combR[1].init(1211); combR[2].init(1300); combR[3].init(1379);
        allpassL[0].init(225); allpassL[1].init(556);
        allpassR[0].init(248); allpassR[1].init(579);
    }

    void process(float &sampleL, float &sampleR) {
        if (!enabled || mix <= 0.001f) return;

        float inL = sampleL * 0.015f;
        float inR = sampleR * 0.015f;

        float outL = 0.0f;
        float outR = 0.0f;

        for (int i = 0; i < 4; i++) {
            outL += combL[i].process(inL, roomSize, damping);
            outR += combR[i].process(inR, roomSize, damping);
        }

        for (int i = 0; i < 2; i++) {
            outL = allpassL[i].process(outL);
            outR = allpassR[i].process(outR);
        }

        sampleL = (1.0f - mix) * sampleL + mix * outL * 12.0f;
        sampleR = (1.0f - mix) * sampleR + mix * outR * 12.0f;
    }
};

struct WavHeader {
    uint32_t sampleRate = 0;
    uint16_t channels = 0;
    uint16_t bitsPerSample = 0;
    uint16_t formatTag = 0; // 1 = PCM entier, 3 = IEEE Float
};

static bool parseWav(
        const uint8_t *data,
        size_t size,
        WavHeader &header,
        const uint8_t *&pcmData,
        size_t &pcmSize) {

    if (size < 44) {
        return false;
    }

    if (memcmp(data, "RIFF", 4) != 0 ||
        memcmp(data + 8, "WAVE", 4) != 0) {
        return false;
    }

    size_t pos = 12;
    bool foundFmt = false;
    bool foundData = false;

    while (pos + 8 <= size) {
        char chunkId[4];
        memcpy(chunkId, data + pos, 4);

        uint32_t chunkSize = 0;
        memcpy(&chunkSize, data + pos + 4, 4);

        if (memcmp(chunkId, "fmt ", 4) == 0 && pos + 8 + 16 <= size) {
            uint16_t rawTag = 0;
            memcpy(&rawTag, data + pos + 8 + 0, 2);
            memcpy(&header.channels, data + pos + 8 + 2, 2);
            memcpy(&header.sampleRate, data + pos + 8 + 4, 4);
            memcpy(&header.bitsPerSample, data + pos + 8 + 14, 2);

            // Gérer WAVE_FORMAT_EXTENSIBLE (0xFFFE / 65534)
            if (rawTag == 0xFFFE && chunkSize >= 40 && pos + 8 + 26 <= size) {
                uint16_t subTag = 0;
                memcpy(&subTag, data + pos + 8 + 24, 2);
                header.formatTag = subTag;
            } else {
                header.formatTag = rawTag;
            }

            foundFmt = true;
        } else if (memcmp(chunkId, "data", 4) == 0) {
            pcmData = data + pos + 8;
            pcmSize = std::min((size_t) chunkSize, size - (pos + 8));
            foundData = true;
        }

        pos += 8 + chunkSize + (chunkSize % 2);

        if (foundFmt && foundData) {
            break;
        }
    }

    return foundFmt && foundData;
}

static bool decodeWavToFloatSamples(
        const uint8_t *fileData,
        size_t fileSize,
        std::vector<float> &outSamples,
        uint16_t &outChannels) {

    WavHeader header;
    const uint8_t *pcmData = nullptr;
    size_t pcmSize = 0;

    if (!parseWav(fileData, fileSize, header, pcmData, pcmSize) || pcmData == nullptr || pcmSize == 0) {
        return false;
    }

    outChannels = header.channels;
    if (outChannels == 0) {
        return false;
    }

    size_t bytesPerSample = header.bitsPerSample / 8;
    if (bytesPerSample == 0) {
        return false;
    }

    size_t totalNumSamples = pcmSize / bytesPerSample;
    size_t totalNumFrames = totalNumSamples / outChannels;
    if (totalNumFrames == 0) {
        return false;
    }

    std::vector<float> rawFloatSamples(totalNumFrames * outChannels);

    // Décodage PCM (8, 16, 24, 32 bits) ou IEEE Float (32 bits)
    if (header.formatTag == 1) { // PCM Integer
        if (header.bitsPerSample == 8) {
            for (size_t i = 0; i < rawFloatSamples.size(); i++) {
                rawFloatSamples[i] = (static_cast<float>(pcmData[i]) - 128.0f) / 128.0f;
            }
        } else if (header.bitsPerSample == 16) {
            const auto *pcm16 = reinterpret_cast<const int16_t *>(pcmData);
            for (size_t i = 0; i < rawFloatSamples.size(); i++) {
                rawFloatSamples[i] = pcm16[i] / 32768.0f;
            }
        } else if (header.bitsPerSample == 24) {
            for (size_t i = 0; i < rawFloatSamples.size(); i++) {
                size_t byteIdx = i * 3;
                int32_t val = (pcmData[byteIdx]) |
                              (pcmData[byteIdx + 1] << 8) |
                              (pcmData[byteIdx + 2] << 16);
                if (val & 0x800000) {
                    val |= static_cast<int32_t>(0xFF000000); // Extension de signe
                }
                rawFloatSamples[i] = val / 8388608.0f;
            }
        } else if (header.bitsPerSample == 32) {
            const auto *pcm32i = reinterpret_cast<const int32_t *>(pcmData);
            for (size_t i = 0; i < rawFloatSamples.size(); i++) {
                rawFloatSamples[i] = pcm32i[i] / 2147483648.0f;
            }
        } else {
            return false;
        }
    } else if (header.formatTag == 3) { // IEEE Float
        if (header.bitsPerSample == 32) {
            const auto *pcm32f = reinterpret_cast<const float *>(pcmData);
            std::memcpy(rawFloatSamples.data(), pcm32f, rawFloatSamples.size() * sizeof(float));
        } else {
            return false;
        }
    } else {
        return false;
    }

    // Rééchantillonnage vers kEngineSampleRate (44100 Hz) si nécessaire
    if (header.sampleRate != static_cast<uint32_t>(kEngineSampleRate) && header.sampleRate > 0) {
        size_t targetNumFrames = static_cast<size_t>(std::round(totalNumFrames * (double) kEngineSampleRate / (double) header.sampleRate));
        if (targetNumFrames == 0) {
            return false;
        }

        outSamples.resize(targetNumFrames * outChannels);

        double ratio = (double) header.sampleRate / (double) kEngineSampleRate;
        for (size_t f = 0; f < targetNumFrames; f++) {
            double srcFrameIdx = f * ratio;
            size_t frame0 = static_cast<size_t>(srcFrameIdx);
            size_t frame1 = std::min(frame0 + 1, totalNumFrames - 1);
            double frac = srcFrameIdx - frame0;

            for (uint16_t ch = 0; ch < outChannels; ch++) {
                float s0 = rawFloatSamples[frame0 * outChannels + ch];
                float s1 = rawFloatSamples[frame1 * outChannels + ch];
                outSamples[f * outChannels + ch] = s0 + static_cast<float>(frac) * (s1 - s0);
            }
        }
    } else {
        outSamples = std::move(rawFloatSamples);
    }

    return true;
}


// ---------------------------------------------------------------------------
// JNI : chargement d'un fichier depuis assets/sounds/
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_example_ckencer2_NativeAudio_loadSound(
        JNIEnv *env,
        jclass /* clazz */,
        jobject assetManager,
        jstring fileName) {

    AAssetManager *mgr = AAssetManager_fromJava(env, assetManager);
    if (!mgr) {
        return JNI_FALSE;
    }

    const char *path = env->GetStringUTFChars(fileName, nullptr);
    if (!path) {
        return JNI_FALSE;
    }

    AAsset *asset = AAssetManager_open(mgr, path, AASSET_MODE_BUFFER);
    env->ReleaseStringUTFChars(fileName, path);

    if (!asset) {
        return JNI_FALSE;
    }

    off_t assetLength = AAsset_getLength(asset);
    const auto *assetBuffer = static_cast<const uint8_t *>(AAsset_getBuffer(asset));

    std::vector<float> decodedSamples;
    uint16_t channels = 0;
    bool ok = (assetBuffer != nullptr) && decodeWavToFloatSamples(assetBuffer, static_cast<size_t>(assetLength), decodedSamples, channels);

    AAsset_close(asset);

    if (!ok || decodedSamples.empty()) {
        return JNI_FALSE;
    }

    if (stream) {
        stream->requestStop();
        stream->close();
        stream = nullptr;
    }

    callback.samples = std::move(decodedSamples);
    callback.position = 0;
    callback.sampleRate = kEngineSampleRate;
    callback.channelCount = channels;

    updateFramesPerBeat();

    return JNI_TRUE;
}


// ---------------------------------------------------------------------------
// JNI : lecture
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_startAudio(
        JNIEnv *env,
        jclass /* clazz */) {

    if (callback.samples.empty()) {
        return;
    }

    if (stream) {

        callback.position = 0;

        return;
    }


    oboe::AudioStreamBuilder builder;

    builder.setDirection(
            oboe::Direction::Output
    );

    builder.setPerformanceMode(
            oboe::PerformanceMode::LowLatency
    );

    builder.setSharingMode(
            oboe::SharingMode::Exclusive
    );

    builder.setFormat(
            oboe::AudioFormat::Float
    );

    builder.setChannelCount(
            callback.channelCount
    );

    builder.setSampleRate(
            callback.sampleRate
    );

    builder.setSampleRateConversionQuality(
            oboe::SampleRateConversionQuality::Medium
    );

    builder.setCallback(
            &callback
    );


    callback.position = 0;

    builder.openStream(&stream);

    if (stream) {
        stream->requestStart();
    }
}


// ---------------------------------------------------------------------------
// JNI : arrêt
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_stopAudio(
        JNIEnv *env,
        jclass /* clazz */) {

    if (stream) {

        stream->requestStop();
        stream->close();

        stream = nullptr;
    }
}


// ---------------------------------------------------------------------------
// JNI : BPM
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setBpm(
        JNIEnv *env,
        jclass /* clazz */,
        jint bpm) {

    currentBpm = bpm;

    updateFramesPerBeat();
}


// ---------------------------------------------------------------------------
// JNI : boucle simple
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setLoopEnabled(
        JNIEnv *env,
        jclass /* clazz */,
        jboolean enabled) {

    callback.loopEnabled = enabled;

    if (enabled) {
        callback.position = 0;
    }
}


// ---------------------------------------------------------------------------
// JNI : mode pattern
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setPatternModeEnabled(
        JNIEnv *env,
        jclass /* clazz */,
        jboolean enabled) {

    callback.patternModeEnabled = enabled;

    if (enabled) {

        callback.currentStepIndex = -1;
        callback.currentStepFrameCounter = 0;
    }
}


// ---------------------------------------------------------------------------
// JNI : subdivision du pattern
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setPatternSubdivision(
        JNIEnv *env,
        jclass /* clazz */,
        jint stepsPerGroup) {

    if (stepsPerGroup > 0) {

        callback.stepsPerGroup =
                stepsPerGroup;

        updateFramesPerBeat();
    }
}


// ---------------------------------------------------------------------------
// JNI : longueur du pattern
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setPatternLength(
        JNIEnv *env,
        jclass /* clazz */,
        jint steps) {

    if (steps > 0 &&
        steps <= SamplePlayer::kMaxSteps) {

        callback.numSteps = steps;

        callback.currentStepIndex = -1;
        callback.currentStepFrameCounter = 0;
    }
}


// ---------------------------------------------------------------------------
// JNI : activation d'un step
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setStepActive(
        JNIEnv *env,
        jclass /* clazz */,
        jint index,
        jboolean active) {

    if (index >= 0 &&
        index < SamplePlayer::kMaxSteps) {

        callback.stepActive[index] = active;
    }
}


// =====================================================================================
// MOTEUR MULTI-PISTES
// =====================================================================================

static constexpr int32_t kSequencerMaxTracks = 4;

static constexpr int32_t kSequencerMaxSteps = 64;


// ---------------------------------------------------------------------------
// Structure d'une piste
// ---------------------------------------------------------------------------
struct Track {

    std::vector<float> samples;

    std::atomic<int32_t> position{0};

    std::atomic<int32_t> channelCount{1};

    std::atomic<float> volume{1.0f};

    std::atomic<float> pan{0.0f}; // -1.0 (gauche) à +1.0 (droite)

    std::atomic<bool> assigned{false};

    std::atomic<bool> stepActive[kSequencerMaxSteps];

    bool eqEnabled = false;
    EqBand eqBands[4];
    BiquadState eqStatesL[4];
    BiquadState eqStatesR[4];

    DelayEffect delay;
    ReverbEffect reverb;

    Track() {
        eqBands[0] = {0, 18000.0f, 0.0f, 1, true, {}};
        eqBands[1] = {2, 500.0f, 0.0f, 1, true, {}};
        eqBands[2] = {2, 2500.0f, 0.0f, 1, true, {}};
        eqBands[3] = {1, 30.0f, 0.0f, 1, true, {}};
        for (int i = 0; i < 4; i++) {
            updateBiquadCoeffs(eqBands[i]);
        }
    }
};

struct TrackPatternSlot {
    std::string soundFile;
    float volume = 1.0f;
    float pan = 0.0f;
    std::vector<float> decodedSamples;
    uint16_t channelCount = 1;
    bool stepActive[kSequencerMaxSteps] = {false};
    bool eqEnabled = false;
    EqBand eqBands[4];
    DelayEffect delay;
    ReverbEffect reverb;
    bool loaded = false;

    TrackPatternSlot() {
        eqBands[0] = {0, 18000.0f, 0.0f, 1, true, {}};
        eqBands[1] = {2, 500.0f, 0.0f, 1, true, {}};
        eqBands[2] = {2, 2500.0f, 0.0f, 1, true, {}};
        eqBands[3] = {1, 30.0f, 0.0f, 1, true, {}};
    }
};

struct PatternSlot {
    int32_t bpm = 90;
    int32_t numerator = 4;
    int32_t denominator = 4;
    int32_t subdivision = 8;
    int32_t totalSteps = 32;
    TrackPatternSlot tracks[kSequencerMaxTracks];
    bool loaded = false;
};


// ---------------------------------------------------------------------------
// Métronome : clic synthétisé
// ---------------------------------------------------------------------------
static std::vector<float> generateClick(
        float frequencyHz,
        float durationSec,
        float amplitude) {

    constexpr float kPi =
            3.14159265358979323846f;

    int32_t sampleCount =
            (int32_t) (
                    kEngineSampleRate *
                    durationSec
            );

    std::vector<float> buf(
            sampleCount
    );

    for (int32_t i = 0;
         i < sampleCount;
         i++) {

        float t =
                (float) i /
                (float) kEngineSampleRate;

        // Décroissance rapide :
        // donne un clic sec.
        float envelope =
                std::exp(
                        -t * 45.0f
                );

        buf[i] =
                amplitude *
                envelope *
                std::sin(
                        2.0f *
                        kPi *
                        frequencyHz *
                        t
                );
    }

    return buf;
}


// Clic normal (Temps faibles)
static const std::vector<float>
        kMetronomeNormalClick =
        generateClick(
                1500.0f,
                0.03f,
                0.5f
        );

// Clic accentué moyen (Temps forts secondaires, ex: 4ème croche en 6/8)
static const std::vector<float>
        kMetronomeMediumClick =
        generateClick(
                1850.0f,
                0.03f,
                0.55f
        );

// Clic accentué fort (Premier temps fort de la mesure, 1)
static const std::vector<float>
        kMetronomeAccentClick =
        generateClick(
                2200.0f,
                0.03f,
                0.6f
        );


// ---------------------------------------------------------------------------
// Moteur multipiste
// ---------------------------------------------------------------------------
class MultiTrackEngine
        : public oboe::AudioStreamCallback {

public:

    oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream *outStream,
            void *audioData,
            int32_t numFrames) override {

        auto *outputBuffer =
                static_cast<float *>(audioData);

        int32_t outChannels =
                outStream->getChannelCount();


        for (int32_t frame = 0;
             frame < numFrames;
             frame++) {

            // =============================================================
            // AVANCEMENT DU SEQUENCEUR + METRONOME SYNCHRONISE
            // =============================================================
            // Quand le séquenceur tourne, le métronome n'a plus sa propre
            // horloge : il se déclenche exactement quand le séquenceur
            // atteint le début d'une nouvelle noire. Impossible d'être
            // décalé puisque c'est la même horloge qui pilote les deux.

            if (isPlaying &&
                framesPerStep > 0) {

                stepFrameCounter++;

                if (stepFrameCounter >= framesPerStep) {

                    stepFrameCounter = 0;

                    int32_t total =
                            numSteps.load();

                    if (total > 0) {

                        int32_t next = (currentStepIndex.load() + 1) % total;

                        // Bascule du Pattern A / B en fin de mesure (next == 0)
                        if (next == 0 && pendingSlotSwitch.load()) {
                            int32_t targetIdx = targetSlotIndex.load();
                            applyPatternSlotInternal(targetIdx);
                            pendingSlotSwitch = false;
                            total = numSteps.load();
                            next = 0;
                        }

                        currentStepIndex = next;


                        for (int32_t t = 0;
                             t < kSequencerMaxTracks;
                             t++) {

                            if (tracks[t].assigned &&
                                next < kSequencerMaxSteps &&
                                tracks[t].stepActive[next].load()) {

                                // Le step est actif :
                                // on rejoue la piste.
                                tracks[t].position = 0;
                            }
                        }

                        if (metronomeEnabled) {

                            int32_t num = metronomeNumerator.load();
                            int32_t den = metronomeDenominator.load();
                            int32_t spg = std::max(1, stepsPerGroup.load());

                            if (den == 8) {
                                // En ternaire /8 (ex: 6/8, 12/8) : chaque croche fait 2 steps (doubles croches).
                                // Le métronome clique au début de chaque croche, c-à-d tous les 2 steps.
                                if (next % 2 == 0) {
                                    int32_t beatsPerMeasure = std::max(1, num);
                                    int32_t crocheIndex = (next / 2) % beatsPerMeasure;

                                    if (crocheIndex == 0) {
                                        metronomeClickType = 2; // Accent fort (1er temps fort)
                                    } else if (crocheIndex % 3 == 0) {
                                        metronomeClickType = 1; // Accent secondaire (4ème croche en 6/8, etc.)
                                    } else {
                                        metronomeClickType = 0; // Clic normal
                                    }

                                    currentBeatDisplay = crocheIndex;
                                    metronomePosition = 0;
                                }
                            } else {
                                // En binaire /4 (ex: 4/4, 3/4, 2/4, 8/4) : le métronome clique au début de chaque noire (tous les spg steps)
                                if (next % spg == 0) {
                                    int32_t beatsPerMeasure = std::max(1, num);
                                    int32_t beatIndex = (next / spg) % beatsPerMeasure;

                                    if (beatIndex == 0 || (num == 8 && beatIndex == 4)) {
                                        metronomeClickType = 2; // Accent fort (1er temps des mesures 1 & 2)
                                    } else if ((beatsPerMeasure == 4 || beatsPerMeasure == 8) && (beatIndex % 4 == 2)) {
                                        metronomeClickType = 1; // Accent moyen (3ème temps des mesures 1 & 2)
                                    } else {
                                        metronomeClickType = 0; // Clic normal
                                    }

                                    currentBeatDisplay = beatIndex;
                                    metronomePosition = 0;
                                }
                            }

                        }
                    }
                }

            } else if (metronomeEnabled && metronomeFramesPerBeat > 0) {

                // Le séquenceur est à l'arrêt ou en pause : le métronome tourne sur sa propre horloge
                metronomeFrameCounter++;

                int32_t den = metronomeDenominator.load();
                int32_t targetFrames = metronomeFramesPerBeat.load();
                if (den == 8) {
                    // En /8, les clics par croche se font tous les targetFrames / 3 (1 croche = 1/3 de noire pointée)
                    targetFrames = targetFrames / 3;
                }

                if (targetFrames > 0 && metronomeFrameCounter >= targetFrames) {

                    metronomeFrameCounter = 0;

                    int32_t num = metronomeNumerator.load();
                    int32_t beatsPerMeasure = std::max(1, num);

                    int32_t nextBeat =
                            (metronomeCurrentBeatInMeasure.load() + 1) % beatsPerMeasure;

                    metronomeCurrentBeatInMeasure = nextBeat;

                    if (den == 8) {
                        if (nextBeat == 0) {
                            metronomeClickType = 2;
                        } else if (nextBeat % 3 == 0) {
                            metronomeClickType = 1;
                        } else {
                            metronomeClickType = 0;
                        }
                    } else {
                        if (nextBeat == 0 || (num == 8 && nextBeat == 4)) {
                            metronomeClickType = 2;
                        } else if ((beatsPerMeasure == 4 || beatsPerMeasure == 8) && (nextBeat % 4 == 2)) {
                            metronomeClickType = 1;
                        } else {
                            metronomeClickType = 0;
                        }
                    }

                    currentBeatDisplay = nextBeat;
                    metronomePosition = 0;
                }
            }



            // =============================================================
            // MIXAGE DES PISTES
            // =============================================================

            float left = 0.0f;
            float right = 0.0f;


            for (int32_t t = 0;
                 t < kSequencerMaxTracks;
                 t++) {

                Track &track =
                        tracks[t];


                if (!track.assigned) {
                    continue;
                }


                int32_t pos =
                        track.position.load();


                if (pos >=
                    (int32_t) track.samples.size()) {

                    // Piste terminée :
                    // silence.
                    continue;
                }


                int32_t trackChannels =
                        track.channelCount.load();

                float vol = track.volume.load();
                float pVal = track.pan.load();
                float pAngle = (pVal + 1.0f) * 0.78539816339f; // (pVal + 1) * pi / 4
                float panL = std::cos(pAngle);
                float panR = std::sin(pAngle);

                float sampleL = track.samples[pos];
                float sampleR = (trackChannels >= 2 && pos + 1 < (int32_t) track.samples.size()) ? track.samples[pos + 1] : sampleL;

                if (track.eqEnabled) {
                    for (int b = 0; b < 4; b++) {
                        sampleL = processBiquad(sampleL, track.eqStatesL[b], track.eqBands[b].coeffs);
                        sampleR = processBiquad(sampleR, track.eqStatesR[b], track.eqBands[b].coeffs);
                    }
                }

                track.delay.process(sampleL, sampleR);
                track.reverb.process(sampleL, sampleR);

                left += sampleL * vol * panL;
                right += sampleR * vol * panR;

                track.position = pos + (trackChannels >= 2 ? 2 : 1);
            }


            // =============================================================
            // MIXAGE DU METRONOME
            // =============================================================

            if (metronomeEnabled) {

                int32_t clickType = metronomeClickType.load();
                const std::vector<float> *clickBuffer = &kMetronomeNormalClick;
                if (clickType == 2) {
                    clickBuffer = &kMetronomeAccentClick;
                } else if (clickType == 1) {
                    clickBuffer = &kMetronomeMediumClick;
                }

                int32_t clickPos = metronomePosition.load();

                if (clickPos < (int32_t) clickBuffer->size()) {

                    float v = (*clickBuffer)[clickPos];

                    left += v;
                    right += v;

                    metronomePosition = clickPos + 1;
                }
            }


            // =============================================================
            // ECRETAGE
            // =============================================================

            left =
                    std::max(
                            -1.0f,
                            std::min(
                                    1.0f,
                                    left
                            )
                    );

            right =
                    std::max(
                            -1.0f,
                            std::min(
                                    1.0f,
                                    right
                            )
                    );


            // =============================================================
            // SORTIE AUDIO
            // =============================================================

            for (int32_t ch = 0;
                 ch < outChannels;
                 ch++) {

                outputBuffer[
                        frame * outChannels + ch
                ] =
                        (ch == 0)
                        ? left
                        : right;
            }
        }


        return oboe::DataCallbackResult::Continue;
    }


    // -----------------------------------------------------------------------
    // Pistes
    // -----------------------------------------------------------------------
    Track tracks[kSequencerMaxTracks];


    // -----------------------------------------------------------------------
    // Séquenceur
    // -----------------------------------------------------------------------
    std::atomic<bool> isPlaying{false};

    std::atomic<int32_t> numSteps{5};

    std::atomic<int32_t> framesPerStep{0};

    std::atomic<int32_t> stepFrameCounter{0};

    std::atomic<int32_t> currentStepIndex{-1};

    std::atomic<int32_t> stepsPerGroup{4}; // nombre de cases par noire (3 = ternaire, 4 = binaire)



    // -----------------------------------------------------------------------
    // Métronome
    // -----------------------------------------------------------------------
    std::atomic<bool> metronomeEnabled{false};

    std::atomic<int32_t> metronomeFramesPerBeat{0};

    std::atomic<int32_t> metronomeFrameCounter{0};

    std::atomic<int32_t> metronomeNumerator{4};

    std::atomic<int32_t> metronomeDenominator{4};

    std::atomic<int32_t> metronomeBeatsPerMeasure{4};

    std::atomic<int32_t> metronomeCurrentBeatInMeasure{-1};

    std::atomic<int32_t> metronomePosition{0};

    // Type de clic : 0 = normal, 1 = moyen, 2 = fort
    std::atomic<int32_t> metronomeClickType{0};

    // Temps courant dans la mesure (0-indexé), pour affichage côté Java (1/4, 2/4...).
    std::atomic<int32_t> currentBeatDisplay{0};

    // -----------------------------------------------------------------------
    // Pattern Slots A/B
    // -----------------------------------------------------------------------
    PatternSlot patternSlots[2];
    std::atomic<int32_t> currentSlotIndex{0};
    std::atomic<int32_t> targetSlotIndex{0};
    std::atomic<bool> pendingSlotSwitch{false};

    void applyPatternSlotInternal(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= 2) return;
        PatternSlot &slot = patternSlots[slotIndex];
        if (!slot.loaded) return;

        int32_t bpm = slot.bpm;
        int32_t spg = slot.subdivision;

        if (bpm > 0) {
            int32_t fpb = (int32_t) std::round(kEngineSampleRate * 60.0 / bpm);
            metronomeFramesPerBeat = fpb;
            if (spg > 0) {
                framesPerStep = fpb / spg;
            }
        }

        stepsPerGroup = slot.subdivision;
        numSteps = slot.totalSteps;

        metronomeNumerator = slot.numerator;
        metronomeDenominator = slot.denominator;
        metronomeBeatsPerMeasure = slot.numerator;

        for (int t = 0; t < kSequencerMaxTracks; t++) {
            Track &track = tracks[t];
            TrackPatternSlot &slotTrack = slot.tracks[t];

            if (slotTrack.loaded && !slotTrack.decodedSamples.empty()) {
                track.samples = slotTrack.decodedSamples;
                track.channelCount = slotTrack.channelCount;
                track.volume = slotTrack.volume;
                track.pan = slotTrack.pan;
                track.position = (int32_t) track.samples.size();
                track.assigned = true;
                for (int s = 0; s < kSequencerMaxSteps; s++) {
                    track.stepActive[s] = slotTrack.stepActive[s];
                }
                track.eqEnabled = slotTrack.eqEnabled;
                track.reverb = slotTrack.reverb;
                track.delay = slotTrack.delay;
                for (int b = 0; b < 4; b++) {
                    track.eqBands[b] = slotTrack.eqBands[b];
                    updateBiquadCoeffs(track.eqBands[b]);
                    track.eqStatesL[b].reset();
                    track.eqStatesR[b].reset();
                }
            }
        }
        currentSlotIndex = slotIndex;
    }
};


// ---------------------------------------------------------------------------
// Instance globale du moteur multipiste
// ---------------------------------------------------------------------------
static MultiTrackEngine engine;


// ---------------------------------------------------------------------------
// Paramètres du séquenceur
// ---------------------------------------------------------------------------
static std::atomic<int32_t> sequencerBpm{120};

static std::atomic<int32_t> sequencerStepsPerGroup{4};


// ---------------------------------------------------------------------------
// Mise à jour du timing du séquenceur + métronome
// ---------------------------------------------------------------------------
static void updateSequencerTiming() {

    int32_t bpm =
            sequencerBpm.load();

    int32_t spg =
            sequencerStepsPerGroup.load();


    int32_t framesPerBeat = 0;


    // ---------------------------------------------------------
    // BPM
    // ---------------------------------------------------------
    if (bpm > 0) {

        framesPerBeat =
                (int32_t) std::round(
                        kEngineSampleRate *
                        60.0 /
                        bpm
                );


        // Le métronome joue une pulsation par noire.
        engine.metronomeFramesPerBeat =
                framesPerBeat;
    }


    // ---------------------------------------------------------
    // Séquenceur
    // ---------------------------------------------------------
    if (bpm > 0 &&
        spg > 0) {

        engine.framesPerStep =
                framesPerBeat / spg;
    }
}


// ---------------------------------------------------------------------------
// JNI : chargement d'un son sur une piste
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_example_ckencer2_NativeAudio_loadTrackSound(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jobject assetManager,
        jstring fileName) {

    if (trackIndex < 0 || trackIndex >= kSequencerMaxTracks) {
        return JNI_FALSE;
    }

    AAssetManager *mgr = AAssetManager_fromJava(env, assetManager);
    if (!mgr) {
        return JNI_FALSE;
    }

    const char *path = env->GetStringUTFChars(fileName, nullptr);
    if (!path) {
        return JNI_FALSE;
    }

    AAsset *asset = AAssetManager_open(mgr, path, AASSET_MODE_BUFFER);
    env->ReleaseStringUTFChars(fileName, path);

    if (!asset) {
        return JNI_FALSE;
    }

    off_t assetLength = AAsset_getLength(asset);
    const auto *assetBuffer = static_cast<const uint8_t *>(AAsset_getBuffer(asset));

    std::vector<float> decodedSamples;
    uint16_t channels = 0;
    bool ok = (assetBuffer != nullptr) && decodeWavToFloatSamples(assetBuffer, static_cast<size_t>(assetLength), decodedSamples, channels);

    AAsset_close(asset);

    if (!ok || decodedSamples.empty()) {
        return JNI_FALSE;
    }

    Track &track = engine.tracks[trackIndex];
    track.samples = std::move(decodedSamples);
    track.channelCount = channels;
    track.position = (int32_t) track.samples.size();
    track.assigned = true;

    return JNI_TRUE;
}


// ---------------------------------------------------------------------------
// JNI : activation d'un step d'une piste
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackStepActive(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jint stepIndex,
        jboolean active) {

    if (trackIndex < 0 ||
        trackIndex >= kSequencerMaxTracks) {

        return;
    }


    if (stepIndex < 0 ||
        stepIndex >= kSequencerMaxSteps) {

        return;
    }


    engine.tracks[trackIndex]
            .stepActive[stepIndex] =
            active;
}


// ---------------------------------------------------------------------------
// JNI : BPM du séquenceur
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setSequencerBpm(
        JNIEnv *env,
        jclass /* clazz */,
        jint bpm) {

    sequencerBpm = bpm;

    updateSequencerTiming();
}


// ---------------------------------------------------------------------------
// JNI : subdivision du séquenceur
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setSequencerSubdivision(
        JNIEnv *env,
        jclass /* clazz */,
        jint stepsPerGroup) {

    if (stepsPerGroup > 0) {

        sequencerStepsPerGroup =
                stepsPerGroup;

        engine.stepsPerGroup =
                stepsPerGroup;

        updateSequencerTiming();
    }
}


// ---------------------------------------------------------------------------
// JNI : longueur du séquenceur
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setSequencerLength(
        JNIEnv *env,
        jclass /* clazz */,
        jint steps) {

    if (steps > 0 &&
        steps <= kSequencerMaxSteps) {

        engine.numSteps = steps;
    }
}


// ---------------------------------------------------------------------------
// JNI : lecture du séquenceur
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setSequencerPlaying(
        JNIEnv *env,
        jclass /* clazz */,
        jboolean playing) {

    bool newState = (playing == JNI_TRUE);

    // Play = reprend
    // Pause = s'arrête sans modifier les positions
    engine.isPlaying = newState;
    // On ne touche à rien d'autre : stepFrameCounter reste exactement
    // où il était figé pendant la pause, pour reprendre sans décalage.
}


// ---------------------------------------------------------------------------
// JNI : redémarrage du séquenceur
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_restartSequencer(
        JNIEnv *env,
        jclass /* clazz */) {

    engine.currentStepIndex = -1;

    engine.stepFrameCounter =
            engine.framesPerStep.load();
}


// ---------------------------------------------------------------------------
// JNI : démarrage du stream du séquenceur
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_startSequencerStream(
        JNIEnv *env,
        jclass /* clazz */) {

    if (stream) {
        return;
    }

    oboe::AudioStreamBuilder builder;

    builder.setDirection(oboe::Direction::Output);
    builder.setPerformanceMode(oboe::PerformanceMode::LowLatency);
    builder.setSharingMode(oboe::SharingMode::Exclusive);
    builder.setFormat(oboe::AudioFormat::Float);
    builder.setChannelCount(2);
    builder.setSampleRate(kEngineSampleRate);
    builder.setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium);
    builder.setCallback(&engine);

    oboe::Result result = builder.openStream(&stream);
    if (result == oboe::Result::OK && stream) {
        int32_t burst = stream->getFramesPerBurst();
        if (burst > 0) {
            // Buffer minimal pour latence physique < 5ms
            stream->setBufferSizeInFrames(burst * 2);
        }
        stream->requestStart();
    }
}


// ---------------------------------------------------------------------------
// JNI : arrêt du stream du séquenceur
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_stopSequencerStream(
        JNIEnv *env,
        jclass /* clazz */) {

    engine.isPlaying = false;

    // Mettre les pistes en état silencieux (position à la fin des échantillons)
    for (int32_t t = 0; t < kSequencerMaxTracks; t++) {
        engine.tracks[t].position = (int32_t) engine.tracks[t].samples.size();
    }

    // Retour au premier step
    engine.currentStepIndex = -1;
    engine.stepFrameCounter = 0;

    // Reset du métronome
    engine.metronomeFrameCounter = 0;
    engine.metronomeCurrentBeatInMeasure = -1;
    engine.metronomePosition = 0;
    engine.currentBeatDisplay = 0;

    if (stream != nullptr) {
        stream->requestStop();
        stream->close();
        stream = nullptr;
    }
}

// ---------------------------------------------------------------------------
// JNI : activation / désactivation du métronome
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setMetronomeEnabled(
        JNIEnv *env,
        jclass /* clazz */,
        jboolean enabled) {

    engine.metronomeEnabled =
            enabled;



    if (enabled && !engine.isPlaying) {

        // Le séquenceur ne tourne pas : pas d'horloge à suivre,
        // on déclenche le premier clic immédiatement.
        engine.metronomeFrameCounter =
                engine.metronomeFramesPerBeat.load();

        engine.metronomeCurrentBeatInMeasure =
                -1;
    }
    // Si le séquenceur tourne déjà, on ne touche à rien : le clic
    // se déclenchera tout seul, calé sur la grille, à la prochaine noire.
}


// ---------------------------------------------------------------------------
// JNI : signature rythmique du métronome
// ---------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setMetronomeTimeSignature(
        JNIEnv *env,
        jclass /* clazz */,
        jint numerator,
        jint denominator) {

    engine.metronomeNumerator = numerator;
    engine.metronomeDenominator = denominator;

    int32_t beatsPerMeasure = std::max(1, (int32_t) numerator);
    engine.metronomeBeatsPerMeasure = beatsPerMeasure;

    engine.metronomeCurrentBeatInMeasure = -1;
}


extern "C"
JNIEXPORT jint JNICALL
Java_com_example_ckencer2_NativeAudio_getMetronomeBeatIndex(
        JNIEnv *env,
        jclass /* clazz */) {

    return engine.currentBeatDisplay.load();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_example_ckencer2_NativeAudio_getMetronomeBeatsPerMeasure(
        JNIEnv *env,
        jclass /* clazz */) {

    return engine.metronomeBeatsPerMeasure.load();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_example_ckencer2_NativeAudio_getSequencerCurrentStep(
        JNIEnv *env,
        jclass /* clazz */) {

    return engine.currentStepIndex.load();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackVolume(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jfloat volume) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        engine.tracks[trackIndex].volume = std::max(0.0f, std::min(1.0f, (float) volume));
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_triggerTrackSound(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        engine.tracks[trackIndex].position = 0;
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setPatternSlotInfo(
        JNIEnv *env,
        jclass /* clazz */,
        jint slotIndex,
        jint bpm,
        jint numerator,
        jint denominator,
        jint subdivision,
        jint totalSteps) {

    if (slotIndex < 0 || slotIndex >= 2) return;
    PatternSlot &slot = engine.patternSlots[slotIndex];
    slot.bpm = bpm;
    slot.numerator = numerator;
    slot.denominator = denominator;
    slot.subdivision = subdivision;
    slot.totalSteps = totalSteps;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_loadPatternSlotTrack(
        JNIEnv *env,
        jclass /* clazz */,
        jint slotIndex,
        jint trackIndex,
        jobject assetManager,
        jstring fileName,
        jfloat volume,
        jbooleanArray stepsArray) {

    if (slotIndex < 0 || slotIndex >= 2 || trackIndex < 0 || trackIndex >= kSequencerMaxTracks) return;

    AAssetManager *mgr = AAssetManager_fromJava(env, assetManager);
    if (!mgr) return;

    const char *path = env->GetStringUTFChars(fileName, nullptr);
    if (!path) return;

    AAsset *asset = AAssetManager_open(mgr, path, AASSET_MODE_BUFFER);
    env->ReleaseStringUTFChars(fileName, path);

    if (!asset) return;

    off_t assetLength = AAsset_getLength(asset);
    const auto *assetBuffer = static_cast<const uint8_t *>(AAsset_getBuffer(asset));

    std::vector<float> decodedSamples;
    uint16_t channels = 0;
    bool ok = (assetBuffer != nullptr) && decodeWavToFloatSamples(assetBuffer, static_cast<size_t>(assetLength), decodedSamples, channels);
    AAsset_close(asset);

    if (!ok || decodedSamples.empty()) return;

    TrackPatternSlot &slotTrack = engine.patternSlots[slotIndex].tracks[trackIndex];
    slotTrack.soundFile = path;
    slotTrack.volume = volume;
    slotTrack.decodedSamples = std::move(decodedSamples);
    slotTrack.channelCount = channels;
    slotTrack.loaded = true;

    jsize stepsLen = env->GetArrayLength(stepsArray);
    jboolean *stepsBody = env->GetBooleanArrayElements(stepsArray, nullptr);

    for (int s = 0; s < kSequencerMaxSteps; s++) {
        if (s < stepsLen) {
            slotTrack.stepActive[s] = (stepsBody[s] == JNI_TRUE);
        } else {
            slotTrack.stepActive[s] = false;
        }
    }

    env->ReleaseBooleanArrayElements(stepsArray, stepsBody, JNI_ABORT);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_finalizePatternSlot(
        JNIEnv *env,
        jclass /* clazz */,
        jint slotIndex) {

    if (slotIndex < 0 || slotIndex >= 2) return;
    engine.patternSlots[slotIndex].loaded = true;

    if (!engine.isPlaying.load() && engine.targetSlotIndex.load() == slotIndex) {
        engine.applyPatternSlotInternal(slotIndex);
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_requestPatternSwitch(
        JNIEnv *env,
        jclass /* clazz */,
        jint slotIndex) {

    if (slotIndex < 0 || slotIndex >= 2) return;
    engine.targetSlotIndex = slotIndex;
    engine.pendingSlotSwitch = true;

    if (!engine.isPlaying.load()) {
        engine.applyPatternSlotInternal(slotIndex);
        engine.pendingSlotSwitch = false;
    }
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_example_ckencer2_NativeAudio_getCurrentPatternSlotIndex(
        JNIEnv *env,
        jclass /* clazz */) {

    return engine.currentSlotIndex.load();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackEqBand(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jint bandIndex,
        jint filterType,
        jfloat freq,
        jfloat gainDb,
        jint slope) {

    if (trackIndex < 0 || trackIndex >= kSequencerMaxTracks || bandIndex < 0 || bandIndex >= 4) return;
    Track &track = engine.tracks[trackIndex];
    EqBand &band = track.eqBands[bandIndex];
    band.type = filterType;
    band.freq = freq;
    band.gainDb = gainDb;
    band.slope = slope;
    updateBiquadCoeffs(band);

    int currentSlot = engine.currentSlotIndex.load();
    if (currentSlot >= 0 && currentSlot < 2) {
        TrackPatternSlot &slotTrack = engine.patternSlots[currentSlot].tracks[trackIndex];
        slotTrack.eqBands[bandIndex] = band;
    }
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_example_ckencer2_NativeAudio_getSequencerBpm(
        JNIEnv *env,
        jclass /* clazz */) {

    return sequencerBpm.load();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_example_ckencer2_NativeAudio_isSequencerPlaying(
        JNIEnv *env,
        jclass /* clazz */) {

    return engine.isPlaying.load();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_example_ckencer2_NativeAudio_getMetronomeEnabled(
        JNIEnv *env,
        jclass /* clazz */) {

    return engine.metronomeEnabled.load();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackEqEnabled(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jboolean enabled) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        engine.tracks[trackIndex].eqEnabled = enabled;
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackReverbEnabled(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jboolean enabled) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        engine.tracks[trackIndex].reverb.enabled = enabled;
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackDelayEnabled(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jboolean enabled) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        engine.tracks[trackIndex].delay.enabled = enabled;
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackReverbParams(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jfloat mix,
        jfloat roomSize,
        jfloat damping) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        Track &track = engine.tracks[trackIndex];
        track.reverb.mix = std::max(0.0f, std::min(1.0f, mix));
        track.reverb.roomSize = std::max(0.1f, std::min(0.98f, roomSize));
        track.reverb.damping = std::max(0.0f, std::min(1.0f, damping));
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackDelayParams(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jfloat mix,
        jfloat timeMs,
        jfloat feedback) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        Track &track = engine.tracks[trackIndex];
        track.delay.mix = std::max(0.0f, std::min(1.0f, mix));
        track.delay.timeMs = std::max(10.0f, std::min(1000.0f, timeMs));
        track.delay.feedback = std::max(0.0f, std::min(0.9f, feedback));
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_ckencer2_NativeAudio_setTrackPan(
        JNIEnv *env,
        jclass /* clazz */,
        jint trackIndex,
        jfloat pan) {

    if (trackIndex >= 0 && trackIndex < kSequencerMaxTracks) {
        engine.tracks[trackIndex].pan = std::max(-1.0f, std::min(1.0f, (float) pan));
    }
}