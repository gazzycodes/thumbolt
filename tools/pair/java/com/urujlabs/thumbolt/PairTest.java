package com.urujlabs.thumbolt;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * The keyboard and LinkWand exactly as people install them, both signed with their real keys, on one phone with a pretend PC.
 * It looks only from outside, as a person would: it copies in an app, and checks what lands on the PC. Plain Java on its own feet.
 */
public class PairTest extends Instrumentation {
    private static final String KB = "com.urujlabs.thumbolt", SK = "com.urujlabs.linkwand"; private UiAutomation ui; private int bad = 0; private File shots; private String what, from;
    /** The keyboard under its earlier name. */
    private static final String OLD = "com.uruj.keyboard";
    @Override public void onCreate(Bundle b) { super.onCreate(b); what = b.getString("do", "pair"); from = b.getString("from", "134"); start(); }
    private void say(String s) { Bundle b = new Bundle(); b.putString("stream", s + "\n"); sendStatus(0, b); android.util.Log.i("E2E", s); }
    private void check(boolean ok, String w) { if (!ok) bad++; say((ok ? "  ok    " : "  FAIL  ") + w); }
    private String sh(String c) { try (InputStream i = new ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(c))) { return all(i); } catch (Exception x) { return "" + x; } }
    private static String all(InputStream i) throws Exception { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); return o.toString("UTF-8"); }
    private interface Is { boolean so() throws Exception; }
    private long fresh;
    /** Older Androids hand out what they remember of a page, even when it has long changed. Asking for the service again makes them look. */
    private List<AccessibilityWindowInfo> windows() { if (android.os.Build.VERSION.SDK_INT < 30 && SystemClock.uptimeMillis() - fresh > 400) { ui.setServiceInfo(ui.getServiceInfo()); fresh = SystemClock.uptimeMillis(); } return ui.getWindows(); }
    private boolean until(long ms, Is f) { long t = SystemClock.uptimeMillis(); while (true) { try { if (f.so()) return true; } catch (Exception x) { } if (SystemClock.uptimeMillis() - t > ms) return false; SystemClock.sleep(60); } }
    private void shot(String n) { SystemClock.sleep(300); Bitmap b = ui.takeScreenshot(); if (b == null) return; try (FileOutputStream o = new FileOutputStream(new File(shots, n + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); } catch (Exception x) { } }
    // ---- the PC
    private Object post(String path, JSONObject j) throws Exception { byte[] b = j.toString().getBytes(StandardCharsets.UTF_8); try (Socket s = new Socket("10.0.2.2", 47180)) { s.setSoTimeout(20000); s.getOutputStream().write(("POST " + path + " HTTP/1.1\r\nHost: x\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes()); s.getOutputStream().write(b); s.getOutputStream().flush(); String r = all(s.getInputStream()); int i = r.indexOf("\r\n\r\n"); if (!r.startsWith("HTTP/1.1 200")) throw new Exception(r.substring(i + 4)); return new JSONTokener(r.substring(i + 4)).nextValue(); } }
    private JSONObject state() throws Exception { return (JSONObject) post("/do", new JSONObject().put("do", "state")); }
    private boolean linked() throws Exception { JSONArray p = state().getJSONArray("phones"); return p.length() > 0 && p.getJSONObject(0).optBoolean("on"); }
    /** What was put on the PC's clipboard since the last time it was emptied. */
    private List<String> got() { ArrayList<String> o = new ArrayList<>(); try { JSONArray a = (JSONArray) post("/fake", new JSONObject().put("t", "x")); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).has("clip")) o.add(a.getJSONObject(i).getString("clip")); } catch (Exception x) { say("        " + x); } return o; }
    private void empty() { try { post("/fake", new JSONObject().put("t", "x").put("clear", true)); } catch (Exception x) { say("        " + x); } }
    // ---- the phone
    private Intent in(String a) { return new Intent().setComponent(new ComponentName(getContext().getPackageName(), KB + "." + a)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
    private void go(Intent i) { getContext().startActivity(i); }
    private void copy(String kind, boolean secret, String label, long gap, String... t) { Copier.done = 0; go((kind == null ? in("OtherActivity") : in("FieldActivity").putExtra("kind", kind)).putExtra("copies", t).putExtra("secret", secret).putExtra("label", label).putExtra("gap", gap)); if (!until(12000, () -> Copier.done == t.length)) say("        only " + Copier.done + " copies made"); }
    private AccessibilityWindowInfo keys() { for (AccessibilityWindowInfo w : windows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return w; return null; }
    private AccessibilityNodeInfo find(AccessibilityNodeInfo n, String s) { if (n == null) return null; for (CharSequence c : new CharSequence[]{n.getContentDescription(), n.getText()}) if (c != null && (c.toString().equals(s) || c.toString().startsWith(s + ","))) return n; for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo r = find(n.getChild(i), s); if (r != null) return r; } return null; }
    private AccessibilityNodeInfo find(String s) { for (AccessibilityWindowInfo w : windows()) { AccessibilityNodeInfo n = find(w.getRoot(), s); if (n != null) return n; } return null; }
    private void tap(float x, float y) { long t = SystemClock.uptimeMillis(); for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) { MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(e, true); e.recycle(); SystemClock.sleep(60); } SystemClock.sleep(350); }
    private boolean tap(String s, long ms) { AccessibilityNodeInfo[] n = new AccessibilityNodeInfo[1]; if (!until(ms, () -> (n[0] = find(s)) != null)) { say("        no " + s + " to tap"); return false; } Rect r = new Rect(); n[0].getBoundsInScreen(r); tap(r.centerX(), r.centerY()); return true; }
    private float d() { return getContext().getResources().getDisplayMetrics().density; }
    /** A place on the strip above the keys, counted from the left in dp. */
    private boolean strip(float x) { AccessibilityWindowInfo w = keys(); if (w == null) { say("        no keys on screen"); return false; } Rect r = new Rect(); w.getBoundsInScreen(r); tap(r.left + x * d(), r.top + 24 * d()); return true; }
    private void field(String kind) { go(in("FieldActivity").putExtra("kind", kind)); until(9000, () -> keys() != null); SystemClock.sleep(1500); }
    private String version(String p) { for (String l : sh("dumpsys package " + p).split("\n")) if (l.contains("versionName=")) return l.trim().substring(12); return "?"; }
    private boolean alive() { return sh("settings get secure default_input_method").contains(KB) && !sh("pidof " + KB).trim().isEmpty(); }
    private String pid() { return sh("pidof " + KB).trim(); }
    /** Flips the switch for keyboards on LinkWand's own settings page. */
    private boolean theirs() {
        go(getContext().getPackageManager().getLaunchIntentForPackage(SK)); SystemClock.sleep(2500); if (find("Skip all") != null) { tap("Skip all", 1000); SystemClock.sleep(1200); } if (find("Done") != null) { tap("Done", 1000); SystemClock.sleep(1200); } if (!tap("Settings", 6000)) { shot("theirs-broke"); return false; } SystemClock.sleep(900); android.util.DisplayMetrics m = getContext().getResources().getDisplayMetrics(); Rect r = new Rect(); boolean ok = false;
        for (int n = 0; n < 14 && !ok; n++) { AccessibilityNodeInfo x = find("Let my keyboard send copies"); if (x != null) { x.getBoundsInScreen(r); ok = r.height() > 20 && r.bottom < m.heightPixels - 150 && r.top > 250; } if (!ok) { sh("input swipe 500 1500 500 1000 400"); SystemClock.sleep(700); } }
        if (ok) { tap(r.centerX(), r.centerY()); SystemClock.sleep(500); } shot("pair-theirs"); ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1200); return ok;
    }
    /** Copies, gives it time, and says what the PC has. */
    private List<String> after(long ms, Runnable f) { empty(); f.run(); SystemClock.sleep(ms); return got(); }

    @Override public void onStart() {
        super.onStart(); ui = getUiAutomation(); AccessibilityServiceInfo i = ui.getServiceInfo(); i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS; ui.setServiceInfo(i);
        shots = new File(getContext().getExternalFilesDir(null), "shots"); shots.mkdirs(); say("Android " + android.os.Build.VERSION.SDK_INT + ", " + version(KB));
        try { if (what.equals("move")) move(); else run(); } catch (Throwable t) { bad++; say("  FAIL  broke: " + t + " " + Arrays.toString(t.getStackTrace())); shot("broke"); }
        say(bad == 0 ? "ALL GOOD" : bad + " PROBLEMS"); finish(0, new Bundle());
    }
    private void use(String app) { String id = app + "/.ime.KeyboardService"; check(until(60000, () -> { sh("ime enable " + id); sh("ime set " + id); SystemClock.sleep(700); return sh("settings get secure default_input_method").contains(app); }), app + " is the keyboard"); }
    private void open(String app, String page) { sh("am start -W -n " + app + "/.ui.MainActivity --es page " + page); SystemClock.sleep(1500); }
    /** Real taps where the letters are when nothing was changed yet: the first row 73.5 dp below the top, each one 59 dp lower. */
    private void type(String t, float tall) {
        AccessibilityWindowInfo w = keys(); if (w == null) { say("        no keys on screen"); return; } Rect r = new Rect(); w.getBoundsInScreen(r); String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"}; float[] first = {0.05f, 0.1f, 0.2f};
        for (char c : t.toCharArray()) { float x = 0.5f; int y = 3; for (int n = 0; n < 3; n++) { int k = rows[n].indexOf(c); if (k >= 0) { x = first[n] + k * 0.1f; y = n; } } tap(r.left + x * r.width(), r.top + (44 + (29.5f + 59 * y) * tall) * d()); SystemClock.sleep(70); }
        SystemClock.sleep(500);
    }
    private String box() { AccessibilityNodeInfo[] n = new AccessibilityNodeInfo[1]; until(3000, () -> { for (AccessibilityWindowInfo w : windows()) if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) { n[0] = edit(w.getRoot()); if (n[0] != null) return true; } return false; }); return n[0] == null || n[0].getText() == null ? "" : n[0].getText().toString(); }
    private AccessibilityNodeInfo edit(AccessibilityNodeInfo n) { if (n == null) return null; if (n.isEditable()) return n; for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo x = edit(n.getChild(i)); if (x != null) return x; } return null; }
    /** Is this said anywhere on screen, also in the middle of a text? */
    /** Said just like this, capitals too: a switch about "my keyboard's letters" is no name. */
    private boolean names(String t) { for (AccessibilityWindowInfo w : windows()) if (names(w.getRoot(), t)) return true; return false; }
    private boolean names(AccessibilityNodeInfo n, String t) { if (n == null) return false; for (CharSequence c : new CharSequence[]{n.getText(), n.getContentDescription()}) if (c != null && c.toString().contains(t)) return true; for (int i = 0; i < n.getChildCount(); i++) if (names(n.getChild(i), t)) return true; return false; }
    private void who(AccessibilityNodeInfo n, String at) { if (n == null) return; for (CharSequence c : new CharSequence[]{n.getText(), n.getContentDescription()}) if (c != null && c.toString().contains("My Keyboard")) say("        " + at + ", " + n.getPackageName() + ": " + c); for (int i = 0; i < n.getChildCount(); i++) who(n.getChild(i), at); }
    private boolean says(String t) { for (AccessibilityWindowInfo w : windows()) if (says(w.getRoot(), t)) return true; return false; }
    private boolean says(AccessibilityNodeInfo n, String t) { if (n == null) return false; for (CharSequence c : new CharSequence[]{n.getText(), n.getContentDescription()}) if (c != null && c.toString().toLowerCase().contains(t.toLowerCase())) return true; for (int i = 0; i < n.getChildCount(); i++) if (says(n.getChild(i), t)) return true; return false; }
    private void home() { ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500); }
    /** Scrolls down until a text is there and tappable. */
    private boolean reach(String t) { for (int n = 0; n < 12; n++) { AccessibilityNodeInfo x = find(t); if (x != null && x.isVisibleToUser()) { Rect r = new Rect(); x.getBoundsInScreen(r); if (r.height() > 20 && r.bottom < getContext().getResources().getDisplayMetrics().heightPixels - 120) return true; } sh("input swipe 500 1500 500 900 350"); SystemClock.sleep(700); } return false; }
    private Bitmap keysNow() { AccessibilityWindowInfo w = keys(); if (w == null) return null; Rect r = new Rect(); w.getBoundsInScreen(r); Bitmap b = ui.takeScreenshot(); return b == null ? null : Bitmap.createBitmap(b.copy(Bitmap.Config.ARGB_8888, false), r.left, r.top, r.width(), Math.min(r.height(), b.getHeight() - r.top)); }

    /** From My Keyboard to its new name, with the very files people have: an old one is lived with, the new one is installed beside it, takes over, and the old one goes. */
    private void move() throws Exception {
        sh("settings put secure show_ime_with_hard_keyboard 1"); say("- My Keyboard 0." + from + ", lived with"); say("        " + sh("pm install -r -g /data/local/tmp/old" + from + ".apk").trim() + ", " + version(OLD)); check(version(OLD).equals("0." + from), "it is that version"); use(OLD);
        field("chat"); for (int n = 0; n < 4; n++) type("chaloge kal ", 1f); say("        typed: " + box()); check(box().toLowerCase().contains("chaloge"), "it types"); shot("move-0-old-usual");
        open(OLD, "home"); check(reach("Tall") && tap("Tall", 3000), "keys made tall"); SystemClock.sleep(600); shot("move-0-old-home"); open(OLD, "looks"); check(reach("Lava") && tap("Lava", 3000), "another theme picked"); SystemClock.sleep(900); shot("move-0-old-looks");
        copy("chat", false, null, 200, "a copy worth keeping"); field("plain"); type("half a thought", 1.12f); String half = box(); say("        left: " + half); SystemClock.sleep(900); Bitmap was = keysNow(); shot("move-1-old-keys"); home(); SystemClock.sleep(1500);
        say("- the new one beside it"); say("        " + sh("pm install -r -g /data/local/tmp/new.apk").trim() + ", " + version(KB)); /* older Androids remember a yes from the time before */ sh("ime disable " + KB + "/.ime.KeyboardService"); open(KB, "home"); check(until(8000, () -> find("Two steps and you can type") != null), "it starts with the two steps"); check(says("Thumbolt"), "it says Thumbolt"); shot("move-2-new-home"); check(reach("Bring it over"), "and offers to bring everything over"); check(says("You had this keyboard as My Keyboard"), "it names the old one"); shot("move-2-new-offer"); tap("Bring it over", 2000);
        if (from.compareTo("134") != 0) { check(until(8000, () -> find("My Keyboard needs an update first") != null), "0." + from + " can't hand anything over, and that is said"); check(find("Get its last version") != null, "with a way to get the last one"); shot("move-3-too-old"); say("        " + sh("pm install -r -g /data/local/tmp/old134.apk").trim() + ", " + version(OLD)); SystemClock.sleep(2500); open(OLD, "home"); SystemClock.sleep(1500); go(getContext().getPackageManager().getLaunchIntentForPackage(KB)); SystemClock.sleep(1500); tap("Try again", 4000); }
        check(until(9000, () -> find("Settings and themes") != null), "it knows what is there"); shot("move-4-ticks"); check(reach("Drafts") && tap("Drafts", 2000), "drafts ticked"); SystemClock.sleep(400); check(reach("Copies") && tap("Copies", 2000), "copies ticked"); SystemClock.sleep(400); shot("move-5-ticked"); check(reach("Bring it over") && tap("Bring it over", 2000), "go"); check(until(30000, () -> find("Everything is here") != null), "everything is here"); shot("move-6-done");
        say("- it takes over"); check(tap("To the first page", 4000), "on to the two steps"); SystemClock.sleep(1200); shot("move-7-first-page"); use(KB); field("plain"); SystemClock.sleep(1200); String now = box(); shot("move-8-new-keys"); Bitmap is = keysNow();
        if (was == null || is == null) check(false, "both keyboards on screen"); else { check(was.getHeight() == is.getHeight(), "as tall as before: " + was.getHeight() + " and " + is.getHeight()); int same = 0, all = 0; int h = Math.min(was.getHeight(), is.getHeight()); for (int y = (int) (60 * d()); y < h; y += 5) for (int x = 3; x < Math.min(was.getWidth(), is.getWidth()); x += 7) { int a = was.getPixel(x, y), b = is.getPixel(x, y); all++; if (Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255)) < 90) same++; } check(same > all * 0.9, "and it looks the same: " + (100L * same / Math.max(1, all)) + " of 100 points"); }
        field("chat"); type("hello there ", 1.12f); check(box().toLowerCase().contains("hello there"), "it types: " + box()); strip(24); SystemClock.sleep(900); check(tap("Drafts", 3000), "the menu opens"); check(until(4000, () -> says("half a thought")), "the draft came along"); shot("move-9-drafts"); field("chat"); if (find("Copies") == null) { strip(24); SystemClock.sleep(900); } if (find("Copies") == null) { strip(24); SystemClock.sleep(900); } tap("Copies", 3000); check(until(4000, () -> says("a copy worth keeping")), "and the copy"); shot("move-9-copies");
        open(KB, "words"); boolean word = false; for (int n = 0; n < 8 && !word; n++) { word = says("chaloge"); if (!word) { sh("input swipe 500 1500 500 900 350"); SystemClock.sleep(600); } } check(word, "and what it learned"); shot("move-9-words");
        say("- the name and the icon, wherever Android shows them"); sh("am start -a android.settings.INPUT_METHOD_SETTINGS"); SystemClock.sleep(2500); shot("name-1-keyboards"); check(says("Thumbolt"), "in the list of keyboards"); go(in("FieldActivity").putExtra("kind", "plain")); until(9000, () -> keys() != null); SystemClock.sleep(1200); ((android.view.inputmethod.InputMethodManager) getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).showInputMethodPicker(); check(until(6000, () -> says("Thumbolt")), "in the keyboard picker"); shot("name-2-picker"); ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); SystemClock.sleep(800);
        sh("am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:" + KB); SystemClock.sleep(2500); shot("name-3-app-info"); check(says("Thumbolt"), "on Android's page about it"); go(getContext().getPackageManager().getLaunchIntentForPackage(KB)); SystemClock.sleep(1500); ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS); SystemClock.sleep(2000); shot("name-4-recents"); home(); sh("input swipe 540 1900 540 300 250"); SystemClock.sleep(2000); boolean there = false; for (int n = 0; n < 8 && !there; n++) { AccessibilityNodeInfo x = find("Thumbolt"); there = x != null && x.isVisibleToUser(); if (!there) { sh("input swipe 500 1500 500 900 350"); SystemClock.sleep(900); } } check(there, "among all apps"); shot("name-5-all-apps"); home();
        open(KB, "about"); shot("name-6-about"); check(says("Thumbolt") && !names("My Keyboard"), "in About"); for (String p : new String[]{"guide", "privacy", "speed", "typing", "memory", "voice", "board"}) { open(KB, p); boolean mine = false; for (int n = 0; n < 5; n++) { if (!mine && names("My Keyboard")) { mine = true; for (AccessibilityWindowInfo w : windows()) who(w.getRoot(), p + ", " + w.getType()); shot("name-7-" + p); } sh("input swipe 500 1500 500 700 300"); SystemClock.sleep(500); } check(!mine, "no old name on the page " + p); }
        say("- the old one goes"); open(KB, "home"); check(reach("Remove My Keyboard"), "it says the old one can go"); shot("move-a-can-go"); tap("Remove My Keyboard", 2000); check(until(8000, () -> find("Uninstall") != null || find("UNINSTALL") != null), "Android's page for it"); SystemClock.sleep(900); shot("move-b-uninstall"); tap(find("Uninstall") != null ? "Uninstall" : "UNINSTALL", 2000); SystemClock.sleep(1500); if (!tap("OK", 6000)) tap("Uninstall", 1000); check(until(15000, () -> !sh("pm list packages " + OLD).contains(OLD)), "it is gone");
        home(); open(KB, "home"); check(!says("My Keyboard"), "and nothing speaks of it any more"); shot("move-c-after"); check(sh("settings get secure default_input_method").contains(KB), "Thumbolt is still the keyboard"); field("chat"); type("all good ", 1.12f); check(box().toLowerCase().contains("all good"), "and types: " + box()); shot("move-d-typing");
    }
    private void run() throws Exception {
        String id = KB + "/.ime.KeyboardService"; sh("settings put secure show_ime_with_hard_keyboard 1"); until(60000, () -> { sh("ime enable " + id); sh("ime set " + id); SystemClock.sleep(700); return sh("settings get secure default_input_method").contains(KB); });
        say("- without LinkWand"); field("plain"); strip(287); field("plain"); strip(24); check(find("Copies") != null, "the menu opens"); check(find("Copies to PC") == null, "nothing about a PC in it"); shot("pair-0-without"); copy("plain", false, null, 150, "nobody to send this to"); SystemClock.sleep(1500); check(alive(), "copying is just copying");
        say("- LinkWand is there, no PC yet"); say("        " + sh("pm install -r /data/local/tmp/linkwand.apk").trim() + ", LinkWand " + version(SK)); sh("pm grant " + SK + " android.permission.POST_NOTIFICATIONS"); String was = pid(); check(after(4500, () -> copy("plain", false, null, 150, "still nobody")).isEmpty(), "nothing goes anywhere"); check(alive() && was.equals(pid()), "the keyboard doesn't mind"); field("chat"); strip(24); check(find("Copies to PC, on") != null, "its switch is in the menu now, and on"); shot("pair-1-menu");
        say("- a PC"); post("/do", new JSONObject().put("do", "addrs").put("list", new JSONArray().put("127.0.0.1:47111"))); post("/do", new JSONObject().put("do", "pair").put("on", true)); String link = state().getJSONObject("pairing").getString("link");
// The sheet slides in; a tap while it moves can miss, as it would for a person.
        for (int n = 0; n < 5; n++) { getContext().startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)).setPackage(SK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); until(8000, () -> find("Pair") != null); SystemClock.sleep(1500); tap("Pair", 2000); if (until(6000, () -> !state().getJSONObject("pairing").isNull("asking"))) break; }
        post("/do", new JSONObject().put("do", "answer").put("yes", true)); boolean on = until(20000, this::linked); check(on, "phone and PC are paired"); if (!on) { shot("pair-broke"); return; } SystemClock.sleep(3000); if (find("Allow") != null) tap("Allow", 500);
        ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500);
        say("- copy here, paste there"); empty(); copy("plain", false, null, 150, "Hello from the phone"); long t = SystemClock.uptimeMillis(); check(until(8000, () -> got().contains("Hello from the phone")), "it is on the PC, " + (SystemClock.uptimeMillis() - t) + " ms after copying"); shot("pair-2-went"); SystemClock.sleep(2500); check(got().size() == 1, "once: " + got());
        List<String> g = after(2500, () -> copy(null, false, null, 150, "Copied with no keyboard on screen")); check(g.equals(Arrays.asList("Copied with no keyboard on screen")), "also with the keyboard closed: " + g);
        String many = "नमस्ते दोस्त 😂👨‍👩‍👧\nशाम को मिलते हैं\n\t\"quotes\" & <tags>"; g = after(2500, () -> copy("chat", false, null, 150, many)); check(g.equals(Arrays.asList(many)), "every script, emoji and line break arrives whole");
        g = after(5000, () -> copy("plain", false, null, 150, "long:150000")); check(g.size() == 1 && g.get(0).length() == 150000, "150,000 letters in one piece: " + (g.isEmpty() ? "nothing" : g.get(0).length()));
        String[] q = new String[12]; for (int n = 0; n < q.length; n++) q[n] = "quick copy " + (n + 1); g = after(4500, () -> copy("plain", false, null, 90, q)); { int at = -1; boolean good = true; for (String x : g) { int k = Arrays.asList(q).indexOf(x); if (k <= at) good = false; at = k; } check(good && at == q.length - 1 && g.size() > 4, "twelve copies in one second: in order, none twice, the last one there: " + g.size()); } // Android itself only ever hands over the newest, so a stalled phone may skip some in between.
        g = after(5000, () -> copy("plain", false, null, 600, Arrays.copyOf(q, 6))); check(g.equals(Arrays.asList(q).subList(0, 6)), "six copies, one every 600 ms: all of them");
        g = after(3000, () -> copy("plain", false, null, 60, "the same", "the same", "the same")); check(g.size() == 1, "one copy reported three times goes once: " + g);
        say("- the other way, without an echo"); empty(); post("/fake", new JSONObject().put("t", "text").put("text", "From the PC to the phone")); SystemClock.sleep(3000); Copier.seen = null; go(in("FieldActivity").putExtra("kind", "plain").putExtra("read", true)); until(9000, () -> Copier.seen != null); check("From the PC to the phone".equals(Copier.seen), "it came to the phone: " + Copier.seen); SystemClock.sleep(3500); check(got().isEmpty(), "and is not sent back: " + got());
        g = after(2500, () -> copy("plain", false, null, 150, "after that, copying goes on")); check(g.size() == 1, "the next copy goes as before");
        say("- private things stay here"); g = after(3500, () -> copy("plain", true, null, 150, "a password manager marked this")); check(g.isEmpty(), "marked as secret: " + g); g = after(3500, () -> copy("password", false, null, 150, "copied inside a password box")); check(g.isEmpty(), "in a password box: " + g); g = after(3500, () -> copy("private", false, null, 150, "copied while browsing privately")); check(g.isEmpty(), "in a private box: " + g);
        for (String x : new String[]{"4111 1111 1111 1111", "your OTP is 482193", "the password is hunter22", "xK9#mQ2v!pL", "482193"}) { g = after(2500, () -> copy("plain", false, null, 150, x)); check(g.isEmpty(), "looks private, " + x.length() + " letters: " + g); }
        say("- unless the person says so"); field("number"); field("plain"); empty(); copy("plain", false, null, 150, "482193"); SystemClock.sleep(900); shot("pair-3-ask");
        // The new copy itself is offered first, with the question right behind it.
        for (float x : new float[]{230, 210, 250}) { strip(x); if (until(2500, () -> got().contains("482193"))) break; } check(got().equals(Arrays.asList("482193")), "one tap on Send, and it is there: " + got()); shot("pair-4-sent");
        say("- switched off"); field("chat"); strip(24); check(tap("Copies to PC", 3000), "one tap in the menu"); check(until(3000, () -> find("Copies to PC, off") != null), "it says off"); shot("pair-5-off"); g = after(4500, () -> copy("plain", false, null, 150, "not for the PC")); check(g.isEmpty(), "nothing leaves the phone: " + g);
        field("chat"); strip(24); tap("Copies", 3000); check(find("To PC: off") != null, "the list of copies says so too"); shot("pair-6-list-off"); check(tap("To PC: off", 3000), "and has the same switch"); check(until(6000, () -> find("To PC: on") != null), "on again"); SystemClock.sleep(900); shot("pair-7-list-on"); g = after(2500, () -> copy("plain", false, null, 150, "for the PC again")); check(g.equals(Arrays.asList("for the PC again")), "and copies go again: " + g);
        say("- switched off in LinkWand"); check(theirs(), "LinkWand's own switch found"); g = after(4500, () -> copy("plain", false, null, 150, "LinkWand says no")); check(g.isEmpty(), "nothing goes: " + g); field("chat"); strip(24); tap("Copies", 3000); check(until(5000, () -> find("LinkWand's own switch for this is off, so copies stay here. Tap one below to put it in.") != null), "the list of copies says why"); shot("pair-7b-theirs-off"); theirs(); g = after(3000, () -> copy("plain", false, null, 150, "LinkWand says yes")); check(g.equals(Arrays.asList("LinkWand says yes")), "on again: " + g);
        say("- switched off on the PC"); post("/do", new JSONObject().put("do", "set").put("key", "clip_in").put("value", false)); SystemClock.sleep(1500); g = after(4500, () -> copy("plain", false, null, 150, "the PC says no")); check(g.isEmpty(), "nothing goes: " + g); field("chat"); strip(24); tap("Copies", 3000); check(until(5000, () -> find("The last copy stayed here. Sending to the PC is off or paused in LinkWand. Tap one below to put it in.") != null), "the list of copies says so"); shot("pair-7c-pc-off"); post("/do", new JSONObject().put("do", "set").put("key", "clip_in").put("value", true)); SystemClock.sleep(1500); g = after(3000, () -> copy("plain", false, null, 150, "the PC says yes")); check(g.equals(Arrays.asList("the PC says yes")), "on again: " + g);
        say("- its earlier version beside it"); say("        " + sh("pm install -r /data/local/tmp/sidekick.apk").trim()); g = after(2500, () -> copy("plain", false, null, 150, "with both of them here")); check(g.equals(Arrays.asList("with both of them here")), "copies go on, once: " + g); sh("pm uninstall com.uruj.sidekick");
        g = after(3500, () -> copy("plain", false, "Sidekick", 150, "from the PC, by the earlier name")); check(g.isEmpty(), "what the earlier one brought from the PC doesn't go back: " + g);
        say("- LinkWand goes away in the middle"); was = pid(); for (int n = 0; n < 4; n++) { sh("am force-stop " + SK); copy(null, false, null, 100, "during a stop " + n, "and one more " + n); } sh("am force-stop " + SK); SystemClock.sleep(4000); check(alive() && was.equals(pid()), "the keyboard keeps running"); say("        " + sh("pm install -r /data/local/tmp/linkwand.apk").trim());
        for (int n = 0; n < 3; n++) copy(null, false, null, 100, "during an update " + n); SystemClock.sleep(3000); check(alive() && was.equals(pid()), "also while it is updated"); go(getContext().getPackageManager().getLaunchIntentForPackage(SK)); check(until(60000, this::linked), "LinkWand finds the PC again"); ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1200); g = after(3000, () -> copy("plain", false, null, 150, "back in business")); check(g.contains("back in business"), "and copies go: " + g);
        say("- removed"); sh("pm uninstall " + SK); copy("plain", false, null, 150, "nobody again"); SystemClock.sleep(1500); check(alive() && was.equals(pid()), "copying is just copying"); field("chat"); strip(24); SystemClock.sleep(600); check(find("Copies to PC") == null, "and its switch is gone from the menu"); shot("pair-8-gone");
        say("- a false one"); say("        " + sh("pm install -r /data/local/tmp/false.apk").trim()); copy("plain", false, null, 150, "not for a stranger"); SystemClock.sleep(1500); field("chat"); strip(24); SystemClock.sleep(600); check(find("Copies to PC") == null, "an app with LinkWand's name but another signature gets no switch"); check(sh("pidof " + SK).trim().isEmpty(), "and is not even woken up");
    }
}
