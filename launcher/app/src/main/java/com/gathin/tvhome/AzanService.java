package com.gathin.tvhome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

public class AzanService extends Service {
    public static final String ACTION_START = "com.gathin.tvhome.action.START_AZAN";
    public static final String ACTION_STOP = "com.gathin.tvhome.action.STOP_AZAN";
    public static final String EXTRA_PRAYER_NAME = "prayer_name";
    public static final String EXTRA_ZONE_CODE = "zone_code";

    private static final String CHANNEL_ID = "azan_channel";
    private static final int NOTIF_ID = 7071;

    private MediaPlayer mediaPlayer;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private boolean pausedByUs = false;

    @Override
    public void onCreate() {
        super.onCreate();
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            cleanupAndStop(false);
            return START_NOT_STICKY;
        }

        String prayerName = intent != null && intent.getStringExtra(EXTRA_PRAYER_NAME) != null
                ? intent.getStringExtra(EXTRA_PRAYER_NAME) : "Solat";
        String zoneCode = intent != null && intent.getStringExtra(EXTRA_ZONE_CODE) != null
                ? intent.getStringExtra(EXTRA_ZONE_CODE) : "SGR01";

        startForeground(NOTIF_ID, buildNotification(prayerName, zoneCode));

        // 1. Papar nudge overlay di bucu kanan atas (+ Toast sebagai sandaran)
        PrayerNudgeOverlay.show(this, prayerName, zoneCode);
        Toast.makeText(this, "Masuk waktu " + prayerName + " (" + zoneCode + ")", Toast.LENGTH_LONG).show();

        // 2. Minta Audio Focus + best-effort pause media
        requestFocusAndBestEffortPause();

        // 3. Mainkan audio azan
        playAzanAudio(prayerName);

        return START_NOT_STICKY;
    }

    private void requestFocusAndBestEffortPause() {
        if (audioManager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

            audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(true)
                    .build();
            audioManager.requestAudioFocus(audioFocusRequest);
        } else {
            audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
        }

        try {
            long now = SystemClock.uptimeMillis();
            audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
            audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
            pausedByUs = true;
        } catch (Exception ignored) {
            pausedByUs = false;
        }
    }

    private void playAzanAudio(String prayerName) {
        releasePlayer();

        int resId = R.raw.azan;
        if ("Subuh".equalsIgnoreCase(prayerName)) {
            int subuhId = getResources().getIdentifier("azan_subuh", "raw", getPackageName());
            if (subuhId != 0) resId = subuhId;
        }

        mediaPlayer = MediaPlayer.create(getApplicationContext(), resId);
        if (mediaPlayer == null) {
            cleanupAndStop(false);
            return;
        }

        mediaPlayer.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
        );
        mediaPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        mediaPlayer.setOnCompletionListener(mp -> cleanupAndStop(true));
        mediaPlayer.setOnErrorListener((mp, what, extra) -> {
            cleanupAndStop(false);
            return true;
        });
        mediaPlayer.start();
    }

    private void cleanupAndStop(boolean shouldResume) {
        releasePlayer();

        if (audioManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(null);
            }

            if (shouldResume && pausedByUs) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    try {
                        long now = SystemClock.uptimeMillis();
                        audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                        audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                    } catch (Exception ignored) {}
                }, 800);
            }
        }

        pausedByUs = false;
        stopForeground(true);
        stopSelf();
    }

    private void releasePlayer() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Exception ignored) {}
            mediaPlayer = null;
        }
    }

    private Notification buildNotification(String prayerName, String zoneCode) {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Waktu " + prayerName)
                .setContentText("Zon JAKIM: " + zoneCode + " — Azan sedang dimainkan")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Notifikasi Azan",
                    NotificationManager.IMPORTANCE_HIGH
            );
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        releasePlayer();
        super.onDestroy();
    }
}
