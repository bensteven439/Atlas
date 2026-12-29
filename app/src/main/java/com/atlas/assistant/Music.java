package com.atlas.assistant;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.net.*;

/** Plays songs already on the phone and names songs it hears. */
final class Music {
    private static MediaPlayer player;

    static String play(Context c, String want) {
        Uri all = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        try (Cursor k = c.getContentResolver().query(all, new String[]{"_id", "title", "artist", "_display_name"}, null, null, null)) {
            while (k != null && k.moveToNext()) {
                String name = (k.getString(1) + " " + k.getString(2) + " " + k.getString(3)).toLowerCase();
                boolean hit = true;
                for (String w : want.split("\\s+")) if (!w.equals("by")) hit &= name.contains(w);
                if (!hit) continue;
                stop();
                player = MediaPlayer.create(c.getApplicationContext(), ContentUris.withAppendedId(all, k.getLong(0)));
                if (player == null) continue;
                player.start();
                return "Playing " + k.getString(1);
            }
        } catch (Exception e) { return "error"; }
        return "none";
    }

    static void stop() { if (player != null) { player.release(); player = null; } }

    static void duck(boolean low) { if (player != null) player.setVolume(low ? 0.1f : 1f, low ? 0.1f : 1f); }

    static String identify(Context c, String key) {
        File f = new File(c.getCacheDir(), "clip.m4a");
        MediaRecorder r = new MediaRecorder();
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioSamplingRate(44100);
            r.setAudioEncodingBitRate(128000);
            r.setOutputFile(f.getPath());
            r.prepare();
            r.start();
            Thread.sleep(10000);
            r.stop();
            HttpURLConnection h = (HttpURLConnection) new URL("https://api.audd.io/").openConnection();
            h.setDoOutput(true);
            h.setConnectTimeout(8000);
            h.setReadTimeout(20000);
            h.setRequestProperty("Content-Type", "multipart/form-data; boundary=atlas");
            try (OutputStream o = h.getOutputStream(); InputStream in = new FileInputStream(f)) {
                o.write(("--atlas\r\nContent-Disposition: form-data; name=\"api_token\"\r\n\r\n" + key
                        + "\r\n--atlas\r\nContent-Disposition: form-data; name=\"file\"; filename=\"clip.m4a\"\r\n\r\n").getBytes("UTF-8"));
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                o.write("\r\n--atlas--\r\n".getBytes("UTF-8"));
            }
            try (java.util.Scanner s = new java.util.Scanner(h.getInputStream(), "UTF-8")) { return s.useDelimiter("\\A").next(); }
        } catch (Exception e) { return ""; }
        finally { r.release(); f.delete(); }
    }
}
