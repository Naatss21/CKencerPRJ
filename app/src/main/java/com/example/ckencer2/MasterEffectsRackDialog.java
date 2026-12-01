package com.example.ckencer2;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;

public class MasterEffectsRackDialog {

    private final Context context;
    private final TrackFxState masterFxState = new TrackFxState();

    public MasterEffectsRackDialog(Context context) {
        this.context = context;
        masterFxState.eqEnabled = false;
        masterFxState.reverbEnabled = false;
        masterFxState.delayEnabled = false;
    }

    public void show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_master_effects_rack, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        Button btnClose = view.findViewById(R.id.btn_close_master_rack);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        View rowEq = view.findViewById(R.id.row_master_eq);
        ImageButton btnToggleEq = view.findViewById(R.id.btn_toggle_master_eq);

        View rowReverb = view.findViewById(R.id.row_master_reverb);
        ImageButton btnToggleReverb = view.findViewById(R.id.btn_toggle_master_reverb);

        View rowDelay = view.findViewById(R.id.row_master_delay);
        ImageButton btnToggleDelay = view.findViewById(R.id.btn_toggle_master_delay);

        updateToggleButton(btnToggleEq, masterFxState.eqEnabled);
        updateToggleButton(btnToggleReverb, masterFxState.reverbEnabled);
        updateToggleButton(btnToggleDelay, masterFxState.delayEnabled);

        btnToggleEq.setOnClickListener(v -> {
            masterFxState.eqEnabled = !masterFxState.eqEnabled;
            updateToggleButton(btnToggleEq, masterFxState.eqEnabled);
            for (int t = 0; t < 4; t++) {
                NativeAudio.setTrackEqEnabled(t, masterFxState.eqEnabled);
            }
        });

        btnToggleReverb.setOnClickListener(v -> {
            masterFxState.reverbEnabled = !masterFxState.reverbEnabled;
            updateToggleButton(btnToggleReverb, masterFxState.reverbEnabled);
            for (int t = 0; t < 4; t++) {
                NativeAudio.setTrackReverbEnabled(t, masterFxState.reverbEnabled);
            }
        });

        btnToggleDelay.setOnClickListener(v -> {
            masterFxState.delayEnabled = !masterFxState.delayEnabled;
            updateToggleButton(btnToggleDelay, masterFxState.delayEnabled);
            for (int t = 0; t < 4; t++) {
                NativeAudio.setTrackDelayEnabled(t, masterFxState.delayEnabled);
            }
        });

        rowEq.setOnClickListener(v -> {
            ParametricEqDialog eqDialog = new ParametricEqDialog(context, -1, masterFxState.eqBands,
                    (tIdx, bandIdx, type, freq, gainDb, slope) -> {
                        for (int t = 0; t < 4; t++) {
                            NativeAudio.setTrackEqBand(t, bandIdx, type, freq, gainDb, slope);
                        }
                    });
            eqDialog.show();
        });

        rowReverb.setOnClickListener(v -> {
            ReverbDialog reverbDialog = new ReverbDialog(context, -1, masterFxState.reverbMix, masterFxState.reverbRoomSize, masterFxState.reverbDamping,
                    (tIdx, mix, roomSize, damping) -> {
                        masterFxState.reverbMix = mix;
                        masterFxState.reverbRoomSize = roomSize;
                        masterFxState.reverbDamping = damping;
                        for (int t = 0; t < 4; t++) {
                            NativeAudio.setTrackReverbParams(t, mix, roomSize, damping);
                        }
                    });
            reverbDialog.show();
        });

        rowDelay.setOnClickListener(v -> {
            DelayDialog delayDialog = new DelayDialog(context, -1, masterFxState.delayMix, masterFxState.delayTimeMs, masterFxState.delayFeedback,
                    (tIdx, mix, timeMs, feedback) -> {
                        masterFxState.delayMix = mix;
                        masterFxState.delayTimeMs = timeMs;
                        masterFxState.delayFeedback = feedback;
                        for (int t = 0; t < 4; t++) {
                            NativeAudio.setTrackDelayParams(t, mix, timeMs, feedback);
                        }
                    });
            delayDialog.show();
        });

        dialog.show();
    }

    private void updateToggleButton(ImageButton btn, boolean enabled) {
        if (btn != null) {
            btn.setBackgroundTintList(ColorStateList.valueOf(enabled ? 0xFF34C759 : 0xFFFF3B30));
        }
    }
}
