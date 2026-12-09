package com.voicecontrol;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Lit un rappel à voix haute quand l'écoute n'est pas active, puis s'arrête. */
public class SpeakService extends Service {

    private static final String CHANNEL = "voice_reminders";
    private Speaker speaker;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Rappels vocaux",
                NotificationManager.IMPORTANCE_LOW);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle("Rappel")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(2, n);
        }

        String text = intent == null ? null : intent.getStringExtra("text");
        if (text == null || text.isEmpty()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (speaker == null) speaker = new Speaker(this);
        speaker.speak(text, this::stopSelf);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (speaker != null) speaker.shutdown();
        super.onDestroy();
    }
}
