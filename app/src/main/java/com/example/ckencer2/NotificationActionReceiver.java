package com.example.ckencer2;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class NotificationActionReceiver extends BroadcastReceiver {

    public static final String ACTION_PLAY_PAUSE = "com.example.ckencer2.ACTION_PLAY_PAUSE";
    public static final String ACTION_STOP = "com.example.ckencer2.ACTION_STOP";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;

        String action = intent.getAction();
        if (ACTION_PLAY_PAUSE.equals(action)) {
            boolean isPlaying = !NativeAudio.isSequencerPlaying();
            NativeAudio.setSequencerPlaying(isPlaying);
            if (isPlaying) {
                NativeAudio.startSequencerStream();
            }
            AudioPlaybackService.startOrUpdateService(context, isPlaying, null);
        } else if (ACTION_STOP.equals(action)) {
            NativeAudio.setSequencerPlaying(false);
            NativeAudio.stopSequencerStream();
            NativeAudio.restartSequencer();
            AudioPlaybackService.stopService(context);
        }
    }
}
