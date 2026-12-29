package com.atlas.assistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;

final class Phone {
    static String call(Activity a, String who) {
        String number = who.matches("[+0-9 ]+") ? who : null;
        if (number == null) {
            if (a.checkSelfPermission("android.permission.READ_CONTACTS") != 0) {
                a.requestPermissions(new String[]{"android.permission.READ_CONTACTS"}, 10);
                return "Allow contacts, then ask again.";
            }
            Uri find = Uri.withAppendedPath(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(who));
            try (Cursor c = a.getContentResolver().query(find, new String[]{"data1"}, null, null, null)) {
                if (c != null && c.moveToFirst()) number = c.getString(0);
            }
        }
        if (number == null) return "I could not find " + who + " in your contacts.";
        a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return "The dialer is ready for " + who + ". Press call.";
    }

    static void write(Context c, String data) {
        String uri = c.getSharedPreferences("drive", 0).getString("uri", null);
        if (uri == null) return;
        try (java.io.OutputStream o = c.getContentResolver().openOutputStream(Uri.parse(uri), "wt")) {
            o.write(data.getBytes("UTF-8"));
        } catch (Exception e) { android.util.Log.e("Atlas", "Drive save failed", e); }
    }

    static String drive(Activity a, int req, int res, Intent d, String data) {
        if (res != Activity.RESULT_OK || d == null || d.getData() == null) return null;
        Uri u = d.getData();
        try {
            if (req == 8) {
                a.getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                a.getSharedPreferences("drive", 0).edit().putString("uri", u.toString()).apply();
                if (data != null) new Thread(() -> write(a, data)).start();
                return null;
            }
            try (java.util.Scanner s = new java.util.Scanner(a.getContentResolver().openInputStream(u), "UTF-8")) {
                return s.useDelimiter("\\A").next();
            }
        } catch (Exception e) {
            android.widget.Toast.makeText(a, "That file could not be used", 1).show();
            return null;
        }
    }
}
