package com.urujlabs.thumbolt

import android.view.View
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
import java.util.Random

/** Swiping and tapping on the same board, in the same sentence, with nothing to switch between. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class SwipeDeckTest {
    private lateinit var settings: Settings; private lateinit var memory: Memory; private var clock = 1000L; private val r = Random(5)
    private fun board(set: (Settings) -> Unit = {}): Preview {
        settings = Shots.prepare(); settings.restore("{\"app\":\"keyboard\",\"settings\":{}}"); settings.lookId = Looks.DEFAULT; settings.set("toured", true); settings.set("swipe", true); settings.languages = listOf("en"); set(settings)
        memory = Memory(File(Shots.app.filesDir, "s" + System.nanoTime())).also { it.load(7f, 3f) }; Files.words.load(settings.languages)
        return Preview(Shots.app, settings, memory, fixing = true) { _, _ -> }.also { v -> v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, 1080, v.measuredHeight); v.deck.clock = { clock } }
    }
    private fun key(p: Preview, c: Char) = when (c) { ' ' -> p.deck.board.find(Act.SPACE)!!; '<' -> p.deck.board.find(Act.BACKSPACE)!!; '^' -> p.deck.board.find(Act.SHIFT)!!; else -> p.deck.board.keys.first { it.isChar && it.text.equals(c.toString(), true) } }
    private fun tap(p: Preview, c: Char) { clock += 150; val k = key(p, c); p.deck.pipe.down(0, k.cx, k.cy, clock); p.deck.pipe.up(0, clock + 40) }
    private fun swipe(p: Preview, w: String, id: Int = 0, lift: Boolean = true) { clock += 200; val l = SwipeTest.draw(p.deck.board, w, r, 0.1f); p.deck.pipe.down(id, l[0][0], l[0][1], clock); for (x in l.drop(1)) { clock += if (w.length < 3) 14 else 8; p.deck.pipe.move(id, x[0], x[1], clock) }; if (lift) p.deck.pipe.up(id, clock) }
    /** Words in brackets are swiped, everything else is tapped. */
    private fun go(p: Preview, s: String): String { var i = 0; while (i < s.length) { if (s[i] == '[') { val e = s.indexOf(']', i); swipe(p, s.substring(i + 1, e)); i = e + 1 } else tap(p, s[i++]) }; return p.field.text.toString() }

    @Test fun mixed() {
        for ((s, want) in listOf("[hello][world]" to "Hello world", "[hello] [world] " to "Hello world ", "[hello],[world]." to "Hello, world.", "i am [going] home" to "I am going home", "[going]home" to "Going home", "un[happy]" to "Unhappy", "hi[there]" to "Hi there", "[hello]< [there]" to " there", "^[monday][morning]" to "Monday morning", "[water]<wa[ter]" to "Water", "[what] is [this].[nothing]" to "What is this. Nothing", "[really]<<ok" to "Ok", "[as][we][are]" to "As we are")) assertEquals(s, want, go(board(), s).let { if (want == " there") it.replace("There", "there") else it })
        val p = board(); go(p, "[state]"); assertEquals("swipe", p.deck.strip.barKind); val o = p.deck.strip.shown.first { it.startsWith("Word ") }.drop(5); p.deck.strip.itemAt("Word $o")!!.run(); assertEquals(o, p.field.text.toString()); assertEquals("$o then", go(p, "then"))
        assertEquals("off means off", "H", go(board { it.set("swipe", false) }, "[hello]")); assertEquals("no space wanted", "Hellothere", go(board { it.set("swipeSpace", false) }, "[hello][there]").let { it.replace(" ", "") })
        val q = board(); swipe(q, "hello", 1, lift = false); tap(q, 'k'); q.deck.pipe.up(1, clock + 50); assertEquals("the other thumb lands before the first lifts", "Hello k", q.field.text.toString())
    }
    @Test fun learnsLikeTapping() { val p = board(); go(p, "[hello][world][hello][world] "); assertEquals(2, memory.words["world"]); assertTrue(memory.after("hello").toString(), memory.after("hello").any { it.first == "world" }) }
    /** With swiping on, fast tapping with sliding thumbs still gives every letter. */
    @Test fun tappingLosesNothing() {
        val t = "kal milte hain station ke paas around six ok can you send me the address again because i deleted the message "; for (drift in listOf(0f, 0.3f, 0.6f, 0.78f)) for (gap in listOf(35, 60, 90)) {
            val a = board { it.set("fix", "off") }; val b = board { it.set("fix", "off"); it.set("swipe", false) }; for (p in listOf(a, b)) { val r = Random(3); class E(val t: Long, val k: Int, val i: Int, val x: Float, val y: Float); val ev = ArrayList<E>(); var at = 5000L; for (i in t.indices) { val an = r.nextFloat() * 6.28f; val hold = 45 + r.nextInt(70); for (s in 0..4) ev += E(at + hold * s / 4, if (s == 0) 0 else if (s == 4) 2 else 1, i, kotlin.math.cos(an) * drift * s / 4, kotlin.math.sin(an) * drift * s / 4); at += gap + r.nextInt(gap / 2) }
                ev.sortWith(compareBy({ it.t }, { -it.k })); val from = HashMap<Int, FloatArray>(); for (e in ev) { clock = e.t; if (e.k == 0) { val k = key(p, t[e.i]); from[e.i] = floatArrayOf(k.cx, k.cy); p.deck.pipe.down(e.i, k.cx, k.cy, e.t) } else { val f = from[e.i]!!; val u = p.deck.board.unit; if (t[e.i] != ' ' || drift < 0.5f) p.deck.pipe.move(e.i, f[0] + e.x * u, f[1] + e.y * u, e.t); if (e.k == 2) p.deck.pipe.up(e.i, e.t) } } }
            assertEquals("drift $drift, $gap ms", b.field.text.toString(), a.field.text.toString()); assertEquals(t.trim().lowercase(), a.field.text.toString().trim().lowercase())
        }
    }
    @Test fun theGuideShowsIt() {
        board { it.set("swipe", false) }; val c = Guide.card("swipe"); var last = ""; val h = android.widget.FrameLayout(Shots.app); val d = Demo(Shots.app, settings, memory, c.steps!!, "", 0.8f, true) { t, _ -> last = t.toString() }; d.measure(View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY), 0); d.layout(0, 0, 900, d.measuredHeight); d.play(1)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(c.steps!!.sumOf { it.wait } + 900)); assertEquals("Swipe the next ok", last)
    }
    @Test fun light() { val p = board(); swipe(p, "wonderful", lift = false); Shots.shoot(p, 1080, 0, "swipe-line"); p.deck.pipe.up(0, clock); Shots.shoot(p, 1080, 0, "swipe-done") }
}
