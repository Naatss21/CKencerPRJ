package com.example.ckencer2;

public class TrackFxState {
    public boolean eqEnabled = false;
    public ParametricEqView.EqBandData[] eqBands = new ParametricEqView.EqBandData[4];

    public boolean reverbEnabled = false;
    public float reverbMix = 0.35f;
    public float reverbRoomSize = 0.8f;
    public float reverbDamping = 0.4f;

    public boolean delayEnabled = false;
    public float delayMix = 0.30f;
    public float delayTimeMs = 300.0f;
    public float delayFeedback = 0.40f;

    public TrackFxState() {
        eqBands[0] = new ParametricEqView.EqBandData(0, 18000.0f, 0.0f, 1);
        eqBands[1] = new ParametricEqView.EqBandData(2, 500.0f, 0.0f, 1);
        eqBands[2] = new ParametricEqView.EqBandData(2, 2500.0f, 0.0f, 1);
        eqBands[3] = new ParametricEqView.EqBandData(1, 30.0f, 0.0f, 1);
    }
}
