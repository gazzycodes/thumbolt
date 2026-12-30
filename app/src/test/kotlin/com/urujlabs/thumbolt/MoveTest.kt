package com.urujlabs.thumbolt

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files as F

/** This keyboard under a new name takes over from the one under the earlier name: what comes, what stays, and who gets nothing. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class MoveTest {
    /** The new app: the same phone, but a storage and a name of its own. */
    private class New(b: Context) : ContextWrapper(b) {
        private val d = F.createTempDirectory("new").toFile()
        override fun getPackageName() = "com.new.keyboard"; override fun getFilesDir() = File(d, "files").apply { mkdirs() }; override fun getNoBackupFilesDir() = File(d, "nb").apply { mkdirs() }
        override fun createDeviceProtectedStorageContext() = this; override fun getSharedPreferences(n: String, m: Int) = super.getSharedPreferences("new-$n", m); override fun getApplicationContext() = this
    }
    private object Open : Lock { override val guarded = false; override fun close(key: ByteArray) = key; override fun open(x: ByteArray) = x }
    private val c: Context get() = Shots.app; private val first = HandOver.same
    @Before fun up() { Shots.prepare(c); HandOver.same = { _, _ -> true }; val p = ProviderInfo().apply { authority = "com.old.keyboard.move"; packageName = c.packageName; name = "HandOver"; applicationInfo = c.applicationInfo }; shadowOf(c.packageManager).addOrUpdateProvider(p); val o = Robolectric.buildContentProvider(HandOver::class.java).create(p).get(); Fetch.direct = { o.part(it) } }
    @After fun down() { Fetch.direct = null; HandOver.same = first }
    private fun memory(x: Context) = Memory(File(x.filesDir, "kept")).also { it.load(30f, 30f) }
    /** A phone where the old keyboard has been lived with for a while. */
    private fun lived() {
        Settings(c).apply { set("height", 1.12f); set("fix", "full"); set("toPc", false); languages = listOf("en", "hi"); shortcuts = listOf(Shortcut("addr", "221B Baker Street", false)); keep(currentLook(false).with("radius", 0.4f).copyAs("mine-1", "Mine")); keepFor("com.chat", "height", 0.9f); setRow("com.old.keyboard", listOf("copies")) }
        memory(c).apply { forgetAll(); words["chaloge"] = 9; followed("good", "morning"); keepAsIs("fhe"); saveWords(); keepCopy("a pinned address", "com.chat"); keepDraft("com.chat", "1", "half a thought", newId()); write("touch", "v 512\nx"); flush() }
        HandOver.photo(c).writeBytes(byteArrayOf(1, 2, 3))
    }
    private fun com.urujlabs.thumbolt.look.Look.copyAs(id: String, name: String) = com.urujlabs.thumbolt.look.Look.from(json().put("id", id).put("name", name))

    @Test fun setupAndLearning() {
        lived(); val n = New(c); val s = Settings(n); val m = memory(n); val h = History(File(n.noBackupFilesDir, "history"), Open); val f = Fetch(n, "com.old.keyboard")
        val w = f.what()!!; assertEquals(1, w[Load.DRAFTS]); assertEquals(1, w[Load.COPIES]); assertTrue(w[Load.LEARNED]!! > 0)
        assertTrue(f.bring(Load.SETUP, s, m, h)); val t = Settings(n); assertEquals(1.12f, t.num("height"), 0.001f); assertEquals("full", t.pick("fix")); assertFalse(t.on("toPc")); assertEquals(listOf("en", "hi"), t.languages); assertEquals("addr", t.shortcuts.single().trigger); assertEquals("Mine", t.mine.single().name); assertTrue(t.has("com.chat", "height")); assertEquals("its own pages under the new id", listOf("copies"), t.row("com.new.keyboard")); assertNull(t.row("com.old.keyboard")); assertTrue(t.flag("moved")); assertFalse("nothing is changed over there", Settings(c).flag("moved")); assertArrayEquals(byteArrayOf(1, 2, 3), HandOver.photo(n).readBytes())
        assertTrue(f.bring(Load.LEARNED, s, m, h)); m.load(30f, 30f); assertEquals(9, m.own["chaloge"]); assertEquals("morning", m.after("good").single().first); assertTrue("fhe" in m.never); assertEquals("v 512\nx", m.read("touch")); assertTrue("texts stay behind unless ticked", m.drafts.isEmpty() && m.copies.isEmpty() && !h.any)
    }
    @Test fun ownTextsAreAdded() {
        lived(); val n = New(c); val s = Settings(n); val m = memory(n); val h = History(File(n.noBackupFilesDir, "history"), Open); val f = Fetch(n, "com.old.keyboard"); m.keepDraft("com.mail", "2", "written here", m.newId() + 5); m.keepCopy("copied here", "com.mail"); m.flush()
        for (i in 1..2) { assertTrue(f.bring(Load.DRAFTS, s, m, h)); assertTrue(f.bring(Load.COPIES, s, m, h)); m.load(30f, 30f) }
        assertEquals("both, and a second time adds nothing", setOf("written here", "half a thought"), m.drafts.map { it.text }.toSet()); assertEquals(2, m.drafts.size); assertEquals(setOf("copied here", "a pinned address"), m.copies.map { it.text }.toSet()); assertEquals(2, m.copies.size)
    }
    @Test fun historyKeepsItsDays() {
        val now = 1_700_000_000_000L; val d = F.createTempDirectory("h").toFile(); val l = listOf(Entry(3, "com.b", "today 😂", now, 1), Entry(2, "com.a", "last week\nसुबह", now - 7 * Memory.DAY, 0), Entry(1, "com.a", "long ago", now - 40 * Memory.DAY, 2)); val back = Moving.unpackHistory(Moving.packHistory(l)); assertEquals(l.map { it.text }, back.map { it.text })
        val h = History(d, Open) { now }; h.add(Entry(9, "com.c", "typed in the new one", now + 5, 0)); h.settle(); d.listFiles()!!.forEach { it.setLastModified(now) }; h.take(back); h.take(back); h.settle(); assertEquals(listOf("typed in the new one", "today 😂", "last week\nसुबह", "long ago"), h.read().map { it.text }); assertEquals(listOf(0, 1, 0, 2), h.read().map { it.state }); h.tidy(30); h.settle(); assertEquals("old ones go when they would have gone", 3, h.read().size)
    }
    @Test fun nobodyElseGetsAnything() { lived(); HandOver.same = first; val n = New(c); val f = Fetch(n, "com.old.keyboard"); assertNull(f.what()); val m = memory(n); for (l in Load.entries) assertFalse(l.name, f.bring(l, Settings(n), m, History(File(n.noBackupFilesDir, "history"), Open))); assertEquals("lost", f.history()); assertNull("and nobody poses as the earlier one", Fetch.earlier(n)) }
    @Test fun thePage() {
        lived(); val a = Robolectric.buildActivity(com.urujlabs.thumbolt.ui.MainActivity::class.java).setup().get(); fun shoot(n: String) { for (i in 1..8) { Thread.sleep(500); Shots.idle() }; Shots.shoot(a.window.decorView, 1080, 2400, "page-move-$n") }
        fun all(v: android.view.View): List<android.view.View> { return listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList() }
        fun text() = all(a.window.decorView).filterIsInstance<android.widget.TextView>().joinToString("/") { it.text }
        a.open(com.urujlabs.thumbolt.ui.MovePage(a, "com.old.keyboard")); shoot("ticks"); assertTrue(text(), "What it learned" in text() && "Bring it over" in text()); val on = all(a.window.decorView).filterIsInstance<com.urujlabs.thumbolt.ime.Toggle>().associate { "${it.contentDescription}" to it.on }; assertEquals(mapOf("Settings and themes" to true, "What it learned" to true, "Copies" to false, "Drafts" to false, "History" to false), on)
        all(a.window.decorView).first { it is android.widget.TextView && "Bring it over" in it.text && it.isShown }.let { var v: android.view.View? = it; while (v != null && !v.hasOnClickListeners()) v = v.parent as? android.view.View; v!!.performClick() }; shoot("done"); assertTrue(text(), "Everything is here" in text())
    }
    /** The results of the speed test and what is kept per app carry the keyboard's own name. Both must read right under the new one. */
    @Test fun itsOwnNameGoesAlong() {
        val was = org.json.JSONObject().put("settings", org.json.JSONObject().put("speed", """[{"k":"Old Keys","w":61},{"k":"Another","w":50}]""").put("apps", """{"com.old.keyboard":{"height":"1.1"},"com.chat":{"height":"0.9"}}""").put("height", "1.0")).toString()
        val o = org.json.JSONObject(com.urujlabs.thumbolt.core.Moving.renamed(was, "com.old.keyboard", "com.new.keyboard", "Old Keys", "New Keys")).getJSONObject("settings")
        val r = org.json.JSONArray(o.getString("speed")); assertEquals(listOf("New Keys", "Another"), (0 until r.length()).map { r.getJSONObject(it).getString("k") })
        val a = org.json.JSONObject(o.getString("apps")); assertFalse(a.has("com.old.keyboard")); assertEquals("1.1", a.getJSONObject("com.new.keyboard").getString("height")); assertEquals("0.9", a.getJSONObject("com.chat").getString("height")); assertEquals("1.0", o.getString("height"))
        val broken = org.json.JSONObject().put("settings", org.json.JSONObject().put("speed", "not a list").put("apps", "{")).toString(); assertEquals("not a list", org.json.JSONObject(com.urujlabs.thumbolt.core.Moving.renamed(broken, "a", "b", "A", "B")).getJSONObject("settings").getString("speed"))
    }
    /** An earlier version from before the move existed says nothing at all. The page has to say what to do then, and work as soon as it can. */
    @Test fun tooOldToHandOver() {
        lived(); HandOver.same = { _, _ -> false }
        run {
            val a = Robolectric.buildActivity(com.urujlabs.thumbolt.ui.MainActivity::class.java).setup().get(); fun rest() { for (i in 1..6) { Thread.sleep(300); Shots.idle() } }
            fun all(v: android.view.View): List<android.view.View> { return listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList() }
            fun text() = all(a.window.decorView).filterIsInstance<android.widget.TextView>().joinToString("/") { it.text }
            fun press(w: String) { var v: android.view.View? = all(a.window.decorView).first { it is android.widget.TextView && w in it.text && it.isShown }; while (v != null && !v.hasOnClickListeners()) v = v.parent as? android.view.View; v!!.performClick(); rest() }
            a.open(com.urujlabs.thumbolt.ui.MovePage(a, "com.old.keyboard")); rest(); Shots.shoot(a.window.decorView, 1080, 2400, "page-move-old"); assertTrue(text(), "needs an update first" in text()); assertFalse(text(), "Bring it over" in text())
            press("Get its last version"); val went = org.robolectric.Shadows.shadowOf(a).nextStartedActivity; assertEquals("https://github.com/gazzycodes/thumbolt/raw/apk/My-Keyboard.apk", went.dataString)
            HandOver.same = { _, _ -> true }; press("Try again"); assertTrue(text(), "Bring it over" in text())
        }
    }
}
