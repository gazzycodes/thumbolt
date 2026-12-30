package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files as F

/** What is kept, what never is, and that nobody can read it without the person. */
class HistoryTest {
    private class Box(var open: Boolean = true, var gone: Boolean = false) : Lock { override val guarded = true; override fun close(key: ByteArray) = ByteArray(key.size) { (key[it].toInt() xor 0x5A).toByte() }; override fun open(x: ByteArray): ByteArray { if (gone) throw Lost(); if (!open) throw Shut(); return close(x) } }
    private var now = 1_700_000_000_000L
    private fun dir() = F.createTempDirectory("h").toFile()

    @Test fun keptAndLocked() {
        val d = dir(); val box = Box(); val h = History(d, box) { now }; h.add(Entry(1, "com.a", "meet me at the old bridge", now, 0)); h.add(Entry(2, "com.b", "second", now + 5, 0)); h.add(Entry(1, "com.a", "meet me at the old bridge at nine", now + 9, 1)); h.settle()
        val l = h.read(); assertEquals(listOf(1L, 2L), l.map { it.id }); assertEquals("meet me at the old bridge at nine", l[0].text); assertEquals(1, l[0].state)
        assertFalse("nothing readable on disk", d.listFiles()!!.any { "bridge" in it.readBytes().toString(Charsets.ISO_8859_1) || "com.a" in it.readBytes().toString(Charsets.ISO_8859_1) })
        val g = History(d, box) { now }; g.add(Entry(3, "com.a", "after a restart 😂 नमस्ते", now + 20, 1)); assertEquals(listOf("after a restart 😂 नमस्ते", "meet me at the old bridge at nine", "second"), g.read().map { it.text })
        box.open = false; try { g.read(); fail() } catch (_: Shut) { }; g.add(Entry(4, "com.a", "written while locked", now + 30, 0)); g.settle(); box.open = true; assertEquals("written while locked", g.read()[0].text)
        val left = g.read().filter { it.app != "com.a" }; g.keep(left); assertEquals(listOf("second"), g.read().map { it.text }); assertEquals(1, d.listFiles()!!.size)
        // Something is typed while the page is open and an entry is being deleted.
        g.add(Entry(2, "com.b", "second, grown", now + 60, 1)); g.add(Entry(5, "com.c", "typed meanwhile", now + 61, 0)); g.keep(left); assertEquals(listOf("typed meanwhile", "second, grown"), g.read().map { it.text }); g.keep(g.read().filter { it.id == 2L }); assertEquals(listOf("second, grown"), g.read().map { it.text })
        val f = d.listFiles()!![0]; f.writeBytes(f.readBytes().dropLast(7).toByteArray()); g.read(); box.gone = true; try { if (g.any) { g.add(Entry(9, "x", "abc def", now, 0)); g.read() }; fail() } catch (_: Lost) { }; box.gone = false; g.erase(); g.settle(); assertFalse(g.any)
    }
    /** The lock was taken off or replaced: what was tied to it is closed for good, and what came after it still opens. */
    @Test fun aNewLock() {
        var key = 0; var made = 0; val box = object : Lock { override val guarded = true; override fun holds() = made == key; override fun close(k: ByteArray): ByteArray { made = key; return byteArrayOf(key.toByte()) + k }; override fun open(x: ByteArray): ByteArray { if (x[0].toInt() != key) throw Lost(); return x.copyOfRange(1, x.size) } }
        val d = dir(); val h = History(d, box) { now }; h.add(Entry(1, "a", "before", now, 0)); h.settle(); assertEquals(1, h.read().size); assertFalse(h.older); key = 1; try { h.read(); fail() } catch (_: Lost) { }
        h.add(Entry(2, "a", "after", now + 5, 0)); h.settle(); key = 2; h.add(Entry(3, "a", "after", now + 6, 0)); assertEquals("the file still being written to is left too", listOf(3L), h.read().map { it.id }); assertTrue(h.older); h.keep(h.read()); assertEquals(listOf("after"), h.read().map { it.text }); assertFalse("the dead ones go when something is deleted", h.older)
    }
    @Test fun deletingMakesNothingYounger() { val d = dir(); val h = History(d, Box()) { now }; for (i in 0..5) { h.add(Entry(i + 1L, "a", "day $i", now, 0)); h.settle(); d.listFiles()!!.maxBy { it.name }.setLastModified(now); now += Memory.DAY + 5 }; h.keep(h.read().filter { it.id != 3L }); h.settle(); h.tidy(4); assertEquals(listOf("day 5", "day 4", "day 3"), h.read().map { it.text }) }
    @Test fun oldOnesGo() { val d = dir(); val h = History(d, Box()) { now }; h.add(Entry(1, "a", "old text", now, 0)); h.settle(); d.listFiles()!!.forEach { it.setLastModified(now) }; now += 10 * Memory.DAY; val g = History(d, Box()) { now }; g.tidy(30); g.settle(); assertEquals(1, d.listFiles()!!.size); now += 25 * Memory.DAY; g.tidy(30); g.settle(); assertEquals(0, d.listFiles()!!.size) }

