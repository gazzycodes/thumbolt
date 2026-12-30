package com.urujlabs.thumbolt

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import com.urujlabs.thumbolt.look.Looks
import com.urujlabs.thumbolt.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The speed test as someone meets it: chips to choose, a line to type, and an end that says what went wrong. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class SpeedTest {
    private lateinit var a: MainActivity
    private fun open(look: String = Looks.DEFAULT, more: Boolean = false, set: (Settings) -> Unit = {}): MainActivity { val s = Shots.prepare(); s.restore("{\"app\":\"keyboard\",\"settings\":{}}"); s.set("toured", true); s.set("chosen", true); s.lookId = look; set(s); Files.words.load(s.languages); a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); a.go("speed"); idle(300); if (more) { val v = views().first { it.contentDescription?.startsWith("What counts") == true }; v.performClick(); idle(60) }; return a }
    private fun idle(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun views(v: View = a.window.decorView): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun texts() = views().filterIsInstance<TextView>().filter { it !is EditText && it.isShown }.map { it.text.toString() }.filter { it.isNotEmpty() }
    private val pad get() = views().filterIsInstance<EditText>().single()
    private val line get() = pad.contentDescription.toString().removePrefix("Type this: ")
    private fun click(t: String) { val v = views().firstOrNull { it.isClickable && (it.contentDescription?.toString() == t || views(it).any { x -> x is TextView && x.text.toString() == t }) }; assertNotNull("no $t in ${texts()}", v); v!!.performClick(); idle(60) }
    private fun type(t: String, gap: Long = 90) { for (c in t) { idle(gap); pad.text.append(c) } }
    private fun shot(n: String) { idle(500); Shots.shoot(a.window.decorView, 1080, 2400, "speed-$n") }
    private fun count() = org.json.JSONArray(a.settings.text("speed", "[]")).length()

    /** What was on the screenshot: all there but the full stop. */
    @Test fun aMissingFullStopEndsAndIsNamed() {
        open(); shot("start"); val l = line; assertTrue(l, l.last() in ".?!"); type(l.dropLast(1)); assertTrue(texts().toString(), texts().any { it.contains("still to come. Or press space to end") }); shot("near"); assertEquals(0, count()); pad.text.append(" "); idle(300)
        assertEquals(1, count()); assertTrue(texts().toString(), texts().any { it == "Wrong at the end" } && texts().any { it.endsWith("left out") }); shot("missing")
        // The same without pressing anything: a rest ends it, and the rest does not count as time.
        click("Next"); type(line.dropLast(1)); val before = texts(); idle(3100); assertEquals(2, count()); val o = org.json.JSONArray(a.settings.text("speed", "[]")); assertEquals(o.getJSONObject(0).getDouble("w"), o.getJSONObject(1).getDouble("w"), 12.0); assertFalse(before.any { it == "Wrong at the end" })
    }
    @Test fun aCleanRun() {
        open(); type(line); idle(100); assertEquals(1, count()); assertTrue(texts().toString(), "Not one mistake" in texts() && "100%" in texts()); shot("clean"); val keep = pad; type("more keys after the end"); assertEquals("", pad.text.toString()); assertEquals(1, count())
        pad.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); assertSame("the field stays, so the keyboard does too", keep, pad); assertFalse("Not one mistake" in texts()); type(line.take(6)); assertEquals(6, pad.text.length); Shots.shoot(a.window.decorView, 1080, 1610, "speed-closed"); assertFalse("Punctuation" in texts()); click("What counts. Sentences, normal, with punctuation and capitals"); assertTrue("Punctuation" in texts())
    }
    @Test fun everyMistakeShows() {
        open { it.set("speedLength", "medium") }; val l = line; val w = l.split(' ').toMutableList(); w[1] = w[1].dropLast(1) + "x"; w[4] = w[4] + "e"; w[9] = w[9].drop(1); val bad = w.joinToString(" ").let { x -> val i = x.indexOf(' ', x.length / 2); x.removeRange(i, i + 1) }
        type(bad.take(bad.length * 2 / 3)); shot("during"); type(bad.drop(bad.length * 2 / 3)); idle(3100); assertEquals(1, count()); assertTrue(texts().toString(), texts().any { it == "Space left out" } && texts().count { it.contains(" in place of ") || it.contains("too many") || it.contains("left out") } >= 3); shot("mistakes")
        open(Looks.ALL.first { !it.dark }.id) { it.set("speedLength", "medium") }; val k = line; type(k.take(20)); type("zz"); type(k.substring(20, 60).replaceFirst(" ", "")); shot("light")
        click("Start over"); assertEquals("the same line again", k, line); assertEquals("", pad.text.toString())
    }
    /** Every choice changes the text at once, keeps the field, and keeps its own results. */
    @Test fun strictness() {
        open(more = true); shot("choices"); val f = pad; type(line); assertEquals(1, count()); click("Punctuation"); assertTrue(line, line.none { it in ".,!?;:\"'" }); assertSame(f, pad); assertTrue("nothing to compare with yet: ${texts()}", texts().any { it.startsWith("No results with these choices yet") }); click("Capitals"); assertTrue(line, line == line.lowercase()); assertEquals(0, pad.inputType and android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        click("Numbers"); assertTrue(line, line.any { it.isDigit() }); click("Hard"); click("Long"); assertTrue(line, line.split(' ').size > 40); shot("long"); type(line.take(170)); idle(400); shot("long-typing"); Shots.shoot(a.window.decorView, 1080, 1610, "speed-above-keys"); click("Start over"); click("Words"); click("Easy"); assertTrue(line, line.split(' ').size >= 40); type(line); assertEquals(2, count()); assertTrue(texts().toString(), texts().any { it == "Words, easy, with numbers." })
        val b = a.settings.backup(); click("Punctuation"); click("Capitals"); click("Numbers"); click("Normal"); click("Short"); click("Sentences"); assertTrue(texts().toString(), texts().any { it == "Sentences, normal, with punctuation and capitals." }); assertTrue(a.settings.restore(b)); assertFalse(a.settings.on("speedMarks")); assertEquals("words", a.settings.pick("speedText"))
    }
    @Test fun helpAndFree() {
        open(more = true); assertTrue(pad.inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0); assertTrue(pad.imeOptions and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0); assertEquals(Editor.TIMED, pad.privateImeOptions); click("Autocorrect helps"); assertEquals(0, pad.inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); type(line); assertTrue(texts().toString(), texts().any { it.startsWith("Autocorrect was helping") } && texts().any { it.endsWith("autocorrect on.") }); click("Autocorrect helps")
        click("Type freely"); type("anything at all in any language"); shot("free"); click("Stop and keep"); assertEquals(2, count()); assertTrue(texts().any { it.startsWith("Kept.") }); click("Next"); assertEquals("", pad.text.toString())
    }
    @Test fun ownLanguage() {
        for (l in listOf("hi", "de", "es", "ru", "bn", "th")) { open(more = true) { it.languages = listOf("en", l); it.set("speedText", "words") }; click(Langs.get(l).name); println("  $l: $line"); assertTrue(line, line.any { it.code > 127 } || l in listOf("de", "es")); type(line); assertEquals(1, count()); assertTrue(texts().toString(), "Not one mistake" in texts()); if (l == "hi") { click("Next"); type(line.take(12) + "क" + line.substring(12, 24)); shot("hindi") } }
    }
    @Test fun oldResultsStay() {
        open { it.set("speed", "[{\"k\":\"My Keyboard\",\"w\":85,\"g\":12.1,\"e\":2.9},{\"k\":\"My Keyboard\",\"w\":85,\"g\":12.1,\"e\":2.9}]") }; assertTrue(texts().toString(), texts().any { it.contains("From before this test was made stricter") && it.contains("My Keyboard 85 in 2 tries") }); type(line); assertEquals(3, count()); assertTrue(texts().any { it.startsWith("1 try, best") })
    }
    @Test fun foundInSearch() {
        open(); a.back(true); a.open(SearchPage(a)); for ((q, want) in listOf("monkeytype" to "Speed test", "strict" to "Punctuation", "accuracy" to "Speed test", "emoji replace" to "", "swap" to "Tapping an emoji", "behind" to "Tapping an emoji", "speed" to "See how fast and how exact you are")) { pad.setText(q); idle(50); if (want.isNotEmpty()) assertTrue("$q: ${texts()}", want in texts()) }
    }
    /** In the test nothing is offered and nothing is learned, and the strip doesn't call it private. */
    @Test fun theKeyboardKeepsOut() {
        val s = Shots.prepare(); val i = android.view.inputmethod.EditorInfo().apply { privateImeOptions = Editor.TIMED; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING; packageName = "com.urujlabs.thumbolt" }
        s.languages = listOf("en"); Files.words.load(s.languages); val m = Memory(java.io.File(Shots.app.filesDir, "s" + System.nanoTime())).also { it.load(7f, 3f) }; val p = Preview(Shots.app, s, m, fixing = true) { _, _ -> }; p.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); p.layout(0, 0, 1080, p.measuredHeight)
        p.deck.editor.start(i); p.deck.startField(); var c = 1000L; p.deck.clock = { c }; for (x in "thid pizza haha") { c += 150; val k = if (x == ' ') p.deck.board.find(Act.SPACE)!! else p.deck.board.find(x.toString())!!; p.deck.pipe.down(0, k.cx, k.cy, c); p.deck.pipe.up(0, c + 40) }; idle(300); assertEquals("thid pizza haha", p.field.text.toString()); assertTrue(p.deck.strip.shown.toString(), p.deck.strip.shown.none { it.startsWith("Word") || it.startsWith("Emoji ") || it == "Private field" }); assertTrue(m.words.isEmpty())
    }
}
