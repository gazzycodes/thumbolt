package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random

/** What becomes of half-typed text, in every way it can go. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class KeeperTest {
    private var now = 1_000_000L; private val dir = File(System.getProperty("java.io.tmpdir"), "keeper" + System.nanoTime())
    private var m = fresh(); private val k = Keeper { m }.apply { on = true }
    private fun fresh() = Memory(dir) { now }.also { it.load(7f, 3f) }
    private fun type(t: String) { k.touched(); k.see(t, true) }
    private fun open() = m.drafts.filter { it.open }.map { it.text }
    /** The phone goes dark, and everything not on the disk is gone. */
    private fun crash() { m.flush(); m = fresh() }

    @Test fun safeWhileWriting() {
        k.start("chat", "1", ""); type("i will be there"); k.hold(); assertEquals("in the list while it is still being written", listOf("i will be there"), open()); crash(); assertEquals("and there after a sudden stop", listOf("i will be there"), open()); crash(); assertEquals("once, not twice", listOf("i will be there"), open())
        k.start("chat", "1", ""); type("a second one"); k.hold(); type("a second one goes on"); k.hold(); k.leave("a second one goes on to the end"); crash(); assertEquals(listOf("a second one goes on to the end", "i will be there"), open())
    }
    @Test fun twoChatsInOneBox() {
        k.start("chat", "1", ""); type("Hey how are you doing today"); k.leave("Hey how are you doing today"); k.start("chat", "1", ""); type("Hey how are you coming home"); k.leave("Hey how are you coming home"); assertEquals("alike at the start, both stay", 2, open().size)
        k.start("chat", "1", ""); type("Hey how are you coming home"); k.see("", false, true); assertEquals("sending one takes only that one", listOf("Hey how are you doing today"), open()); assertEquals(Memory.SENT, m.drafts.first { !it.open }.how)
        // The app swaps chats under the keyboard without a word.
        k.start("chat", "1", ""); type("something for the first chat"); k.see("lunch tomorrow?", false); assertTrue("the first chat's text is not lost", "something for the first chat" in open()); assertFalse("the second was not typed here", "lunch tomorrow?" in open()); type("lunch tomorrow? yes"); k.leave("lunch tomorrow? yes"); assertTrue(open().containsAll(listOf("something for the first chat", "lunch tomorrow? yes")))
    }
    @Test fun deletedAndSent() {
        k.start("notes", "1", ""); type("a long thought about the trip"); k.see("", true); assertTrue(open().isEmpty()); assertEquals(Memory.DELETED, m.drafts.single().how); assertNull("never offered", m.draftFor("notes", "1")); now += Memory.HOUR - 1; m.tidy(7f, 3f); assertEquals(1, m.drafts.size); now += 1; m.tidy(7f, 3f); assertEquals("an hour later it is gone", 0, m.drafts.size)
        type("short"); k.see("", true); type("ok then"); k.see("", false, true); assertEquals("short things leave nothing behind", 0, m.drafts.size)
        type("this whole line goes and another comes"); k.see("no", true); assertEquals("typing over a marked text", Memory.DELETED, m.drafts.single().how); k.leave("no thanks"); assertEquals(listOf("no thanks"), open())
        k.start("chat", "2", ""); type("gone at the last moment"); k.leave("gone at the last moment", Memory.MAYBE); assertTrue("nobody knows, so it stays", "gone at the last moment" in open()); assertNull("but it is not offered", m.draftFor("chat", "2")); now += 3 * Memory.HOUR; m.tidy(7f, 3f); assertTrue("gone at the last moment" in open())
    }
    @Test fun appsThatKeepItThemselves() {
        k.start("chat", "1", ""); type("half a thought"); val id = k.leave("half a thought"); val back = m.settled("chat", "1", "half a thought"); assertEquals(id, back); k.start("chat", "1", ""); k.see("half a thought", false); k.joined(back); type("half a thought, now whole"); k.leave("half a thought, now whole"); assertEquals("the same writing goes on", listOf("half a thought, now whole"), open())
        m.back = 0; assertNull("an empty box there is another chat", m.draftFor("chat", "1")); m.back = id; assertNotNull("but the first box after coming back has lost it", m.draftFor("chat", "1")); m.asked(m.drafts[0]); assertNull(m.draftFor("chat", "1"))
        k.start("chat", "1", ""); k.see("half a thought, now whole", false); k.joined(id); k.see("", false); assertEquals("not known yet, so it stays", 1, open().size); k.stayed(); assertTrue("sent without a letter typed", open().isEmpty())
    }
    @Test fun emptiedWhileClosing() {
        k.start("chat", "1", ""); type("a reply in a small window"); k.see("", false); k.leave(""); assertEquals("closed right after: it stays", listOf("a reply in a small window"), open())
        k.start("chat", "2", ""); type("this one was sent for real"); k.see("", false); type("n"); assertFalse("typing on means it was sent", "this one was sent for real" in open())
    }
    @Test fun offIsOff() {
        m.forgetAll(); k.start("chat", "1", ""); type("teh plan is ready ,i will definately recieve it on monday"); k.hold(); k.see("The plan is ready, I will definitely receive it on Monday", true); k.hold(); k.leave("The plan is ready, I will definitely receive it on Monday"); assertEquals("mended in one go: one writing", listOf("The plan is ready, I will definitely receive it on Monday"), m.drafts.map { it.text }); m.forgetAll()
        k.on = false; k.start("chat", "1", ""); type("nothing of this stays"); k.hold(); k.leave("nothing of this stays"); assertEquals(0, m.drafts.size); m.flush(); assertFalse(File(dir, "now.txt").let { it.exists() && "nothing" in it.readText() })
    }
    /** Thousands of made-up evenings of typing, sending, deleting, leaving and crashing. What was typed and neither sent nor deleted must always be there. */
    @Test fun nothingIsEverLost() {
        val r = Random(5); val w = "hey how are you kal milte hain see the river ok lunch at nine tomorrow".split(' '); var checked = 0; val log = ArrayList<String>()
        repeat(400) { n ->
            m.flush(); dir.deleteRecursively(); m = fresh(); val due = LinkedHashMap<String, String>(); repeat(12) {
                val app = "app" + r.nextInt(3); val f = "" + r.nextInt(2); k.start(app, f, ""); k.on = true; var t = ""; repeat(3 + r.nextInt(8)) { t = (t + " " + w[r.nextInt(w.size)]).trim(); k.touched(); if (r.nextInt(3) > 0) k.see(t, true); if (r.nextInt(4) == 0) k.hold(t); now += 700 }
                val end = r.nextInt(6); now += 5000
                log += "$app $f end $end: $t"; when (end) { 0 -> { k.see(t, true); k.see("", false, true); due.remove("$app$t") }; 1 -> { k.see(t, true); k.see("", true); due.remove("$app$t") }; 2 -> { k.hold(t); crash(); due["$app$t"] = t }; 3 -> { k.leave(t, Memory.MAYBE); due["$app$t"] = t }; else -> { k.leave(t); if (r.nextInt(3) == 0) crash(); due["$app$t"] = t } }
                for ((_, x) in due) { checked++; assertTrue("round $n: \"$x\" is missing from ${open()} after ${log.takeLast(12)}", open().any { it.startsWith(x) }) }
            }
        }; println("  $checked texts looked for, all there")
    }
}
