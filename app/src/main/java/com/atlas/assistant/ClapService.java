package com.atlas.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.IBinder;
import android.os.SystemClock;

/** Wakes Atlas on three claps. Sound is only measured for loudness, never saved or sent. */
public class ClapService extends Service {
    static volatile boolean paused;
    private volatile boolean running;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_NOT_STICKY; }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("clap", "Clap to wake", NotificationManager.IMPORTANCE_LOW));
        startForeground(8, new Notification.Builder(this, "clap")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Atlas is listening for three claps")
                .setContentText("Say \"clap off\" in Atlas to stop").build());
        running = true;
        new Thread(this::listen).start();
    }

    private void listen() {
        AudioRecord mic = null;
        try {
            short[] buf = new short[512];
            double floor = 500, prev = 0, onset = 0;
            int since = -1, claps = 0;
            long lastClap = 0;
            while (running) {
                if (paused) {
                    if (mic != null) { mic.release(); mic = null; }
                    Thread.sleep(300);
                    continue;
                }
                if (mic == null) {
                    mic = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, 8192);
                    mic.startRecording();
                }
                int n = mic.read(buf, 0, buf.length);
                if (n <= 0) { Thread.sleep(50); continue; }
                int peak = 0, crossings = 0;
                long sum = 0;
                for (int k = 0; k < n; k++) {
                    int a = Math.abs(buf[k]);
                    if (a > peak) peak = a;
                    sum += a;
                    if (k > 0 && (buf[k] >= 0) != (buf[k - 1] >= 0)) crossings++;
                }
                double avg = sum / (double) n;
                long now = SystemClock.elapsedRealtime();
                if (since >= 0) {
                    since++;
                    if (since == 1) onset = Math.max(onset, avg);
                    // A clap is over within 160 ms. A cough, voice or dragged object is still sounding.
                    if (since == 5) {
                        if (avg < onset * 0.2) {
                            claps = now - lastClap < 900 ? claps + 1 : 1;
                            lastClap = now;
                        } else claps = 0;
                        since = -1;
                        if (claps >= 3) {
                            claps = 0;
                            startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_ASSIST)
                                    .putExtra("jarvis", true)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                            Thread.sleep(2500);
                        }
                    }
                } else if (peak > 14000 && avg > floor * 6 && prev < avg * 0.35 && crossings > n * 0.12) {
                    since = 0;
                    onset = avg;
                }
                prev = avg;
                floor = floor * 0.95 + avg * 0.05;
            }
        } catch (Exception e) {
            stopSelf();
        } finally {
            if (mic != null) mic.release();
        }
    }

    @Override public void onDestroy() {
        running = false;
        super.onDestroy();
    }
}
