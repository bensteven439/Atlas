package com.atlas.assistant;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.webkit.*;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Scanner;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private WebView web;
    static MainActivity live;
    private String pendingDrive;
    private boolean wake, resumed;
    private void rearm() {
        timer.postDelayed(() -> {
            if (!wake || !resumed || ear != null) return;
            if (tts.isSpeaking()) rearm(); else startListening();
        }, 900);
    }
    private boolean fromOrb;
    void orbListen() { ClapService.busyUntil = android.os.SystemClock.elapsedRealtime() + 15000; fromOrb = true; if (ear != null) finishListening(); else startListening(); }
    private TextToSpeech tts;
    private boolean ready;
    private ValueCallback<android.net.Uri[]> picker;
    private String pendingBackup;

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 8 || req == 9) {
            String text = Phone.drive(this, req, res, data, pendingDrive);
            if (text != null) js("fromDrive(" + JSONObject.quote(text) + ")");
            return;
        }
        if (req == 6) {
            String text = pendingBackup;
            pendingBackup = null;
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            if (text == null) { js("alert('Please tap Export again.')"); return; }
            try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                out.write(text.getBytes("UTF-8"));
                js("alert('Backup saved.')");
            } catch (Exception e) { js("alert('The backup could not be saved.')"); }
            return;
        }
        if (req != 4 || picker == null) return;
        android.net.Uri[] uris = null;
        if (res == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                uris = new android.net.Uri[data.getClipData().getItemCount()];
                for (int k = 0; k < uris.length; k++) uris[k] = data.getClipData().getItemAt(k).getUri();
            } else if (data.getData() != null) uris = new android.net.Uri[]{data.getData()};
        }
        picker.onReceiveValue(uris);
        picker = null;
    }
    // Voice: listens inside the app (no Google box) and keeps going until "I'm done" or a pause
    private static final String DONE = "(?i)[\\s,.]*\\b(i['\u2019]?m|i am) done[.!\\s]*$";
    private SpeechRecognizer ear;
    private final StringBuilder said = new StringBuilder();
    private ArrayList<String> alternatives;
    private int parts;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable quiet = this::finishListening;

    private void startListening() {
        tts.stop();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { js("state('');note('No speech recognition service found on this phone.')"); return; }
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) { requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 3); return; }
        said.setLength(0);
        alternatives = null;
        parts = 0;
        hear();
    }

    private void stopEar() {
        timer.removeCallbacks(quiet);
        if (ear != null) { ear.destroy(); ear = null; }
    }

    private static ArrayList<String> words(Bundle b) {
        ArrayList<String> list = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list == null ? new ArrayList<String>() : list;
    }

    private void hear() {
        stopEar();
        final SpeechRecognizer r = SpeechRecognizer.createSpeechRecognizer(this);
        ear = r;
        r.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { if (r == ear) js("state('listening')"); }
            @Override public void onBeginningOfSpeech() { if (r == ear) timer.removeCallbacks(quiet); }
            @Override public void onRmsChanged(float level) { FloatingOrb.level(level); }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onEvent(int type, Bundle b) {}
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> list = words(b);
                if (r != ear || list.isEmpty() || list.get(0).isEmpty()) return;
                timer.removeCallbacks(quiet);
                js("hearing(" + JSONObject.quote((said + " " + list.get(0)).trim()) + ")");
            }
            @Override public void onResults(Bundle b) {
                if (r != ear) return;
                ArrayList<String> list = words(b);
                if (!list.isEmpty() && !list.get(0).isEmpty()) {
                    if (said.length() > 0) said.append(' ');
                    said.append(list.get(0));
                    alternatives = list;
                    parts++;
                    js("hearing(" + JSONObject.quote(said.toString()) + ")");
                }
                if (java.util.regex.Pattern.compile(DONE).matcher(said).find()) { finishListening(); return; }
                hear();
                if (said.length() > 0) timer.postDelayed(quiet, 4000);
            }
            @Override public void onError(int error) {
                if (r != ear) return;
                if (said.length() > 0) { finishListening(); return; }
                stopEar();
                js("state('')");
                rearm();
                if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
                    js("note('Voice needs a connection right now.')");
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        r.startListening(i);
    }

    private void finishListening() {
        stopEar();
        String text = said.toString().replaceAll(DONE, "").trim();
        said.setLength(0);
        js("state('')");
        rearm();
        if (text.isEmpty() || (wake && !text.toLowerCase().matches("(wake up |hey )?(jarvis|atlas).*"))) return;
        boolean orb = fromOrb;
        fromOrb = false;
        if (orb && text.toLowerCase().matches("(open )?(the )?(jarvis|atlas) app[.!]?")) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return;
        }
        ArrayList<String> list = new ArrayList<>();
        if (parts == 1 && alternatives != null) for (String a : alternatives) list.add(a.replaceAll(DONE, ""));
        else list.add(text);
        js("alts=" + new org.json.JSONArray(list) + ";onVoice(" + JSONObject.quote(text) + ")");
    }

    @Override public void onRequestPermissionsResult(int req, String[] names, int[] results) {
        if (req != 3) return;
        if (results.length > 0 && results[0] == 0) startListening();
        else js("state('');note('Allow the microphone for Atlas in your phone settings to use voice.')");
    }

    @Override protected void onResume() { super.onResume(); ClapService.paused = true; resumed = true; rearm(); }

    @Override protected void onPause() {
        ClapService.paused = false;
        resumed = false;
        if (ear != null) { stopEar(); said.setLength(0); js("state('')"); }
        super.onPause();
    }

    static String norm(String s) { return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }

    // First letter plus consonants, so "leeches" sounds like "lichess"
    static String sound(String s) {
        return s.isEmpty() ? s : s.charAt(0) + s.substring(1).replaceAll("[aeiouy]", "").replaceAll("(.)\\1+", "$1");
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (ready) assist(i);
    }

    private void assist(Intent i) {
        if (!Intent.ACTION_ASSIST.equals(i.getAction()) || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        js("summon(" + i.getBooleanExtra("jarvis", false) + ")");
        setIntent(new Intent());
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        tts = new TextToSpeech(this, status -> {});
        tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override public void onStart(String id) { ui("state('speaking')"); }
            @Override public void onDone(String id) { ui("spoke()"); }
            @Override public void onError(String id) { ui("state('')"); }
            @Override public void onStop(String id, boolean interrupted) { ui("state('')"); }
        });
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        live = this;
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<android.net.Uri[]> done, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = done;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(i, 4); } catch (Exception e) { picker = null; return false; }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                android.net.Uri u = r.getUrl();
                if (!"atlas.local".equals(u.getHost())) return null;
                try {
                    return new WebResourceResponse("text/javascript", "UTF-8", getAssets().open(u.getLastPathSegment()));
                } catch (Exception e) { return null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true; // never load outside pages next to the native bridge
            }
            @Override public void onPageFinished(WebView v, String url) {
                ready = true;
                assist(getIntent());
            }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        setContentView(web);
        try (InputStream in = getAssets().open("index.html")) {
            String html = new Scanner(in, "UTF-8").useDelimiter("\\A").next();
            web.loadDataWithBaseURL("https://atlas.local/", html, "text/html", "UTF-8", null);
        } catch (Exception e) {
            web.loadData("Atlas could not load.", "text/plain", "UTF-8");
        }
    }

    class Bridge {
        @JavascriptInterface public void files() { startActivity(new Intent(MainActivity.this, FilesActivity.class)); }
        @JavascriptInterface public void listen() {
            // A second tap on the orb sends what has been heard
            runOnUiThread(() -> { if (ear != null) finishListening(); else startListening(); });
        }
        @JavascriptInterface public boolean act(String kind, String value) {
            try {
                Intent i;
                if (kind.equals("home")) i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                else if (kind.equals("alarm")) {
                    String[] t = value.split(":");
                    i = new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                            .putExtra(android.provider.AlarmClock.EXTRA_HOUR, Integer.parseInt(t[0]))
                            .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, Integer.parseInt(t[1]));
                } else if (kind.equals("timer")) i = new Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                        .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, Integer.parseInt(value));
                else i = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")).putExtra("sms_body", value);
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public boolean orb(boolean on) {
            Intent s = new Intent(MainActivity.this, FloatingOrb.class);
            if (!on) { stopService(s); return true; }
            if (!android.provider.Settings.canDrawOverlays(MainActivity.this)) {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName())));
                return false;
            }
            startForegroundService(s);
            return true;
        }
        @JavascriptInterface public boolean control(String what, int level) {
            try {
                if (what.equals("volume")) {
                    getSystemService(android.media.AudioManager.class).adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,
                            level > 0 ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER,
                            android.media.AudioManager.FLAG_SHOW_UI);
                    return true;
                }
                if (what.equals("brightness")) {
                    if (!android.provider.Settings.System.canWrite(MainActivity.this)) {
                        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                android.net.Uri.parse("package:" + getPackageName())));
                        return false;
                    }
                    android.provider.Settings.System.putInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                    return android.provider.Settings.System.putInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS, level);
                }
                startActivity(new Intent(what.equals("wifi") ? android.provider.Settings.ACTION_WIFI_SETTINGS
                        : android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public String clap(boolean on) {
            Intent s = new Intent(MainActivity.this, ClapService.class);
            if (!on) { stopService(s); return "Clap to wake is off."; }
            if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
                runOnUiThread(() -> requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 5));
                return "Allow the microphone, then turn clap wake on again.";
            }
            if (!android.provider.Settings.canDrawOverlays(MainActivity.this)) {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName())));
                return "Allow Atlas to display over other apps, then turn clap wake on again.";
            }
            ClapService.paused = true;
            startForegroundService(s);
            return "Clap to wake is on. Leave the app, then clap three times.";
        }
        @JavascriptInterface public void tavily(String body, String key) {
            new Thread(() -> {
                String out = "";
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://api.tavily.com/search").openConnection();
                    c.setRequestMethod("POST");
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(12000);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    if (key.isEmpty()) c.setRequestProperty("X-Tavily-Access-Mode", "keyless");
                    else c.setRequestProperty("Authorization", "Bearer " + key);
                    c.getOutputStream().write(body.getBytes("UTF-8"));
                    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = c.getInputStream()) {
                        byte[] part = new byte[4096];
                        for (int n; (n = in.read(part)) > 0; ) bytes.write(part, 0, n);
                    }
                    out = bytes.toString("UTF-8");
                } catch (Exception ignored) { }
                final String result = out;
                runOnUiThread(() -> js("tavilyDone(" + JSONObject.quote(result) + ")"));
            }).start();
        }
        @JavascriptInterface public String device() {
            android.os.BatteryManager b = getSystemService(android.os.BatteryManager.class);
            android.os.StatFs s = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            return "{\"battery\":" + b.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    + ",\"charging\":" + b.isCharging() + ",\"free\":" + s.getAvailableBytes() + ",\"total\":" + s.getTotalBytes() + "}";
        }
        @JavascriptInterface public void speak(String text) { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "atlas"); }
        @JavascriptInterface public void stop() { tts.stop(); }
        @JavascriptInterface public void orbState(String s) { runOnUiThread(() -> { FloatingOrb.react(s); Music.duck(s.equals("listening") || s.equals("speaking")); }); }
        @JavascriptInterface public String play(String q) {
            String p = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE";
            if (checkSelfPermission(p) != 0) { runOnUiThread(() -> requestPermissions(new String[]{p}, 7)); return "permission"; }
            return Music.play(MainActivity.this, q);
        }
        @JavascriptInterface public void wake(boolean on) { runOnUiThread(() -> { wake = on; if (on) rearm(); else stopEar(); }); }
        @JavascriptInterface public String call(String who) { return Phone.call(MainActivity.this, who); }
        @JavascriptInterface public String notifications(boolean messages) { return Notes.read(MainActivity.this, messages); }
        @JavascriptInterface public void driveSave(String data) { new Thread(() -> Phone.write(MainActivity.this, data)).start(); }
        @JavascriptInterface public void driveConnect(String data) {
            runOnUiThread(() -> { pendingDrive = data; startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "jarvis_data.json"), 8); });
        }
        @JavascriptInterface public void driveLoad() {
            runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 9));
        }
        @JavascriptInterface public String hands(String action, String arg) { return Hands.run(MainActivity.this, action, arg); }
        @JavascriptInterface public void answer(String text) {
            android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
            nm.createNotificationChannel(new android.app.NotificationChannel("answers", "Answers", android.app.NotificationManager.IMPORTANCE_DEFAULT));
            nm.notify(9, new android.app.Notification.Builder(MainActivity.this, "answers").setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Atlas").setContentText(text).setStyle(new android.app.Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build());
        }
        @JavascriptInterface public void stopMusic() { Music.stop(); }
        @JavascriptInterface public void identify(String key) {
            ClapService.busyUntil = android.os.SystemClock.elapsedRealtime() + 14000;
            runOnUiThread(() -> { stopEar(); Music.stop(); });
            new Thread(() -> ui("songFound(" + JSONObject.quote(Music.identify(MainActivity.this, key)) + ")")).start();
        }
        @JavascriptInterface public void speakAs(String text, boolean british, int n) {
            try {
                java.util.TreeMap<String, android.speech.tts.Voice> gb = new java.util.TreeMap<>();
                if (british) for (android.speech.tts.Voice v : tts.getVoices())
                    if (v.getLocale().getLanguage().equals("en") && v.getLocale().getCountry().equals("GB")
                            && !v.isNetworkConnectionRequired() && !v.getFeatures().contains("notInstalled")) gb.put(v.getName(), v);
                tts.setVoice(gb.isEmpty() ? tts.getDefaultVoice()
                        : (android.speech.tts.Voice) gb.values().toArray()[Math.abs(n % gb.size())]);
            } catch (Exception e) { android.util.Log.e("Atlas", "Voice not available", e); }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "atlas");
        }
        @JavascriptInterface public boolean torch(boolean on) {
            try {
                android.hardware.camera2.CameraManager cm = getSystemService(android.hardware.camera2.CameraManager.class);
                for (String id : cm.getCameraIdList())
                    if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                        cm.setTorchMode(id, on);
                        return true;
                    }
            } catch (Exception e) { android.util.Log.e("Atlas", "Torch failed", e); }
            return false;
        }
        @JavascriptInterface public boolean settings() {
            try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); return true; }
            catch (Exception e) { return false; }
        }
        @JavascriptInterface public String schedule(int id, String time, String text, int days) {
            try {
                Reminders.save(MainActivity.this, id, Long.parseLong(time), text, days);
                if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
                return getSystemService(android.app.NotificationManager.class).areNotificationsEnabled() ? "ok" : "blocked";
            } catch (Exception e) { return "error"; }
        }
        @JavascriptInterface public void cancel(int id) { Reminders.cancel(MainActivity.this, id); }
        @JavascriptInterface public void openUrl(String url) {
            if (url.startsWith("https://")) runOnUiThread(() -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))); }
                catch (Exception e) { android.widget.Toast.makeText(MainActivity.this, "No app can open this link", 1).show(); }
            });
        }
        @JavascriptInterface public void voice(int index) {
            try {
                if (index < 0) { tts.setVoice(tts.getDefaultVoice()); return; }
                java.util.TreeMap<String, android.speech.tts.Voice> found = new java.util.TreeMap<>();
                for (android.speech.tts.Voice v : tts.getVoices())
                    if (v.getLocale().getLanguage().equals("en") && !v.isNetworkConnectionRequired()
                            && !v.getFeatures().contains("notInstalled")) found.put(v.getName(), v);
                if (!found.isEmpty())
                    tts.setVoice((android.speech.tts.Voice) found.values().toArray()[index % found.size()]);
            } catch (Exception e) { android.util.Log.e("Atlas", "Voice not available", e); }
        }
        @JavascriptInterface public void pitch(float p) { tts.setPitch(p); }
        @JavascriptInterface public boolean openApp(String name) {
            android.content.pm.PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            String want = norm(name), found = null;
            int best = 0;
            for (android.content.pm.ResolveInfo a : pm.queryIntentActivities(q, 0)) {
                String label = norm(a.loadLabel(pm).toString());
                int score = label.equals(want) ? 3 : want.length() > 1 && label.startsWith(want) ? 2
                        : sound(want).length() > 2 && sound(label).equals(sound(want)) ? 1 : 0;
                if (score > best) { best = score; found = a.activityInfo.packageName; }
            }
            Intent launch = found == null ? null : pm.getLaunchIntentForPackage(found);
            if (launch == null) return false;
            startActivity(launch);
            return true;
        }
        @JavascriptInterface public boolean openPackage(String id) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(id);
            if (launch == null) return false;
            startActivity(launch);
            return true;
        }
        @JavascriptInterface public boolean openIn(String url, String pkg) {
            if (!url.startsWith("https://")) return false;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public void copy(String text) {
            runOnUiThread(() -> getSystemService(android.content.ClipboardManager.class)
                    .setPrimaryClip(android.content.ClipData.newPlainText("Atlas", text)));
        }
        @JavascriptInterface public void rate(float r) { tts.setSpeechRate(r); }
        @JavascriptInterface public void saveFile(String text) {
            runOnUiThread(() -> {
                pendingBackup = text;
                String day = new java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(new java.util.Date());
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, "atlas-backup-" + day + ".json");
                try { startActivityForResult(i, 6); } catch (Exception e) { js("alert('No file app found to save the backup.')"); }
            });
        }
        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(i, "Share from Atlas"));
            });
        }
    }

    private void ui(String code) { runOnUiThread(() -> js(code)); }

    private void js(String code) { web.evaluateJavascript(code, null); }

    @Override protected void onDestroy() { live = null; stopEar(); tts.shutdown(); super.onDestroy(); }
}
