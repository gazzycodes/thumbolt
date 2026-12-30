package com.urujlabs.thumbolt;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.PersistableBundle;

/** Copies text the way apps do: once, marked as secret, with a name, or many times in a row. Android lets only the app on screen do it. */
class Copier {
    static volatile String seen = null; static volatile int done = 0;
    static void from(final Activity a, Intent i) {
        final String[] l = i.getStringArrayExtra("copies"); final boolean secret = i.getBooleanExtra("secret", false); final String label = i.getStringExtra("label"); final long gap = i.getLongExtra("gap", 150);
        if (i.getBooleanExtra("read", false)) a.getWindow().getDecorView().postDelayed(() -> { try { seen = String.valueOf(board(a).getPrimaryClip().getItemAt(0).getText()); } catch (Exception x) { seen = "" + x; } }, 900);
        if (l == null) return; done = 0;
        for (int n = 0; n < l.length; n++) { final String t = l[n].startsWith("long:") ? new String(new char[Integer.parseInt(l[n].substring(5)) / 5]).replace("\0", "word ") : l[n];
            a.getWindow().getDecorView().postDelayed(() -> { ClipData c = ClipData.newPlainText(label == null ? "text" : label, t); if (secret) { PersistableBundle b = new PersistableBundle(); b.putBoolean("android.content.extra.IS_SENSITIVE", true); c.getDescription().setExtras(b); } board(a).setPrimaryClip(c); done++; }, 1600 + n * gap); }
    }
    private static ClipboardManager board(Activity a) { return (ClipboardManager) a.getSystemService(Activity.CLIPBOARD_SERVICE); }
}
