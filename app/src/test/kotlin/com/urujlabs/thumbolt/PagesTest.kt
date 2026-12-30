package com.urujlabs.thumbolt

import android.view.View
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.look.Looks
import com.urujlabs.thumbolt.ui.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class PagesTest {
    private fun app(look: String = Looks.DEFAULT, set: (Settings) -> Unit = {}): MainActivity { val s = Shots.prepare(); s.lookId = look; set(s); return Robolectric.buildActivity(MainActivity::class.java).setup().get() }
    private fun shoot(a: MainActivity, n: String) { Shots.idle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS); Shots.shoot(a.window.decorView, 1080, 2400, "page-$n") }
    @Test fun pages() {
        val a = app { it.shortcuts = listOf(Shortcut("addr", "221B Baker Street, London", false)); it.languages = listOf("en", "hi"); it.setRow("com.whatsapp", listOf("*emoji", "=haha", "!paste")); it.set("speed", "[{\"k\":\"Other keyboard\",\"w\":61,\"g\":8.2,\"e\":0},{\"k\":\"My Keyboard\",\"w\":66,\"g\":5.1,\"e\":0}]") }
        shoot(a, "home")
        for (p in listOf("looks", "editor", "board", "languages", "typing", "feel", "memory", "rows", "row:com.whatsapp", "shortcuts", "voice", "speed", "privacy", "guide", "guide:hold", "guide:spaces", "guide:fixall", "guide:drafts")) { a.go(p); if (p == "looks") { Shots.idle(); Thread.sleep(3500) }; shoot(a, p.replace(':', '-')); a.back(true) }
    }
    @Test fun words() {
        val a = app { it.always = mapOf("omw" to "on my way", "brb" to "be right back"); it.set("chosen", true); it.keepFor("com.whatsapp", "fix", "full"); it.keepFor("com.whatsapp", "look", "lava"); it.keepFor("com.whatsapp", "height", 1.12f); it.keepFor("com.termux", "sound", true) }
        a.memory.load(7f, 3f); for (x in listOf("thid" to "this", "eork" to "work", "cotrect" to "correct")) a.memory.fixed(x.first, x.second, "com.whatsapp"); a.memory.keepAsIs("yaar"); a.memory.keepAsIs("arre"); for (w in listOf("milte", "Jaipur", "hain", "yaar", "biryani", "thoda", "kal")) repeat(3) { a.memory.word(w) }
        for (p in listOf("correct", "fixes", "words", "apps", "app:com.whatsapp", "backup", "about")) { a.go(p); shoot(a, p.replace(':', '-')); a.back(true) }
        a.open(BoardPage(a, "com.whatsapp")); shoot(a, "own-board"); a.back(true); a.open(SearchPage(a)); fun f(v: View): android.widget.EditText? = if (v is android.widget.EditText) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { f(g.getChildAt(it)) } }
        for (q in listOf("auto correct", "capital", "saved")) { f(a.window.decorView)!!.setText(q); shoot(a, "search-" + q.replace(' ', '-')) }; a.back(true); shoot(a, "home-after")
    }
    @Test fun learnedAndGuides() {
        val a = app { it.set("chosen", true); it.set("toured", true) }; a.memory.load(7f, 3f); val m = a.memory
        val t = TouchModel(); val b = BoardMaker.make(Langs.get("en"), Layer.LETTERS, BoardShape(1080f, 150f)); val rnd = java.util.Random(3); for (i in 0 until 2600) { val k = b.keys.filter { it.isChar }.random(kotlin.random.Random(i)); val h = if (k.cx < 540) 0 else 1; t.learn(b, k, k.cx + (if (h == 0) 14 else -20) + rnd.nextGaussian().toFloat() * 12, k.cy + (if (h == 0) 26 else 9) + rnd.nextGaussian().toFloat() * 14, h) }
        m.write("touch", t.save()); m.flush(); for (w in listOf("milte", "Jaipur", "hain", "yaar", "biryani", "thoda", "kal")) repeat(3) { m.word(w) }; repeat(3) { m.followed("kal", "milte"); m.followed("milte", "hain"); m.followed("thanks", "🙏"); m.followed("yaar", "😂") }
        a.go("learned"); shoot(a, "learned"); fun texts(v: View): List<String> { val o = ArrayList<String>(); if (v is android.widget.TextView) o += v.text.toString(); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) o += texts(v.getChildAt(i)); return o }; val x = texts(a.window.decorView).joinToString(" "); println("  $x"); org.junit.Assert.assertTrue("low" in x && "kal → milte" in x && "thanks 🙏" in x)
        a.back(true); a.go("guide"); shoot(a, "guide-topics"); a.back(true); a.settings.set("toured", false); a.go("guide"); shoot(a, "guide-start"); a.back(true); a.go("record"); shoot(a, "record"); a.back(true); a.go("board"); shoot(a, "board-caps"); a.back(true)
    }
    @Test fun history() {
        val a = app { it.set("chosen", true); it.set("toured", true); it.set("history", "") }; a.memory.load(7f, 3f); a.memory.keepDraft("com.whatsapp", "1", "half a message about the trip"); a.go("history"); shoot(a, "history-choose"); a.back(true)
        a.settings.set("history", "all"); a.go("history"); Thread.sleep(400); shoot(a, "history-all"); a.back(true); a.settings.set("history", "none"); a.settings.set("historySeen", true); a.go("history"); shoot(a, "history-unsent"); a.back(true); a.go("memory"); shoot(a, "kept"); a.settings.set("history", "")
    }
    @Test fun light() { val a = app("rice-paper"); shoot(a, "light-home"); a.go("editor"); shoot(a, "light-editor") }
}
