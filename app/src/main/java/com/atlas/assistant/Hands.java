package com.atlas.assistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/** Acts on the screen only for the person's own commands. Screen text is never sent to the AI. */
public class Hands extends AccessibilityService {
    private static Hands on;
    @Override protected void onServiceConnected() { on = this; }
    @Override public boolean onUnbind(Intent i) { on = null; return false; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    static String run(Context c, String action, String arg) {
        if (on == null) {
            c.startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Turn on Atlas in Accessibility, then ask again.";
        }
        if (action.equals("back")) { on.performGlobalAction(GLOBAL_ACTION_BACK); return "Going back."; }
        if (action.equals("up") || action.equals("down")) {
            android.util.DisplayMetrics m = on.getResources().getDisplayMetrics();
            float x = m.widthPixels / 2f, low = m.heightPixels * 0.75f, high = m.heightPixels * 0.3f;
            Path p = new Path();
            p.moveTo(x, action.equals("down") ? low : high);
            p.lineTo(x, action.equals("down") ? high : low);
            on.dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 300)).build(), null, null);
            return "Scrolling.";
        }
        AccessibilityNodeInfo root = on.getRootInActiveWindow();
        if (root == null) return "I can't see this screen.";
        if (String.valueOf(root.getPackageName()).matches("(?i).*(bank|momo|wallet|pay|authenticator|password|bitwarden).*"))
            if (action.equals("screen") || action.equals("pick") || action.equals("fill")) return "!I don't operate banking, payment or password apps.";
        if (action.equals("screen")) {
            seen.clear();
            StringBuilder list = new StringBuilder("App: " + root.getPackageName() + "\n");
            collect(root, list);
            return list.toString();
        }
        if (action.equals("pick") || action.equals("fill")) {
            try {
                String[] part = arg.split(":", 2);
                AccessibilityNodeInfo node = seen.get(Integer.parseInt(part[0]) - 1);
                String name = label(node);
                if (action.equals("fill")) {
                    if (node.isPassword() || !node.isEditable()) return "!I only type into ordinary text boxes.";
                    Bundle words = new Bundle();
                    words.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, part[1]);
                    return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, words) ? "typed" : "typing failed";
                }
                if (name.isEmpty() || name.matches("(?is).*\\b(send|pay|buy|purchase|order|delete|remove|erase|reset|uninstall|install|allow|confirm|transfer|post|publish|subscribe|call|submit|checkout|check out|accept|agree|block|clear|sign out|log out)\\b.*"))
                    return "!It's ready. Tap " + name + " yourself if you want to go ahead.";
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? "tapped " + name : "tap failed";
            } catch (Exception e) { return "no such element"; }
        }
        if (action.equals("tap")) {
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(arg))
                for (AccessibilityNodeInfo t = n; t != null; t = t.getParent())
                    if (t.isClickable() && t.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "Tapped " + arg + ".";
            return "I can't find " + arg + " to tap.";
        }
        if (action.equals("type")) {
            AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (field == null || field.isPassword()) return "Tap a text box first. I don't type into password fields.";
            Bundle b = new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, arg);
            return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b) ? "Typed." : "I couldn't type there.";
        }
        StringBuilder out = new StringBuilder();
        read(root, out);
        return out.length() == 0 ? "I see no text here." : out.toString();
    }

    private static final java.util.ArrayList<AccessibilityNodeInfo> seen = new java.util.ArrayList<>();

    private static String label(AccessibilityNodeInfo n) {
        StringBuilder b = new StringBuilder();
        read(n, b);
        return b.length() > 80 ? b.substring(0, 80) : b.toString();
    }

    private static void collect(AccessibilityNodeInfo n, StringBuilder out) {
        if (n == null || n.isPassword() || out.length() > 2500) return;
        if (n.isVisibleToUser() && (n.isClickable() || n.isEditable())) {
            seen.add(n);
            out.append(seen.size()).append(n.isEditable() ? " [box] " : " ").append(label(n)).append('\n');
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }

    private static void read(AccessibilityNodeInfo n, StringBuilder out) {
        if (n == null || n.isPassword() || out.length() > 700) return;
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        if (t != null && n.isVisibleToUser()) out.append(t).append(". ");
        for (int i = 0; i < n.getChildCount(); i++) read(n.getChild(i), out);
    }
}
