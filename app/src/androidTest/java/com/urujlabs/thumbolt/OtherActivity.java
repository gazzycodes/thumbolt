package com.urujlabs.thumbolt;
/** Somewhere else to be, so tests can leave a half-typed field, or copy something with no keyboard in sight. */
public class OtherActivity extends android.app.Activity {
    @Override protected void onCreate(android.os.Bundle b) { super.onCreate(b); android.widget.TextView t = new android.widget.TextView(this); t.setText("Elsewhere"); setContentView(t); Copier.from(this, getIntent()); }
    @Override protected void onNewIntent(android.content.Intent i) { super.onNewIntent(i); setIntent(i); Copier.from(this, i); }
}
