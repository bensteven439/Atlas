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
import java.io.File;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.vosk.Model;
import org.vosk.Recognizer;

/** Wakes Atlas on three claps or "wake up Atlas". Sound is checked on the phone, never saved or sent. */
public class ClapService extends Service {
    static volatile boolean paused;
    static volatile long busyUntil;
    private volatile boolean running;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_NOT_STICKY; }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("clap", "Clap to wake", NotificationManager.IMPORTANCE_LOW));
        startForeground(8, new Notification.Builder(this, "clap")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Say \"wake up Atlas\" or clap three times")
                .setContentText("Say \"clap off\" in Atlas to stop").build());
        running = true;
        new Thread(this::listen).start();
    }

    private Recognizer wakeWords() {
        try {
            File dir = new File(getFilesDir(), "vosk-model-small-en-us-0.15"), ready = new File(dir, "ready");
            if (!ready.exists()) {
                try (ZipInputStream zip = new ZipInputStream(getAssets().open("model.zip"))) {
                    byte[] b = new byte[65536];
                    for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                        if (e.isDirectory()) continue;
                        File f = new File(getFilesDir(), e.getName());
                        f.getParentFile().mkdirs();
                        try (FileOutputStream out = new FileOutputStream(f)) {
                            for (int n; (n = zip.read(b)) > 0; ) out.write(b, 0, n);
                        }
                    }
                }
                ready.createNewFile();
            }
            return new Recognizer(new Model(dir.getPath()), 16000f, "[\"wake up atlas\", \"wake up jarvis\", \"[unk]\"]");
        } catch (Throwable e) {
            android.util.Log.e("Atlas", "Wake words unavailable", e);
            return null;
        }
    }

    private void listen() {
        AudioRecord mic = null;
        try {
            Recognizer words = wakeWords();
            short[] buf = new short[512];
            double floor = 500, prev = 0, onset = 0;
            int since = -1, claps = 0;
            long lastClap = 0;
            while (running) {
                if (paused || SystemClock.elapsedRealtime() < busyUntil) {
                    if (words != null) words.reset();
                    if (mic != null) { mic.release(); mic = null; }
                    Thread.sleep(300);
                    continue;
                }
                if (mic == null) {
                    mic = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, 32000);
                    mic.startRecording();
                }
                int n = mic.read(buf, 0, buf.length);
                if (n <= 0) { Thread.sleep(50); continue; }
                if (words != null && words.acceptWaveForm(buf, n)) {
                    String said = words.getResult();
                    if (said.contains("wake up atlas") || said.contains("wake up jarvis")) {
                        mic.release();
                        mic = null;
                        wake();
                        continue;
                    }
                }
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

    private void wake() {
        busyUntil = SystemClock.elapsedRealtime() + 15000;
        new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 80)
                .startTone(android.media.ToneGenerator.TONE_PROP_BEEP);
        MainActivity app = MainActivity.live;
        if (app != null) app.runOnUiThread(app::orbListen);
        else startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_ASSIST)
                .putExtra("jarvis", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    @Override public void onDestroy() {
        running = false;
        super.onDestroy();
    }
}
