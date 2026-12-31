package com.urujlabs.thumbolt

import android.content.Context
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.ui.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files as F

/** What people have from the version before stays theirs, and a backup brings every setting back. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class UpdateTest {
    private val c: Context get() = Shots.app
    @Before fun up() { Shots.prepare(c) }
    private object Open : Lock { override val guarded = false; override fun close(key: ByteArray) = key; override fun open(x: ByteArray) = x }
    private fun lived() = Settings(c).apply {
        set("height", 1.12f); set("fix", "full"); set("toPc", false); set("history", "all"); set("chosen", true); languages = listOf("en", "hi"); shortcuts = listOf(Shortcut("addr", "221B Baker Street", false)); keepFor("com.chat", "height", 0.9f); setRow("com.mail", listOf("copies")); set("speed", """[{"k":"Thumbolt","w":131.5,"c":"lines/normal/en","a":99,"e":0}]""")
        // Left over from the version that brought things over from an earlier name.
        set("moved", true); set("moveNot", false); set("oldStays", true); set("forget", 1_767_100_000_000L)
    }
    private fun all(v: android.view.View): List<android.view.View> = listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    @Test fun aBackupBringsEverySettingBack() {
        val was = lived().backup(); val s = Settings(c); s.set("height", 0.8f); s.set("fix", "off"); s.languages = listOf("de"); s.shortcuts = emptyList(); s.set("onTouch", false)
        assertTrue(s.restore(was)); val t = Settings(c); assertEquals(1.12f, t.num("height"), 0.001f); assertEquals("full", t.pick("fix")); assertFalse(t.on("toPc")); assertTrue(t.on("onTouch")); assertEquals(listOf("en", "hi"), t.languages); assertEquals("221B Baker Street", t.shortcuts.single().text)
        fun map(j: String) = JSONObject(j).getJSONObject("settings").let { o -> o.keys().asSequence().associateWith { k -> o.get(k).let { if (it is Number) it.toDouble().let { d -> Math.round(d * 1000) } else it.toString() } } }
        assertEquals("nothing lost, nothing bent", map(was), map(t.backup())); assertTrue(was, listOf("forget", "moved", "moveNot", "oldStays").none { "\"$it\"" in was })
        // The whole app and the keyboard have to run on it, not only read it.
        Robolectric.buildActivity(MainActivity::class.java).setup().get().let { a -> for (p in listOf("home", "privacy", "typing", "speed", "memory", "learned", "history")) { a.startActivity(android.content.Intent()); a.runOnUiThread { }; Shots.idle(); a.open(PrivacyPage(a)); a.open(HomePage(a)); Shots.idle() } }
        assertFalse(s.restore("{}")); assertFalse(s.restore("not a backup")); assertEquals("a wrong file changes nothing", 1.12f, Settings(c).num("height"), 0.001f)
    }
    /** The running keyboard empties what it learned about the thumbs when it hears of an erase. A backup coming back is no erase. */
    @Test fun aBackupIsNoErase() {
        val s = lived(); val heard = ArrayList<String?>(); val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> heard += k }; c.createDeviceProtectedStorageContext().getSharedPreferences("settings", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(l)
        val was = JSONObject(s.backup()).apply { getJSONObject("settings").put("forget", 1_767_100_000_000L) }.toString(); assertTrue(s.restore(was)); Shots.idle(); assertTrue("$heard", "height" in heard); assertFalse("$heard", "forget" in heard)
        heard.clear(); s.set("forget", 5L); Shots.idle(); assertTrue("a real erase is still heard", "forget" in heard)
    }
    @Test fun aDamagedBackupBreaksNothing() {
        val o = JSONObject(lived().backup()); val x = o.getJSONObject("settings"); for (k in Settings.SPEC.keys) x.put(k, when (Settings.SPEC[k]!!.kind) { Setting.Kind.SWITCH -> "yes"; Setting.Kind.RANGE -> "tall"; Setting.Kind.CHOICE -> 7 })
        val s = Settings(c); assertTrue(s.restore(o.toString())); val t = Settings(c);
        for ((k, v) in Settings.SPEC) when (v.kind) { Setting.Kind.SWITCH -> t.on(k); Setting.Kind.RANGE -> assertTrue(k, t.num(k) in v.min..v.max); Setting.Kind.CHOICE -> t.pick(k) }
        assertEquals("what was right in it still comes back", listOf("en", "hi"), t.languages)
        for (k in listOf("languages", "shortcuts", "rows", "myLooks", "muted", "always", "money", "bottom")) x.put(k, 5); assertTrue(s.restore(o.toString())); Settings(c).let { listOf(it.languages, it.shortcuts, it.rowApps, it.mine, it.muted, it.always, it.money, it.bottom) }
        x.put("height", 99); assertTrue(s.restore(o.toString())); assertEquals(Settings.SPEC["height"]!!.max, Settings(c).num("height"), 0.001f)
    }
    /** With little memory, Android may throw the page away while its file list is in front, and make a new one for the answer. */
    @Test fun theFileListOutlivesThePage() {
        val was = lived().backup(); val uri = android.net.Uri.parse("content://files/backup"); val told = { org.robolectric.shadows.ShadowToast.getTextOfLatestToast() }
        fun answer(code: Int, asks: (MainActivity) -> Unit): MainActivity { val one = Robolectric.buildActivity(MainActivity::class.java).setup(); asks(one.get()); one.recreate(); val a = one.get(); MainActivity::class.java.getDeclaredMethod("onActivityResult", Int::class.java, Int::class.java, android.content.Intent::class.java).apply { isAccessible = true }.invoke(a, code, android.app.Activity.RESULT_OK, android.content.Intent().setData(uri)); Shots.idle(); return a }
        val out = java.io.ByteArrayOutputStream(); org.robolectric.Shadows.shadowOf(c.contentResolver).registerOutputStream(uri, out)
        answer(2) { it.saveFile("keyboard-backup.json", was) }; assertEquals("the whole backup, not an empty file", was, out.toString()); assertEquals("Saved", told())
        org.robolectric.Shadows.shadowOf(c.contentResolver).registerInputStream(uri, was.byteInputStream()); Settings(c).set("height", 0.8f); val a = answer(1) { it.open(BackupPage(it)); it.openFile { t -> Settings(c).restore(t) } }
        assertTrue("brought back, or asked to pick again: ${told()}", Settings(c).num("height") > 1.1f || told() == "Please pick it once more"); assertFalse(a.isFinishing)
    }
    @Test fun nothingOffersTheMoveAnyMore() {
        lived(); val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun text() = all(a.window.decorView).filterIsInstance<android.widget.TextView>().joinToString("/") { it.text }
        for (p in listOf(HomePage(a), PrivacyPage(a), BackupPage(a), GuidePage(a), AboutPage(a), SearchPage(a))) { a.open(p); Shots.idle(); val t = text(); for (w in listOf("My Keyboard", "Bring everything", "Bring it over", "can go now", "new name", "earlier name")) assertFalse("${p.title}: $w", w in t) }
    }
    /** Texts that came over from the earlier name lie in files of their own, named after that. They stay readable, and go when they are due. */
    @Test fun historyThatCameOverStaysOpen() {
        var now = 1_700_000_000_000L; val d = F.createTempDirectory("h").toFile(); val h = History(d, Open) { now }; h.add(Entry(1, "com.a", "typed long ago", now, 1)); h.settle()
        val f = d.listFiles()!!.single(); val old = File(d, "%013d-moved0.h".format(now)); assertTrue(f.renameTo(old)); now += 5000; val g = History(d, Open) { now }; g.add(Entry(2, "com.a", "typed today", now, 1)); assertEquals(listOf("typed today", "typed long ago"), g.read().map { it.text })
        old.setLastModified(now - 40 * Memory.DAY); g.tidy(30); assertEquals(listOf("typed today"), g.read().map { it.text })
    }
}
