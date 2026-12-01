package com.example.ckencer2;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;

public class ReverbDialog {

    public interface OnReverbUpdatedListener {
        void onReverbUpdated(int trackIndex, float mix, float roomSize, float damping);
    }

    private final Context context;
    private final int trackIndex;
    private float mix;
    private float roomSize;
    private float damping;
    private final OnReverbUpdatedListener listener;

    public ReverbDialog(Context context, int trackIndex, float mix, float roomSize, float damping, OnReverbUpdatedListener listener) {
        this.context = context;
        this.trackIndex = trackIndex;
        this.mix = mix;
        this.roomSize = roomSize;
        this.damping = damping;
        this.listener = listener;
    }

    public void show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_reverb, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView tvTitle = view.findViewById(R.id.tv_reverb_title);
        if (tvTitle != null) {
            tvTitle.setText("Réverbération - Piste " + (trackIndex + 1));
        }

        Button btnClose = view.findViewById(R.id.btn_close_reverb);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        TextView tvMix = view.findViewById(R.id.tv_reverb_mix_label);
        SeekBar sbMix = view.findViewById(R.id.sb_reverb_mix);

        TextView tvRoom = view.findViewById(R.id.tv_reverb_room_label);
        SeekBar sbRoom = view.findViewById(R.id.sb_reverb_room);

        TextView tvDamp = view.findViewById(R.id.tv_reverb_damp_label);
        SeekBar sbDamp = view.findViewById(R.id.sb_reverb_damp);

        sbMix.setProgress((int) (mix * 100));
        tvMix.setText("Dosage (Mix) : " + (int) (mix * 100) + "%");

        sbRoom.setProgress((int) (roomSize * 100));
        tvRoom.setText("Taille de pièce : " + (int) (roomSize * 100) + "%");

        sbDamp.setProgress((int) (damping * 100));
        tvDamp.setText("Amortissement : " + (int) (damping * 100) + "%");

        sbMix.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                mix = progress / 100.0f;
                tvMix.setText("Dosage (Mix) : " + progress + "%");
                if (listener != null) listener.onReverbUpdated(trackIndex, mix, roomSize, damping);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        sbRoom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                roomSize = Math.max(0.1f, progress / 100.0f);
                tvRoom.setText("Taille de pièce : " + progress + "%");
                if (listener != null) listener.onReverbUpdated(trackIndex, mix, roomSize, damping);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        sbDamp.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                damping = progress / 100.0f;
                tvDamp.setText("Amortissement : " + progress + "%");
                if (listener != null) listener.onReverbUpdated(trackIndex, mix, roomSize, damping);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        dialog.show();
    }
}
