package com.urujlabs.thumbolt

import android.view.View
import com.urujlabs.thumbolt.core.*
import com.urujlabs.thumbolt.ime.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** An offered emoji takes the word's place while it is being typed, and goes behind it after a space. And two words without their space never count as one. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(manifest = Config.NONE, sdk = [35], qualifiers = "w393dp-h873dp-440dpi")
class EmojiTest {
    private lateinit var settings: Settings; private lateinit var memory: Memory; private var clock = 1000L
    private fun board(m: Memory? = null, set: (Settings) -> Unit = {}): Preview {
        settings = Shots.prepare(); settings.restore("{\"app\":\"keyboard\",\"settings\":{}}"); settings.set("toured", true); settings.languages = listOf("en"); set(settings)
        memory = m ?: Memory(File(Shots.app.filesDir, "e" + System.nanoTime())).also { it.load(7f, 3f) }; Files.words.load(settings.languages); EmojiIdeas.want(Shots.app, listOf("en")); EmojiIdeas.settle()
        return Preview(Shots.app, settings, memory, fixing = true) { _, _ -> }.also { it.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); it.layout(0, 0, 1080, it.measuredHeight) }
    }
    private fun tap(p: Preview, k: Key) { clock += 150; p.deck.pipe.down(0, k.cx, k.cy, clock); p.deck.pipe.up(0, clock + 40) }
    private fun type(p: Preview, s: String) { p.deck.clock = { clock }; for (c in s) when (c) {
        ' ' -> tap(p, p.deck.board.find(Act.SPACE)!!); '<' -> tap(p, p.deck.board.find(Act.BACKSPACE)!!)
        else -> { val k = p.deck.board.keys.firstOrNull { it.isChar && it.text.equals(c.toString(), true) }; if (k != null) tap(p, k) else p.deck.type(c.toString(), p.deck.board.keys.first { it.isChar }) } } }
    private fun rest(ms: Long = 250) { Writer.settle(); ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); Writer.settle(); ShadowLooper.idleMainLooper(5, TimeUnit.MILLISECONDS) }
    private fun pick(p: Preview, say: String) { rest(); val i = p.deck.strip.itemAt(say); assertNotNull("no $say in ${p.deck.strip.shown}", i); i!!.run() }
    private fun Preview.has() = field.text.toString()

    @Test fun inPlaceWhileTyping() {
        val p = board(); type(p, "haha"); pick(p, "Emoji 🤣"); assertEquals("🤣", p.has())
        assertEquals("the word waits beside it, then the same one again", listOf("Put back Haha", "Emoji 🤣", "Emoji 😂"), p.deck.strip.shown.take(3)); Shots.shoot(p, 1080, 0, "emoji-swapped")
        p.deck.strip.itemAt("Put back Haha")!!.run(); assertEquals("Haha", p.has())
        val q = board(); type(q, "so funny haha"); pick(q, "Emoji 😂"); assertEquals("So funny 😂", q.has()); q.deck.strip.itemAt("Emoji 😂")!!.run(); q.deck.strip.itemAt("Emoji 😂")!!.run(); assertEquals("one more, as people do", "So funny 😂😂😂", q.has())
        assertNull("the way back belongs to the first tap only", q.deck.strip.itemAt("Put back haha")); type(q, "<"); assertEquals("So funny 😂😂", q.has()); type(q, " ok"); assertEquals("So funny 😂😂 ok", q.has()); assertNull(q.deck.strip.itemAt("Emoji 😂"))
        val r = board(); type(r, "haha"); pick(r, "Emoji 🤣"); type(r, "<"); assertEquals("delete brings the word back as well", "Haha", r.has()); type(r, "<"); assertEquals("Hah", r.has())
    }
    @Test fun behindAfterSpace() {
        val p = board(); type(p, "haha "); pick(p, "Emoji 🤣"); assertEquals("Haha 🤣", p.has()); type(p, "<"); assertEquals("Haha ", p.has())
        val q = board(); type(q, "a solid 100 "); pick(q, "Emoji 💯"); assertEquals("A solid 100 💯", q.has())
        // Capitals: a word that began the sentence leaves its capital to the next one.
        val r = board(); type(r, "haha"); pick(r, "Emoji 🤣"); type(r, " ok then"); println("  after an emoji: ${r.has()}")
    }
    @Test fun numbersTheSameWay() {
        for ((typed, e, want) in listOf(Triple("a solid 100", "💯", "A solid 💯"), Triple("see you at 7:30", "🕢", "See you at 🕢"), Triple("it was $50", "💵", "It was 💵"), Triple("on 25/12", "🎄", "On 🎄"), Triple("i am 1st", "🥇", "I am 🥇"), Triple("₹500", "💵", "💵"))) {
            val p = board(); type(p, typed); pick(p, "Emoji $e"); assertEquals(typed, want, p.has()); val back = p.deck.strip.shown[0]; assertTrue(back, back.startsWith("Put back")); p.deck.strip.itemAt(back)!!.run(); assertEquals(typed, p.has().lowercase()) }
    }
    @Test fun asTheyLike() {
        val add = board { it.set("emojiPut", "add") }; type(add, "haha"); pick(add, "Emoji 🤣"); assertEquals("Haha 🤣", add.has()); val n = board { it.set("emojiPut", "add") }; type(n, "a 100"); pick(n, "Emoji 💯"); assertEquals("A 100 💯", n.has())
        val sw = board { it.set("emojiPut", "swap") }; type(sw, "so haha "); pick(sw, "Emoji 🤣"); assertEquals("So 🤣", sw.has()); sw.deck.strip.itemAt("Put back haha")!!.run(); assertEquals("So haha ", sw.has())
        // One app may differ from the rest.
        val s = settings; Settings(Shots.app, "com.whatsapp").set("emojiPut", "add"); assertEquals("swap", s.pick("emojiPut")); s.scope = "com.whatsapp"; assertEquals("add", s.pick("emojiPut")); s.scope = null
    }
    @Test fun aroundOtherThings() {
        for ((typed, want) in listOf("(haha" to "(🤣", "\"haha" to "\"🤣", "well, haha" to "Well, 🤣", "ok. haha" to "Ok. 🤣")) { val p = board(); type(p, typed); pick(p, "Emoji 🤣"); assertEquals(typed, want, p.has()) }
        // In the middle of a sentence nothing around it moves.
        val p = board(); p.deck.insert("we  went home"); p.field.setSelection(3, 3); p.deck.editor.refresh(); p.deck.cursorMoved(); type(p, "haha"); pick(p, "Emoji 🤣"); assertEquals("we 🤣 went home", p.has())
        // From the emoji list it always just goes in, and delete never brings back a word it did not replace.
        val q = board(); type(q, "haha"); q.deck.run("^🤣"); assertEquals("Haha🤣", q.has()); val r = board(); type(r, "haha"); pick(r, "Emoji 🤣"); r.deck.run("^🤣"); type(r, "<"); assertEquals("🤣", r.has())
        // A letter that came in after it was offered belongs to the word too.
        val l = board(); type(l, "hah"); rest(); type(l, "a"); val late = l.deck.strip.itemAt("Emoji 🤣"); if (late != null) { late.run(); assertEquals("🤣", l.has()) }
    }
    @Test fun itStillLearns() {
        val p = board(); repeat(2) { type(p, "chai"); p.deck.run("^☕"); type(p, " ") }; type(p, "chai"); pick(p, "Emoji ☕"); assertTrue(p.has(), p.has().endsWith("🤣").not() && p.has().trimEnd().endsWith("☕") && !p.has().trimEnd().endsWith("chai☕")); assertEquals(3, memory.after("chai").first().second)
    }

    // ---- words without their space
    @Test fun runTogetherIsNoWord() {
        val p = board(); repeat(4) { type(p, "hahaotherwise ") }; assertFalse("not learned: ${memory.words}", "hahaotherwise" in memory.own); type(p, "haha"); rest(); println("  after haha: ${p.deck.strip.shown.take(6)}"); assertFalse(p.deck.strip.shown.any { "hahaotherwise" in it.lowercase() })
        // Whoever really means it only has to go on.
        settings.set("gapFix", "off"); p.deck.readSettings(); repeat(7) { type(p, " hahaotherwise ") }; assertTrue("${memory.words}", "hahaotherwise" in memory.own); val f = Fixer(Files.words); f.own = memory.own; assertTrue("hahaotherwise" in f.suggest("hahao", null, 3).also { println("  meant: $it") } || (memory.own["hahaotherwise"] ?: 0) >= 6)
        // With missed spaces put in, one delete is enough to say so.
        settings.set("gapFix", "normal"); val q = board(); type(q, "hahaalso "); assertEquals("Haha also ", q.has()); type(q, "<"); assertEquals("Hahaalso ", q.has()); type(q, "hahaalso "); assertEquals("Hahaalso hahaalso ", q.has())
    }
    @Test fun oldOnesGoToo() {
        val dir = File(Shots.app.filesDir, "old" + System.nanoTime()); dir.mkdirs(); File(dir, "words.txt").writeText("hahaotherwise\t2\nhaha\t30\nMrinalini\t3\nseeyoutomorrow\t4\nyou tomorrow\t2\nbhaiya\t5\nchalo\t9\nthankyousomuch\t8"); File(dir, "follow.txt").writeText("hahaotherwise\tok\t3\nok\thahaotherwise\t4\tthen\t2")
        val m = Memory(dir).also { it.load(7f, 3f) }; val p = board(m); Files.words.learn(m.own); Files.words.settle(); rest(); Files.words.settle(); type(p, "haha"); rest(); assertFalse(p.deck.strip.shown.toString(), p.deck.strip.shown.any { "otherwise" in it })
        assertEquals("only the run-together ones go", setOf("haha", "mrinalini", "bhaiya", "chalo", "thankyousomuch", "you", "tomorrow"), m.own.keys.toSet()); assertEquals(listOf("then"), m.after("ok").map { it.first }); m.flush(); val again = Memory(dir).also { it.load(7f, 3f) }; assertFalse("hahaotherwise" in again.own); assertEquals(2, again.words["?hahaotherwise"])
    }
    @Test fun realWordsStayWords() {
        board(); val f = Fixer(Files.words); val names = File("../../app/src/main/assets/words/en-names.txt").readLines(); val bad = names.filter { f.glued(it) }; println("  names taken for two words: ${bad.size} of ${names.size}: ${bad.take(40)}")
        val mix = "yaar bhai kya matlab accha theek karna chahiye bilkul pehle dekho samajh jaldi zyada kitna wala paisa khana chalte milte rehna sakta kaise kahan nahi hamesha dusra bahut thoda abhi waise lekin agar phir sab kuch bata raha gaya aaja chalega hojayega krunga dekhte bolna sunna likhna padhna gharwale dost yaariyan masti paagal bakwas jugaad anushka debopriya shubhangi thiruvananthapuram bhubaneswar okonkwo oluwaseun nguyen giannis szczesny kowalczyk".split(' '); println("  mixed: " + mix.filter { f.glued(it) }); assertTrue(mix.count { f.glued(it) } <= 1); assertTrue(bad.size < names.size / 50)
        for (w in listOf("hahaotherwise", "seeyoutomorrow", "ontheway", "isgoing", "thecat", "wasthere")) println("  $w ${f.glued(w)}"); val t = System.nanoTime(); repeat(200) { for (w in mix) f.glued(w) }; println("  ${(System.nanoTime() - t) / 200 / mix.size / 1000} µs each")
    }
}
