package com.urujlabs.thumbolt;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Text fields of every kind, in an app of its own, the way the keyboard meets them on a phone. Plain Java, because it runs without the app's Kotlin. */
public class FieldActivity extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); android.util.Log.i("E2E", "field made, again=" + (b != null)); show(getIntent());
        android.content.IntentFilter f = new android.content.IntentFilter("com.urujlabs.thumbolt.test.DO"); if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(orders, f, RECEIVER_EXPORTED); else registerReceiver(orders, f); }
    @Override protected void onDestroy() { unregisterReceiver(orders); super.onDestroy(); }
    @Override protected void onPause() { if (wipes) { EditText e = findViewById(4711); if (e != null) e.setText(""); } super.onPause(); }
    /** Empties its box while it goes away, as pop-up replies and search bars do. */
    private boolean wipes = false;
    /** What apps do to their own box while a keyboard is up. */
    private final android.content.BroadcastReceiver orders = new android.content.BroadcastReceiver() { @Override public void onReceive(android.content.Context c, Intent i) {
        EditText e = findViewById(4711); if (e == null) return; InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); String w = i.getStringExtra("what"), t = i.getStringExtra("text");
        switch (w) {
            case "clear": e.setText(""); break;
            case "clearRestart": e.setText(""); m.restartInput(e); break;
            case "swap": e.setText(t); e.setSelection(t.length()); break;
            case "swapRestart": e.setText(t); e.setSelection(t.length()); m.restartInput(e); break;
            case "options": e.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_ENTER_ACTION); m.restartInput(e); break;
            case "wipes": wipes = true; break;
        }
    } };
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); if (!i.getBooleanExtra("keep", false)) show(i); }
    private void show(Intent i) {
        fields(i); Copier.from(this, i);
    }
    private void fields(Intent i) {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        wipes = false; String kind = i.getStringExtra("kind"); if (kind == null) kind = "chat";
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(40, 160, 40, 40); boolean dark = i.getBooleanExtra("dark", false); l.setBackgroundColor(dark ? 0xFF101014 : 0xFFFFFFFF); getWindow().setNavigationBarColor(dark ? 0xFF101014 : 0xFFFFFFFF);
        // The way a phone looks with its gesture line switched off: no bar is reported, though Android still draws its icons under the keys.
        if (android.os.Build.VERSION.SDK_INT >= 30) { android.view.WindowInsetsController c = getWindow().getDecorView().getWindowInsetsController(); if (c != null) { if (i.getBooleanExtra("hideBars", false)) c.hide(android.view.WindowInsets.Type.navigationBars()); else c.show(android.view.WindowInsets.Type.navigationBars()); } }
        if (kind.equals("blind")) { View w = new Blind(this); w.setFocusableInTouchMode(true); l.addView(w, new LinearLayout.LayoutParams(-1, 300)); setContentView(l); w.requestFocus(); key(w); return; }
        if (kind.equals("web")) {
            WebView w = new WebView(this); w.getSettings().setJavaScriptEnabled(true);
            w.loadDataWithBaseURL(null, "<html><body style='font-size:28px'><textarea id=t rows=6 style='width:95%;font-size:28px' autofocus></textarea><script>setTimeout(function(){document.getElementById('t').focus()},300)</script></body></html>", "text/html", "utf-8", null);
            l.addView(w, new LinearLayout.LayoutParams(-1, -1)); setContentView(l); w.requestFocus(); key(w); return;
        }
        if (kind.equals("login")) {
            EditText u = new EditText(this), w = new EditText(this); u.setId(4712); w.setId(4713); u.setHint("Name"); w.setHint("Password"); u.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS); w.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            u.setAutofillHints("username"); w.setAutofillHints("password"); u.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES); w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
            l.addView(u, new LinearLayout.LayoutParams(-1, -2)); l.addView(w, new LinearLayout.LayoutParams(-1, -2)); setContentView(l); key(i.getBooleanExtra("dark", false) ? u : w); return;
        }
        final EditText e = new EditText(this); e.setId(4711); e.setTextSize(20); e.setTextColor(dark ? 0xFFFFFFFF : 0xFF000000); int t = InputType.TYPE_CLASS_TEXT; int o = EditorInfo.IME_ACTION_NONE;
        switch (kind) {
            case "chat": t |= InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT; break;
            case "plain": t |= InputType.TYPE_TEXT_FLAG_MULTI_LINE; break;
            case "password": t |= InputType.TYPE_TEXT_VARIATION_PASSWORD; o = EditorInfo.IME_ACTION_DONE; break;
            case "private": t |= InputType.TYPE_TEXT_FLAG_MULTI_LINE; o = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; break;
            case "email": t |= InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; o = EditorInfo.IME_ACTION_NEXT; break;
            case "url": t |= InputType.TYPE_TEXT_VARIATION_URI; o = EditorInfo.IME_ACTION_GO; break;
            case "number": t = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL; break;
            case "phone": t = InputType.TYPE_CLASS_PHONE; break;
            case "sendhide": case "send": t |= InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; o = EditorInfo.IME_ACTION_SEND; break;
        }
        e.setInputType(t); if (o != 0) e.setImeOptions(o); String s = i.getStringExtra("text"); if (s != null) { e.setText(s); e.setSelection(s.length()); }
        final boolean late = kind.equals("sendhide");
        // Many chats close the keyboard with their send button and empty the box a moment later.
        e.setOnEditorActionListener((v, a, k) -> { if (a != EditorInfo.IME_ACTION_SEND) return false; if (late) { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0); e.postDelayed(() -> e.setText(""), 700); } else e.setText(""); return true; });
        l.addView(e, new LinearLayout.LayoutParams(-1, -2)); setContentView(l); e.requestFocus(); key(e);
    }
    /** A box that never tells a keyboard what is in it, as some games, terminals and remote desktops do. */
    static class Blind extends View {
        final StringBuilder in = new StringBuilder();
        Blind(android.content.Context c) { super(c); setBackgroundColor(0xFFDDEEDD); }
        @Override public boolean onCheckIsTextEditor() { return true; }
        @Override public android.view.inputmethod.InputConnection onCreateInputConnection(EditorInfo o) {
            o.inputType = InputType.TYPE_CLASS_TEXT; o.imeOptions = EditorInfo.IME_ACTION_NONE; o.fieldId = 99;
            return new android.view.inputmethod.BaseInputConnection(this, false) {
                @Override public CharSequence getTextBeforeCursor(int n, int f) { return null; }
                @Override public CharSequence getTextAfterCursor(int n, int f) { return null; }
                @Override public CharSequence getSelectedText(int f) { return null; }
                @Override public android.view.inputmethod.SurroundingText getSurroundingText(int b, int a, int f) { return null; }
                @Override public android.view.inputmethod.ExtractedText getExtractedText(android.view.inputmethod.ExtractedTextRequest r, int f) { return null; }
                @Override public boolean commitText(CharSequence t, int p) { in.append(t); return true; }
            };
        }
    }
    private void key(final View v) { for (final int d : new int[]{100, 500, 1200, 2500}) v.postDelayed(() -> { v.requestFocus(); ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(v, 0); }, d); }
}
