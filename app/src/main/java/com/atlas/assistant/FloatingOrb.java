package com.atlas.assistant;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/** A small glowing button over other apps. Tap to talk, drag to move, hold to remove. */
public class FloatingOrb extends Service {
    private View orb;
    private static View shown;
    static boolean isShowing() { return shown != null; }
    private static ObjectAnimator wave;
    static void level(float rms) { if (shown != null) size(0.7f + Math.max(0, Math.min(rms, 10)) * 0.03f); }
    private static void size(float s) { shown.setScaleX(s); shown.setScaleY(s); }
    static void react(String state) {
        if (shown == null) return;
        if (wave != null) wave.cancel();
        size(state.isEmpty() ? 0.65f : 0.8f);
        if (state.equals("speaking") || state.equals("processing")) {
            wave = ObjectAnimator.ofPropertyValuesHolder(shown, android.animation.PropertyValuesHolder.ofFloat("scaleX", 0.65f, 1f),
                    android.animation.PropertyValuesHolder.ofFloat("scaleY", 0.65f, 1f));
            wave.setDuration(state.equals("speaking") ? 300 : 700);
            wave.setRepeatCount(ValueAnimator.INFINITE);
            wave.setRepeatMode(ValueAnimator.REVERSE);
            wave.start();
        }
    }
    private WindowManager wm;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("orb", "Floating orb", NotificationManager.IMPORTANCE_LOW));
        Notification note = new Notification.Builder(this, "orb")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Atlas orb is on").setContentText("Hold the orb to remove it").build();
        // The orb itself never touches the microphone; listening happens in MainActivity, so it
        // only declares the overlay-button use case, not a microphone foreground-service type.
        if (android.os.Build.VERSION.SDK_INT >= 34) startForeground(7, note, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7, note);
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        wm = getSystemService(WindowManager.class);
        final float d = getResources().getDisplayMetrics().density;
        int size = (int) (88 * d);
        GradientDrawable glow = new GradientDrawable();
        glow.setShape(GradientDrawable.OVAL);
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(size / 2f);
        glow.setColors(new int[]{0xFFFFFFFF, 0xFF28C8FF, 0x2228C8FF});
        orb = new View(this);
        orb.setBackground(glow);
        orb.setContentDescription("Talk to Jarvis");
        final WindowManager.LayoutParams p = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.y = (int) (200 * d);
        ObjectAnimator pulse = ObjectAnimator.ofFloat(orb, "alpha", 0.65f, 1f);
        pulse.setDuration(900);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.start();
        orb.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            int startX, startY;
            long down;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getRawX(); y = e.getRawY(); startX = p.x; startY = p.y; down = e.getEventTime();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        p.x = startX + (int) (e.getRawX() - x);
                        p.y = startY + (int) (e.getRawY() - y);
                        wm.updateViewLayout(v, p);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (Math.hypot(e.getRawX() - x, e.getRawY() - y) < 10 * d) {
                            if (e.getEventTime() - down > 600) stopSelf(); else if (MainActivity.live != null) MainActivity.live.orbListen(); else open();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        wm.addView(orb, p);
        shown = orb;
        size(0.65f);
    }

    private void open() {
        startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_ASSIST)
                .putExtra("jarvis", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    @Override public void onDestroy() {
        if (orb != null) try { wm.removeView(orb); } catch (Exception ignored) { }
        orb = null;
        shown = null;
        super.onDestroy();
    }
}
