package com.example.ckencer2;

import android.content.res.AssetManager;

/**
 * Point d'entrée unique vers le moteur audio natif (C++/Oboe).
 * Toutes les Activities (MainActivity, PatternActivity, ...) passent par ici
 * pour parler au même moteur audio partagé au niveau du processus.
 */
public final class NativeAudio {

    static {
        System.loadLibrary("ckencer2");
    }

    public static String loadedPatternAName = "Pattern A : Aucun";
    public static String loadedPatternBName = "Pattern B : Aucun";

    public static String stripExtension(String filename) {
        if (filename == null) return "";
        String name = filename;
        if (name.toLowerCase().endsWith(".pbt")) {
            name = name.substring(0, name.length() - 4);
        }
        if (name.toLowerCase().endsWith(".wav")) {
            name = name.substring(0, name.length() - 4);
        }
        return name;
    }

    private NativeAudio() {}

    // --- Ancien moteur mono-piste (Play/Stop, boucle BPM, pattern simple) ---
    public static native boolean loadSound(AssetManager assetManager, String fileName);
    public static native void startAudio();
    public static native void stopAudio();
    public static native void setBpm(int bpm);
    public static native void setLoopEnabled(boolean enabled);
    public static native void setPatternModeEnabled(boolean enabled);
    public static native void setPatternSubdivision(int stepsPerGroup);
    public static native void setPatternLength(int steps);
    public static native void setStepActive(int index, boolean active);

    // --- Nouveau moteur multi-pistes (séquenceur) ---
    public static native boolean loadTrackSound(int trackIndex, AssetManager assetManager, String fileName);
    public static native void setTrackStepActive(int trackIndex, int stepIndex, boolean active);
    public static native void setTrackVolume(int trackIndex, float volume);
    public static native void setTrackPan(int trackIndex, float pan);
    public static native void triggerTrackSound(int trackIndex);
    public static native void setSequencerBpm(int bpm);
    public static native void setSequencerSubdivision(int stepsPerGroup);
    public static native void setSequencerLength(int steps);
    public static native void setSequencerPlaying(boolean playing);
    public static native void restartSequencer();

    public static native void startSequencerStream();
    public static native void stopSequencerStream();

    // --- Métronome & Tête de lecture ---
    public static native void setMetronomeEnabled(boolean enabled);
    public static native void setMetronomeTimeSignature(int numerator, int denominator);
    public static native int getMetronomeBeatIndex();
    public static native int getMetronomeBeatsPerMeasure();
    public static native int getSequencerCurrentStep();

    // --- Gestion des Slots de Patterns (Bascule A/B en fin de mesure) ---
    public static native void setPatternSlotInfo(int slotIndex, int bpm, int numerator, int denominator, int subdivision, int totalSteps);
    public static native void loadPatternSlotTrack(int slotIndex, int trackIndex, AssetManager assetManager, String fileName, float volume, boolean[] stepsArray);
    public static native void finalizePatternSlot(int slotIndex);
    public static native void requestPatternSwitch(int slotIndex);
    public static native int getCurrentPatternSlotIndex();
    // --- Égaliseur Paramétrique 4 bandes DSP ---
    public static native void setTrackEqBand(int trackIndex, int bandIndex, int filterType, float freq, float gainDb, int slope);

    // --- Effets Natifs (Activation & Paramètres) ---
    public static native void setTrackEqEnabled(int trackIndex, boolean enabled);
    public static native void setTrackReverbEnabled(int trackIndex, boolean enabled);
    public static native void setTrackDelayEnabled(int trackIndex, boolean enabled);
    public static native void setTrackReverbParams(int trackIndex, float mix, float roomSize, float damping);
    public static native void setTrackDelayParams(int trackIndex, float mix, float timeMs, float feedback);

    // --- État partagé / synchronisé ---
    public static native int getSequencerBpm();
    public static native boolean isSequencerPlaying();
    public static native boolean getMetronomeEnabled();
}