    private fun pen(want: Int, f: Pen.() -> Unit): List<Entry> { val o = LinkedHashMap<Long, Entry>(); val p = Pen({ if (it.text.isEmpty()) o.remove(it.id) else o[it.id] = it }) { now++ }; p.want = want; p.f(); return o.values.toList() }
    @Test fun whatThePenKeeps() {
        fun Pen.type(t: String) { for (i in 3..t.length step 3) see(t.take(i)); see(t) }
        assertEquals(listOf("hello there" to 1), pen(2) { start("a", ""); type("hello there"); see("") }.map { it.text to it.state })
        assertEquals(listOf("hello there" to 0), pen(2) { start("a", ""); type("hello there"); leave() }.map { it.text to it.state })
        assertEquals("left, then it turned out to be sent", listOf("hello there" to 1), pen(2) { start("a", ""); type("hello there"); leave(); sent() }.map { it.text to it.state })
        assertEquals("deleted text stays findable", listOf("a long thought that goes away" to 2, "short one" to 1), pen(2) { start("a", ""); type("a long thought that goes away"); see("a long th"); see(""); }.let { it.map { e -> e.text to e.state }.take(1) } + pen(2) { start("a", ""); type("short one"); see("") }.map { it.text to it.state })
        assertEquals("taking back a letter is no deletion", listOf("hello there you" to 1), pen(2) { start("a", ""); type("hello there yuo"); see("hello there y"); see("hello there you"); see("") }.map { it.text to it.state })
        assertEquals("only unsent: a sent one leaves nothing", emptyList<String>(), pen(1) { start("a", ""); type("hello there ".repeat(30)); see("") }.map { it.text })
        assertEquals(listOf("hello there"), pen(1) { start("a", ""); type("hello there"); leave() }.map { it.text }); assertEquals(emptyList<String>(), pen(0) { start("a", ""); type("hello there"); leave() }.map { it.text })
        assertEquals("text that was already there is not mine", emptyList<String>(), pen(2) { start("a", "written long ago"); leave() }.map { it.text })
        assertEquals("two messages, two entries", 2, pen(2) { start("a", ""); type("first one"); see(""); type("second one"); see("") }.size)
    }
    @Test fun neverKept() {
        for (x in listOf("123456", "4821", "482 193", "4111 1111 1111 1111", "5500-0000-0000-0004", "378282246310005", "Tr0ub4dor&3", "xK9#mQ2v!pL", "sk-abcdef1234567890abcd", "gH7kLm92QpZr")) assertNull(x, Secrets.clean(x))
        fun c(a: String) = Secrets.clean(a)
        assertEquals("my card is ••• thanks", c("my card is 4111 1111 1111 1111 thanks")); assertEquals("your OTP is •••", c("your OTP is 482193")); assertEquals("••• is my code", c("482193 is my code")); assertEquals("the password is •••", c("the password is hunter22")); assertEquals("wifi password: ••• ok", c("wifi password: Blue$1House ok".replace("$1", "\$1")))
        for (x in listOf("call me at 98765 43210", "see you at 7:30", "flat 1204, tower 6", "in 2026 we go", "it costs 12,500", "pass me the salt", "order 4821 is late", "see https://a.b/Xy7?q=Zz9", "me@mail.com", "Haan bhai kal milte hain 5 baje", "IPL2026", "COVID19")) assertEquals(x, c(x))
    }
}
