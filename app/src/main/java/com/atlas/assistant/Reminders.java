package com.atlas.assistant;

import android.app.*;
import android.content.*;
import java.util.Calendar;
import org.json.JSONObject;

public class Reminders extends BroadcastReceiver {
    static SharedPreferences store(Context c) { return c.getSharedPreferences("reminders", 0); }

    static PendingIntent pending(Context c, int id) {
        return PendingIntent.getBroadcast(c, id, new Intent(c, Reminders.class).putExtra("id", id),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void save(Context c, int id, long time, String text, int days) throws Exception {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending(c, id));
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending(c, id));
        store(c).edit().putString("" + id, new JSONObject().put("t", time).put("text", text).put("days", days).toString()).apply();
    }

    static void cancel(Context c, int id) {
        c.getSystemService(AlarmManager.class).cancel(pending(c, id));
        store(c).edit().remove("" + id).apply();
    }

    @Override public void onReceive(Context c, Intent i) {
        try {
            if (i.getAction() != null) {
                for (String key : store(c).getAll().keySet()) {
                    JSONObject r = new JSONObject(store(c).getString(key, ""));
                    save(c, Integer.parseInt(key), r.getLong("t"), r.getString("text"), r.getInt("days"));
                }
                return;
            }
            int id = i.getIntExtra("id", 0);
            String saved = store(c).getString("" + id, null);
            if (saved == null) return;
            JSONObject r = new JSONObject(saved);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH));
            nm.notify(id, new Notification.Builder(c, "reminders")
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Atlas reminder").setContentText(r.getString("text")).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, id, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build());
            String say = "Reminder. " + r.getString("text");
            android.speech.tts.TextToSpeech[] voice = new android.speech.tts.TextToSpeech[1];
            voice[0] = new android.speech.tts.TextToSpeech(c.getApplicationContext(), ok -> { if (ok == 0) voice[0].speak(say, 0, null, "r"); });
            int days = r.getInt("days");
            if (days == 0) { cancel(c, id); return; }
            Calendar next = Calendar.getInstance();
            next.setTimeInMillis(r.getLong("t"));
            while (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DATE, days);
            save(c, id, next.getTimeInMillis(), r.getString("text"), days);
        } catch (Exception e) {
            android.util.Log.e("Atlas", "Reminder failed", e);
        }
    }
}
