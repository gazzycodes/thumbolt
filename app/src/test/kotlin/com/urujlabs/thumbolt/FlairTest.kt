package com.urujlabs.thumbolt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.Looks
import com.urujlabs.thumbolt.ui.MainActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Flipping switches: the list stays where it is, nothing runs under the phone's own icons, and every switch has its show. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w432dp-h960dp-400dpi")
class FlairTest {
    private fun preview(look: String, set: (Settings) -> Unit = {}): Preview { val s = Shots.prepare(); s.lookId = look; s.set("toured", true); set(s); val m = Memory(File(Shots.app.filesDir, "k")).also { it.load(7f, 3f) }; return Preview(Shots.app, s, m) { _, _ -> }.also { it.deck.inset = 105; lay(it) } }
    private fun lay(v: View) { v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, 1080, v.measuredHeight) }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun tile(p: Preview, n: String) = all(p.deck).first { it.isClickable && it.contentDescription?.startsWith(n) == true }
    private fun list(p: Preview) = all(p.deck).first { it is KeepScroll } as KeepScroll
    private fun where(v: View): Int { val a = IntArray(2); v.getLocationInWindow(a); return a[1] }

    @Test fun menuStays() {
        for (look in listOf(Looks.DEFAULT, "rice-paper")) {
            val p = preview(look); p.deck.open("home"); lay(p); list(p).scrollTo(0, 365); val at = list(p).scrollY; assertTrue(at > 300); val h = p.deck.height; Shots.shoot(p, 1080, 0, "menu-$look")
            for (n in listOf("Suggestions", "Number row", "One hand", "Vibration", "Sounds", "Effects", "One hand", "One hand", "Effects", "Sounds", "Vibration", "Number row", "Suggestions")) {
                val v = tile(p, n); val y = where(v); val was = v.contentDescription.toString(); v.performClick(); lay(p); Shots.idle(); lay(p)
                assertEquals("$n: the menu stays where it was", at, list(p).scrollY); assertSame("$n is still the same tile", v, tile(p, n)); assertEquals("$n stays under the thumb", y, where(v)); assertEquals("the keyboard keeps its height while the menu is open", h, p.deck.height)
                if (n != "One hand") assertNotEquals(was, v.contentDescription.toString())
            }
            p.deck.settings.set("numberRow", true); p.deck.readSettings(); lay(p); p.deck.closePanel(); lay(p); assertTrue("the new row is there once the menu closes", p.deck.board.keys.any { it.text == "7" } && p.deck.board.keys.maxOf { it.y + it.h } + p.deck.keysTop + p.deck.inset < p.deck.height + 1); p.deck.open("home"); lay(p); assertEquals("a new menu starts at its top", 0, list(p).scrollY)
        }
    }
    /** What each list draws ends above the room of the phone's own icons, wherever it is scrolled to. */
    @Test fun nothingUnderTheIcons() {
        for (look in listOf(Looks.DEFAULT, "rice-paper", "night-city")) {
            val p = preview(look); val m = p.deck.memory; for (i in 0 until 14) { m.keepDraft("com.app$i", "1", "half a text number $i that was not sent"); m.keepCopy("copied $i", "com.app") }; for (i in 0 until 9) m.fixed("thid$i", "this$i", "com.app"); p.deck.settings.shortcuts = (0 until 12).map { Shortcut("s$it", "a longer text $it", false) }; p.deck.settings.languages = listOf("en", "hi", "bn", "ta", "te", "mr", "fr", "de", "es")
            for (n in listOf("home", "emoji", "clipboard", "drafts", "shortcuts", "edit", "looks", "size", "guide", "languages", "correct")) {
                p.deck.closePanel(); lay(p); p.deck.open(n); lay(p); Shots.idle(); lay(p); val low = p.deck.height - 105; val a = shot(p)
                all(p.deck).filterIsInstance<KeepScroll>().forEach { it.scrollBy(0, 97) }; all(p.deck).filterIsInstance<android.widget.ListView>().forEach { it.scrollListBy(97); it.layout(it.left, it.top, it.right, it.bottom) }; val b = shot(p)
                var off = 0; for (y in low + 1 until p.deck.height step 7) for (x in 5 until 1080 step 11) { val q = a.getPixel(x, y); val r = b.getPixel(x, y); if (q != r) off++; val l = a.getPixel(5, y); if (n != "size" && Math.abs((q shr 16 and 255) - (l shr 16 and 255)) > 60) off++ }
                assertEquals("$look, $n: the band of the icons stays clean", 0, off); assertTrue("$n ends above it", p.deck.panel!!.bottom <= low)
            }
        }
    }
    private fun shot(v: View): Bitmap { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); return b }

    @Test fun shows() {
        val sw = Settings.ALL.filter { it.kind == Setting.Kind.SWITCH }.map { it.key }; assertEquals("every switch has a show of its own", emptyList<String>(), sw.filter { it !in Flair.SHOWS })
        for (id in listOf(Looks.DEFAULT, "rice-paper")) { val look = Looks.ALL.first { it.id == id }; val ink = Ink(look); val f = Flair(Shots.app); var now = 1000L; f.clock = { now }
            val keys = Flair.SHOWS.keys.toList(); val W = 1080; val H = 817; f.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY)); f.layout(0, 0, W, H); val z = 0.25f; val times = listOf(true to 130L, true to 330L, true to 620L, true to 860L, false to 200L, false to 520L)
            val sheet = Bitmap.createBitmap((W * z).toInt() * times.size * 2 + 20, ((H * z).toInt() + 6) * ((keys.size + 1) / 2), Bitmap.Config.ARGB_8888); val c = Canvas(sheet); c.drawColor(0xFF444444.toInt())
            for ((i, k) in keys.withIndex()) for ((j, t) in times.withIndex()) { f.stop(); now = 1000; f.play(k, RectF(550f, 420f, 780f, 590f), t.first, ink, look, 1f); now += t.second; c.save(); c.translate((j + (i % 2) * times.size) * W * z + (i % 2) * 20, (i / 2) * (H * z + 6)); c.clipRect(0f, 0f, W * z, H * z); c.scale(z, z); c.drawColor(ink.bg); val p = android.graphics.Paint(1).apply { color = if (t.first) ink.accent else ink.high }; c.drawRoundRect(RectF(550f, 420f, 780f, 590f), 40f, 40f, p); f.draw(c); c.restore() }
            java.io.File("build/shots").mkdirs(); java.io.File("build/shots/shows-$id.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 90, it) }
            f.stop(); now = 1000; f.play("sound", RectF(10f, 10f, 90f, 90f), true, ink, look, 1f); assertEquals(View.VISIBLE, f.visibility); now += 1200; f.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888))); Shots.idle(); assertFalse(f.alive); assertEquals("gone when it is over", View.GONE, f.visibility)
            f.play("sound", RectF(10f, 10f, 90f, 90f), true, ink, look, 0f); assertFalse("no show with effects off", f.alive)
        }
    }
    @Test fun appPagesStay() {
        val s = Shots.prepare(); s.set("chosen", true); val a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); fun idle() { Shots.idle(); org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS) }
        var n = 0; for (p in listOf("correct", "typing", "board", "feel", "memory", "voice", "app:com.whatsapp")) { a.go(p); idle(); fun sc() = all(a.window.decorView).first { it is KeepScroll } as KeepScroll
            for (i in all(a.window.decorView).filter { it is Toggle }.indices) { val t = all(a.window.decorView).filter { it is Toggle }.getOrNull(i) ?: break; t.requestRectangleOnScreen(android.graphics.Rect(0, 0, t.width, t.height), true); idle(); val y = sc().scrollY; val w = where(t); t.performClick(); idle(); val u = all(a.window.decorView).filter { it is Toggle }[i]; assertEquals("$p, switch $i: the page stays", y, sc().scrollY); assertEquals("$p, switch $i stays under the thumb", w, where(u)); n++ }
            a.back(true); idle() }
        assertTrue("$n switches", n > 30)
        a.go("looks"); idle(); a.back(true)
    }
}
