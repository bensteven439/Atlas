package com.atlas.assistant;

import android.app.PendingIntent;
import android.content.Intent;
import android.service.quicksettings.TileService;

public class TalkTile extends TileService {
    @Override public void onClick() {
        if (isLocked()) unlockAndRun(this::open); else open();
    }

    private void open() {
        Intent i = new Intent(this, MainActivity.class).setAction(Intent.ACTION_ASSIST)
                .putExtra("jarvis", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (android.os.Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }
}
