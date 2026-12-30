package com.urujlabs.thumbolt

import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.Looks
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The whole keyboard, driven by touches, looked at as pictures. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class DeckTest {
    private lateinit var settings: Settings; private lateinit var memory: Memory
    private fun preview(look: String = Looks.DEFAULT, set: (Settings) -> Unit = {}): Preview {
        settings = Shots.prepare(); settings.lookId = look; settings.set("toured", true); set(settings)
        memory = Memory(File(Shots.app.filesDir, "k")).also { it.load(7f, 3f) }
        return Preview(Shots.app, settings, memory) { _, _ -> }.also { lay(it) }
    }
    private fun lay(v: View) { v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, 1080, v.measuredHeight) }
    private fun tap(p: Preview, k: Key, id: Int = 0, hold: Boolean = false) { val t = android.os.SystemClock.uptimeMillis(); p.deck.pipe.down(id, k.cx, k.cy, t); if (!hold) p.deck.pipe.up(id, t + 40) }
    private fun type(p: Preview, s: String) { for (c in s) { val b = p.deck.board; tap(p, if (c == ' ') b.find(Act.SPACE)!! else b.keys.first { it.text.equals(c.toString(), true) }) } }

    /** On a new install the "New here?" hint once pushed a fresh copy, and the question about it, off the strip. */
    @Test fun aFreshCopyComesBeforeTheHint() {
        val p = preview { it.set("toured", false) }; val real = object : com.urujlabs.thumbolt.ime.Host by p.deck.host { override val preview = false }
        val d = com.urujlabs.thumbolt.ime.Deck(Shots.app, settings, memory, com.urujlabs.thumbolt.core.TouchModel(), com.urujlabs.thumbolt.core.NextLetters(), real)
        fun codes(): List<String> { val f = com.urujlabs.thumbolt.ime.Strip::class.java.getDeclaredField("items").apply { isAccessible = true }; return (f.get(d.strip) as List<*>).map { i -> i!!.javaClass.getDeclaredField("code").apply { isAccessible = true }.get(i) as String } }
        d.strip.refresh(); assertEquals("tour", codes().first()); d.strip.fresh = "482193"; assertEquals(listOf("fresh", "tour"), codes().take(2)); d.strip.kept = "482193"; assertEquals(listOf("fresh", "kept", "tour"), codes().take(3))
        d.strip.fresh = null; d.strip.kept = null; assertEquals("tour", codes().first())
        // Its cross is in view on a phone as narrow as this one, and closes it for good.
        d.startField(); d.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), 0); d.layout(0, 0, 1080, d.measuredHeight); d.strip.refresh(); val b = android.graphics.Bitmap.createBitmap(1080, d.height, android.graphics.Bitmap.Config.ARGB_8888); d.draw(android.graphics.Canvas(b)); java.io.FileOutputStream(java.io.File("build/shots/tour.png")).use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }
    @Test fun boards() {
        val p = preview(); type(p, "hello"); Shots.shoot(p, 1080, 0, "deck-letters"); assertEquals("Hello", p.field.text.toString())
        tap(p, p.deck.board.find(Act.SYMBOLS)!!); Shots.shoot(p, 1080, 0, "deck-symbols")
        tap(p, p.deck.board.find(Act.SYMBOLS2)!!); Shots.shoot(p, 1080, 0, "deck-symbols2")
        p.deck.pipe.goTo(Layer.NUMPAD); Shots.shoot(p, 1080, 0, "deck-numpad")
    }
    @Test fun popup() {
        val p = preview("rice-paper"); type(p, "a"); val e = p.deck.board.find("e")!!; tap(p, e, hold = true); org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS); Shots.shoot(p, 1080, 0, "deck-popup")
        val q = preview("night-city") { it.set("numberRow", true) }; tap(q, q.deck.board.keys.first { it.text.equals("t", true) }, hold = true); Shots.shoot(q, 1080, 0, "deck-bubble-numbers")
    }
    @Test fun panels() {
        val p = preview(); memory.keepCopy("Meeting link https://example.org/abc and the notes from Tuesday", "com.android.chrome"); memory.keepCopy("482 913 is your sign-in code", "com.whatsapp"); memory.pin(memory.copies[0], true); memory.keepDraft("com.whatsapp", "1", "kal milte hain fir, I will bring the"); settings.shortcuts = listOf(Shortcut("addr", "221B Baker Street, London", false), Shortcut("brb", "be right back", true))
        for (n in listOf("home", "emoji", "clipboard", "drafts", "shortcuts", "edit", "looks", "size", "guide", "languages", "correct")) { p.deck.closePanel(); p.deck.open(n); lay(p); Thread.sleep(if (n == "looks") 2500 else 0); Shots.idle(); lay(p); Shots.shoot(p, 1080, 0, "panel-$n") }
    }
    @Test fun languages() {
        for (c in listOf("hi", "ur", "ar", "bn", "ta", "ru", "th", "ko", "tr", "de", "fr", "he", "el")) { val p = preview("plain-dark") { it.languages = listOf(c, "en"); it.language = c }; Shots.shoot(p, 1080, 0, "lang-$c") }
    }

    /** The keyboard is pulled bigger, and its keys into another shape, by its handles. */
    @Test fun pulled() {
        for (l in listOf(com.urujlabs.thumbolt.look.Looks.DEFAULT, "rice-paper")) {
            val s = Shots.prepare(); s.restore("{\"app\":\"keyboard\",\"settings\":{}}"); s.lookId = l; val p = Preview(Shots.app, s, Memory(java.io.File(Shots.app.filesDir, "pull"))) { _, _ -> }; lay(p); p.deck.open("size"); lay(p); Shots.shoot(p, 1080, 0, "size-$l")
            fun pull(x: Float, y: Float, dx: Float, dy: Float) { val v = p.deck; val t = android.os.SystemClock.uptimeMillis(); fun e(a: Int, x: Float, y: Float) { val m = android.view.MotionEvent.obtain(t, t, a, x, y, 0); v.dispatchTouchEvent(m); m.recycle() }; e(0, x, y); for (i in 1..8) e(2, x + dx * i / 8, y + dy * i / 8); e(1, x + dx, y + dy); lay(p) }
            val d = p.deck.d; val h = p.deck.height; pull(540f, p.deck.keysTop + 13 * d, 0f, -30 * d); assertTrue("taller ${p.deck.height} than $h", p.deck.height > h + 20 * d && s.num("height") > 1.05f); s.set("height", 1f); p.deck.readSettings(); lay(p)
            pull(15 * d, p.deck.keysTop + 52 * d + 40 * d, 60 * d, 0f); assertEquals("right", s.pick("oneHand")); assertTrue(s.num("oneHandWidth") < 0.9f); Shots.shoot(p, 1080, 0, "size-side-$l"); s.set("oneHand", "off"); p.deck.readSettings(); lay(p)
            val ph = p.deck.panel!!.height; val most = (ph - 134 * d).coerceIn(44 * d, 112 * d); val u = p.deck.board.unit / p.deck.board.rowHeight * most; val cy = p.deck.keysTop + 52 * d + most / 2
            pull(540f + u / 2 - 6 * d, cy, -14 * d, 0f); assertTrue("narrower keys ${s.num("capGapX")}", s.num("capGapX") > 0.2f); pull(540f - u / 2 + 6 * d, cy, 0f, -26 * d); assertTrue("larger letters ${s.num("letterScale")}", s.num("letterScale") > 1.1f)
            s.set("capRound", 0.9f); s.set("capGapY", 0.4f); p.deck.readSettings(); lay(p); Shots.shoot(p, 1080, 0, "size-pulled-$l"); p.deck.closePanel(); lay(p); Shots.shoot(p, 1080, 0, "caps-$l"); p.deck.open("sliders"); lay(p); Shots.shoot(p, 1080, 0, "sliders-$l")
            for (sh in listOf("pill", "hex", "circle")) { s.set("capShape", sh); p.deck.closePanel(); p.deck.readSettings(); lay(p); Shots.shoot(p, 1080, 0, "caps-$sh-$l") }
            pull(540f, p.deck.keysTop + 13 * d, 0f, 0f); s.restore("{\"app\":\"keyboard\",\"settings\":{}}")
        }
    }
}
