package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Spaces the thumb missed: how many are found, and how many good words are cut apart by mistake. */
class SpacesTest {
    private fun bytes(l: String) = javaClass.classLoader!!.getResourceAsStream("words/$l.bin")?.readBytes()
    private fun lines(n: String) = javaClass.classLoader!!.getResourceAsStream("texts/$n.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }
    @Before fun load() { Langs.load(javaClass.classLoader!!.getResourceAsStream("langs.txt")!!.bufferedReader().readText()) }
    private val W = Regex("[\\p{L}\\p{M}'’]+")
    /** What the keyboard would write for [w], as in Writer. */
    private fun out(f: Fixer, w: String, lv: Fixer.Level, bar: Double): String { val x = f.look(w, null, lv); return f.spaced(w, x, bar) ?: x?.takeIf { it.enough(lv) }?.text ?: w }
    @Test fun missedOnes() {
        val f = Fixer(Words(::bytes).also { it.load(listOf("en")) }); val r = java.util.Random(4)
        val pairs = (lines("english") + (0 until 60).map { RaceText.make(RaceText.Want(false, false, false, false, listOf("easy", "normal", "hard")[it % 3], "long"), r = kotlin.random.Random(it)) }).flatMap { l -> l.split(Regex("[^\\p{L}'’ ]+")).flatMap { p -> p.trim().split(' ').filter { it.isNotEmpty() }.zipWithNext() } }.distinct().filter { (it.first + it.second).length > 3 }
        for ((bar, most, least) in listOf(Triple(5.0, 0.04, 0.75), Triple(3.0, 0.03, 0.86), Triple(1.0, 0.03, 0.9))) for (lv in listOf(Fixer.Level.GENTLE, Fixer.Level.FULL)) {
            var ok = 0; val bad = ArrayList<String>(); for ((a, b) in pairs) { val o = out(f, a + b, lv, bar); if (o.equals("$a $b", true)) ok++ else if (o != a + b) bad += "$a+$b>$o" }
            println("  $lv, bar $bar: ${ok * 1000 / pairs.size / 10.0}% of ${pairs.size} mended, ${bad.size} made worse ${bad.take(20)}"); assertTrue("$ok of ${pairs.size}", ok > pairs.size * least); assertTrue("$bad", bad.size < pairs.size * most)
        }
        for (l in lines("slips")) { val (a, b) = l.split('\t'); val x = f.look(a, null, Fixer.Level.GENTLE); val was = x?.takeIf { it.enough(Fixer.Level.GENTLE) }?.text ?: a; if (was == b) assertEquals("a slip of $b", b, out(f, a, Fixer.Level.GENTLE, 3.0)) }
    }
    @Test fun goodWordsStayWhole() {
        val f = Fixer(Words(::bytes).also { it.load(listOf("en")) })
        for (n in listOf("english", "hinglish", "spanish", "french", "indonesian", "bangla")) { val w = lines(n).flatMap { W.findAll(it).map { it.value } }.distinct().filter { it.length > 2 }; val c = w.filter { f.spaced(it, null, 3.0) != null }; println("  $n, ${w.size} words: $c"); assertTrue("$n $c", c.size <= w.size * 0.01) }
        // Longer lists, where this machine has them: words people write in seven languages, all typed with English alone, and names from all over.
        for (n in listOf("freq", "l_es", "l_fr", "l_de", "l_id", "l_it", "l_pt", "l_nl", "l_tr", "names")) { val x = File("/tmp/wl/$n.txt").takeIf { it.exists() }?.readLines()?.map { it.split('\t').let { p -> p[0] to (p.getOrNull(1)?.toDouble() ?: 1.0) } } ?: continue; val sum = x.sumOf { it.second }
            for (bar in listOf(1.0, 3.0, 5.0)) { val c = x.filter { f.spaced(it.first, null, bar) != null }; println("  $n, bar $bar: ${c.size} of ${x.size} words, ${"%.2f".format(c.sumOf { it.second } / sum * 1000)} in 1,000 as people write, ${c.sortedByDescending { it.second }.take(14).map { f.spaced(it.first, null, bar) }}") } }
    }
}
