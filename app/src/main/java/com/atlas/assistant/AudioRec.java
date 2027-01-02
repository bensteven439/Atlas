package com.atlas.assistant;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import java.io.File;

/** Voice-controlled audio recording, separate from the 10-second song-ID clip in Music.java. */
final class AudioRec {
    private static MediaRecorder rec;
    private static File file;
    private static boolean paused;

    static synchronized String control(Context c, String action) {
        try {
            switch (action) {
                case "start": {
                    if (rec != null) return "A recording is already in progress.";
                    File dir = c.getExternalFilesDir("Music");
                    if (dir != null) dir.mkdirs();
                    file = new File(dir, "Atlas_" + System.currentTimeMillis() + ".m4a");
                    rec = new MediaRecorder();
                    rec.setAudioSource(MediaRecorder.AudioSource.MIC);
                    rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                    rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                    rec.setOutputFile(file.getPath());
                    rec.prepare();
                    rec.start();
                    paused = false;
                    return "Recording started.";
                }
                case "pause": {
                    if (rec == null) return "Nothing is recording.";
                    if (Build.VERSION.SDK_INT < 24) return "Pausing isn't supported on this Android version.";
                    if (paused) return "Already paused.";
                    rec.pause();
                    paused = true;
                    return "Paused.";
                }
                case "resume": {
                    if (rec == null) return "Nothing is recording.";
                    if (!paused) return "It isn't paused.";
                    rec.resume();
                    paused = false;
                    return "Resumed.";
                }
                case "stop": {
                    if (rec == null) return "Nothing is recording.";
                    rec.stop();
                    rec.release();
                    String path = file.getPath();
                    rec = null;
                    file = null;
                    paused = false;
                    return "Saved to " + path;
                }
                default:
                    return "Unknown recording action.";
            }
        } catch (Exception e) {
            if (rec != null) { try { rec.release(); } catch (Exception ignore) {} }
            rec = null; file = null; paused = false;
            return "Recording failed: " + e.getMessage();
        }
    }
}
