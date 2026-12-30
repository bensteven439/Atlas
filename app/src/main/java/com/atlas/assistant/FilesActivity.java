package com.atlas.assistant;
import android.app.*;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.widget.*;
import java.util.*;

/** Browses only the folder the person picks. */
public class FilesActivity extends Activity {
    private final ArrayList<String[]> items = new ArrayList<>();
    private final ArrayDeque<String> path = new ArrayDeque<>();
    private Uri tree;
    private ListView list;
    private int order;
    private boolean whole;
    private static long time(String[] i) { return i[3] == null ? 0 : Long.parseLong(i[3]); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = new ListView(this);
        list.setFitsSystemWindows(true);
        Button pick = new Button(this);
        pick.setText("Choose folder");
        pick.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1));
        list.addHeaderView(pick);
        Button sort = new Button(this);
        sort.setText("Sort: name");
        sort.setOnClickListener(v -> {
            order = (order + 1) % 3;
            sort.setText(order == 0 ? "Sort: name" : order == 1 ? "Sort: newest" : "Sort: type");
            show();
        });
        list.addHeaderView(sort);
        Button all = new Button(this);
        all.setText("Whole phone");
        all.setOnClickListener(v -> {
            if (android.os.Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
                startActivity(new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", Uri.parse("package:" + getPackageName())));
                Toast.makeText(this, "Turn it on, then tap Whole phone again", 1).show();
                return;
            }
            whole = true;
            path.clear();
            path.push(android.os.Environment.getExternalStorageDirectory().getPath());
            show();
        });
        list.addHeaderView(all);
        list.setOnItemClickListener((p, v, n, id) -> { if (n > 2) open(items.get(n - 3)); });
        setContentView(list);
        String saved = getPreferences(0).getString("tree", null);
        if (saved != null) root(Uri.parse(saved)); else show();
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        getContentResolver().takePersistableUriPermission(d.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        getPreferences(0).edit().putString("tree", d.getData().toString()).apply();
        root(d.getData());
    }

    private void root(Uri u) {
        tree = u;
        whole = false;
        path.clear();
        path.push(DocumentsContract.getTreeDocumentId(u));
        show();
    }

    private void show() {
        items.clear();
        ArrayList<String> names = new ArrayList<>();
        if (whole) {
            java.io.File[] found = new java.io.File(path.peek()).listFiles();
            if (found != null) for (java.io.File f : found) {
                String kind = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.getName().substring(f.getName().lastIndexOf('.') + 1).toLowerCase());
                items.add(new String[]{f.getPath(), f.getName(), f.isDirectory() ? Document.MIME_TYPE_DIR : kind == null ? "*/*" : kind, String.valueOf(f.lastModified())});
            }
        } else if (tree != null) try (Cursor c = getContentResolver().query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, path.peek()),
                new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
            while (c.moveToNext()) items.add(new String[]{c.getString(0), c.getString(1), c.getString(2), c.getString(3)});
        } catch (Exception e) { Toast.makeText(this, "Choose the folder again", 1).show(); }
        items.sort((x, y) -> {
            int folders = Boolean.compare(!Document.MIME_TYPE_DIR.equals(x[2]), !Document.MIME_TYPE_DIR.equals(y[2]));
            if (folders != 0) return folders;
            int first = order == 1 ? Long.compare(time(y), time(x)) : order == 2 ? String.valueOf(x[2]).compareTo(String.valueOf(y[2])) : 0;
            return first != 0 ? first : x[1].compareToIgnoreCase(y[1]);
        });
        for (String[] i : items) names.add((Document.MIME_TYPE_DIR.equals(i[2]) ? "\uD83D\uDCC1 " : "") + i[1]);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, names));
    }

    private void open(String[] item) {
        if (Document.MIME_TYPE_DIR.equals(item[2])) { path.push(item[0]); show(); return; }
        Uri u = whole ? Uri.fromFile(new java.io.File(item[0])) : DocumentsContract.buildDocumentUriUsingTree(tree, item[0]);
        if (item[2].startsWith("audio/") || item[2].startsWith("video/")) {
            Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            VideoView v = new VideoView(this);
            MediaController m = new MediaController(this);
            m.setAnchorView(v);
            v.setMediaController(m);
            v.setVideoURI(u);
            d.setContentView(v);
            d.setOnDismissListener(x -> v.stopPlayback());
            d.show();
            v.start();
        } else if (whole) android.media.MediaScannerConnection.scanFile(this, new String[]{item[0]}, null,
                (p, found) -> runOnUiThread(() -> view(found, item[2])));
        else view(u, item[2]);
    }

    private void view(Uri u, String type) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) { Toast.makeText(this, "No app can open this file", 1).show(); }
    }

    @Override public void onBackPressed() {
        if (path.size() > 1) { path.pop(); show(); } else super.onBackPressed();
    }
}
