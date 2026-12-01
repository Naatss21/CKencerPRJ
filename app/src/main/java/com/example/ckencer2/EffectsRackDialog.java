package com.example.ckencer2;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;

public class EffectsRackDialog {

    private final Context context;
    private final int trackIndex;
    private final TrackFxState fxState;

    public EffectsRackDialog(Context context, int trackIndex, TrackFxState fxState) {
        this.context = context;
        this.trackIndex = trackIndex;
        this.fxState = fxState;
    }

    public void show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_effects_rack, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView tvTitle = view.findViewById(R.id.tv_rack_title);
        if (tvTitle != null) {
            tvTitle.setText("Effets - Piste " + (trackIndex + 1));
        }

        Button btnClose = view.findViewById(R.id.btn_close_rack);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        View rowEq = view.findViewById(R.id.row_eq);
        ImageButton btnToggleEq = view.findViewById(R.id.btn_toggle_eq);

        View rowReverb = view.findViewById(R.id.row_reverb);
        ImageButton btnToggleReverb = view.findViewById(R.id.btn_toggle_reverb);

        View rowDelay = view.findViewById(R.id.row_delay);
        ImageButton btnToggleDelay = view.findViewById(R.id.btn_toggle_delay);

        updateToggleButton(btnToggleEq, fxState.eqEnabled);
        updateToggleButton(btnToggleReverb, fxState.reverbEnabled);
        updateToggleButton(btnToggleDelay, fxState.delayEnabled);

        // Toggle Buttons (Bouton rond ON/OFF vert/rouge)
        btnToggleEq.setOnClickListener(v -> {
            fxState.eqEnabled = !fxState.eqEnabled;
            updateToggleButton(btnToggleEq, fxState.eqEnabled);
            NativeAudio.setTrackEqEnabled(trackIndex, fxState.eqEnabled);
        });

        btnToggleReverb.setOnClickListener(v -> {
            fxState.reverbEnabled = !fxState.reverbEnabled;
            updateToggleButton(btnToggleReverb, fxState.reverbEnabled);
            NativeAudio.setTrackReverbEnabled(trackIndex, fxState.reverbEnabled);
        });

        btnToggleDelay.setOnClickListener(v -> {
            fxState.delayEnabled = !fxState.delayEnabled;
            updateToggleButton(btnToggleDelay, fxState.delayEnabled);
            NativeAudio.setTrackDelayEnabled(trackIndex, fxState.delayEnabled);
        });

        // Open Effect Editors on Row Click
        rowEq.setOnClickListener(v -> {
            ParametricEqDialog eqDialog = new ParametricEqDialog(context, trackIndex, fxState.eqBands,
                    (tIdx, bandIdx, type, freq, gainDb, slope) -> NativeAudio.setTrackEqBand(tIdx, bandIdx, type, freq, gainDb, slope));
            eqDialog.show();
        });

        rowReverb.setOnClickListener(v -> {
            ReverbDialog reverbDialog = new ReverbDialog(context, trackIndex, fxState.reverbMix, fxState.reverbRoomSize, fxState.reverbDamping,
                    (tIdx, mix, roomSize, damping) -> {
                        fxState.reverbMix = mix;
                        fxState.reverbRoomSize = roomSize;
                        fxState.reverbDamping = damping;
                        NativeAudio.setTrackReverbParams(tIdx, mix, roomSize, damping);
                    });
            reverbDialog.show();
        });

        rowDelay.setOnClickListener(v -> {
            DelayDialog delayDialog = new DelayDialog(context, trackIndex, fxState.delayMix, fxState.delayTimeMs, fxState.delayFeedback,
                    (tIdx, mix, timeMs, feedback) -> {
                        fxState.delayMix = mix;
                        fxState.delayTimeMs = timeMs;
                        fxState.delayFeedback = feedback;
                        NativeAudio.setTrackDelayParams(tIdx, mix, timeMs, feedback);
                    });
            delayDialog.show();
        });

        dialog.show();
    }

    private void updateToggleButton(ImageButton btn, boolean enabled) {
        if (btn != null) {
            btn.setBackgroundTintList(ColorStateList.valueOf(enabled ? 0xFF34C759 : 0xFFFF3B30)); // Vert si ON, Rouge si OFF
        }
    }
}
