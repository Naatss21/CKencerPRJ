package com.example.ckencer2;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;

public class DelayDialog {

    public interface OnDelayUpdatedListener {
        void onDelayUpdated(int trackIndex, float mix, float timeMs, float feedback);
    }

    private final Context context;
    private final int trackIndex;
    private float mix;
    private float timeMs;
    private float feedback;
    private final OnDelayUpdatedListener listener;

    public DelayDialog(Context context, int trackIndex, float mix, float timeMs, float feedback, OnDelayUpdatedListener listener) {
        this.context = context;
        this.trackIndex = trackIndex;
        this.mix = mix;
        this.timeMs = timeMs;
        this.feedback = feedback;
        this.listener = listener;
    }

    public void show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_delay, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView tvTitle = view.findViewById(R.id.tv_delay_title);
        if (tvTitle != null) {
            tvTitle.setText("Délai / Écho - Piste " + (trackIndex + 1));
        }

        Button btnClose = view.findViewById(R.id.btn_close_delay);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        TextView tvMix = view.findViewById(R.id.tv_delay_mix_label);
        SeekBar sbMix = view.findViewById(R.id.sb_delay_mix);

        TextView tvTime = view.findViewById(R.id.tv_delay_time_label);
        SeekBar sbTime = view.findViewById(R.id.sb_delay_time);

        TextView tvFb = view.findViewById(R.id.tv_delay_feedback_label);
        SeekBar sbFb = view.findViewById(R.id.sb_delay_feedback);

        sbMix.setProgress((int) (mix * 100));
        tvMix.setText("Dosage (Mix) : " + (int) (mix * 100) + "%");

        sbTime.setProgress((int) timeMs);
        tvTime.setText("Temps : " + (int) timeMs + " ms");

        sbFb.setProgress((int) (feedback * 100));
        tvFb.setText("Répétitions (Feedback) : " + (int) (feedback * 100) + "%");

        sbMix.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                mix = progress / 100.0f;
                tvMix.setText("Dosage (Mix) : " + progress + "%");
                if (listener != null) listener.onDelayUpdated(trackIndex, mix, timeMs, feedback);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        sbTime.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                timeMs = Math.max(20.0f, (float) progress);
                tvTime.setText("Temps : " + progress + " ms");
                if (listener != null) listener.onDelayUpdated(trackIndex, mix, timeMs, feedback);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        sbFb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                feedback = progress / 100.0f;
                tvFb.setText("Répétitions (Feedback) : " + progress + "%");
                if (listener != null) listener.onDelayUpdated(trackIndex, mix, timeMs, feedback);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        dialog.show();
    }
}
