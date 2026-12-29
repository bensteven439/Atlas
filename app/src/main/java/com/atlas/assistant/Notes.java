package com.atlas.assistant;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Reads current notifications aloud. They are never sent to the AI or saved. */
public class Notes extends NotificationListenerService {
    private static Notes on;
    @Override public void onListenerConnected() { on = this; }
    @Override public void onListenerDisconnected() { on = null; }

    static String read(Context c, boolean messages) {
        if (on == null) {
            c.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Turn on notification access for Atlas, then ask again.";
        }
        StringBuilder out = new StringBuilder();
        int count = 0;
        for (StatusBarNotification s : on.getActiveNotifications()) {
            Notification n = s.getNotification();
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE), text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null || s.isOngoing() || (messages && !Notification.CATEGORY_MESSAGE.equals(n.category))) continue;
            out.append(title).append(": ").append(text == null ? "" : text).append(".\n");
            if (++count == 8) break;
        }
        return count == 0 ? "Nothing new." : out.toString();
    }
}
