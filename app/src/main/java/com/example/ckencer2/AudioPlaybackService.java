package com.example.ckencer2;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

public class AudioPlaybackService extends Service {

    public static final String CHANNEL_ID = "ckencer2_playback_channel";
    public static final int NOTIFICATION_ID = 1001;

    public static final String EXTRA_PLAYING = "extra_playing";
    public static final String EXTRA_PATTERN_NAME = "extra_pattern_name";

    private static String lastPatternName = "Pattern Beat 1";

    public static void startOrUpdateService(Context context, boolean playing, String patternName) {
        if (patternName != null && !patternName.isEmpty()) {
            lastPatternName = patternName;
        }

        Intent intent = new Intent(context, AudioPlaybackService.class);
        intent.putExtra(EXTRA_PLAYING, playing);
        intent.putExtra(EXTRA_PATTERN_NAME, lastPatternName);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stopService(Context context) {
        Intent intent = new Intent(context, AudioPlaybackService.class);
        context.stopService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean playing = false;
        if (intent != null) {
            playing = intent.getBooleanExtra(EXTRA_PLAYING, false);
            String name = intent.getStringExtra(EXTRA_PATTERN_NAME);
            if (name != null) {
                lastPatternName = name;
            }
        }

        Notification notification = buildNotification(playing, lastPatternName);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        return START_STICKY;
    }

    private Notification buildNotification(boolean playing, String patternName) {
        Intent openAppIntent = new Intent(this, MainActivity.class);
        PendingIntent contentPendingIntent = PendingIntent.getActivity(
                this, 0, openAppIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent playPauseIntent = new Intent(this, NotificationActionReceiver.class);
        playPauseIntent.setAction(NotificationActionReceiver.ACTION_PLAY_PAUSE);
        PendingIntent playPausePendingIntent = PendingIntent.getBroadcast(
                this, 1, playPauseIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, NotificationActionReceiver.class);
        stopIntent.setAction(NotificationActionReceiver.ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getBroadcast(
                this, 2, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int playIcon = playing ? R.drawable.ic_pause_bars : R.drawable.ic_play_triangle;
        String playTitle = playing ? "Pause" : "Play";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("CKencer2 Sequencer")
                .setContentText(patternName)
                .setSmallIcon(R.drawable.ic_play_triangle)
                .setContentIntent(contentPendingIntent)
                .setOngoing(playing)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .addAction(playIcon, playTitle, playPausePendingIntent)
                .addAction(R.drawable.ic_stop_square, "Stop", stopPendingIntent);

        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Lecture Sequencer CKencer2",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Contrôles de lecture du séquenceur drum machine");
            channel.setSound(null, null);
            channel.enableVibration(false);

            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
