package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.Race
import com.urujlabs.thumbolt.core.RaceText
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** The rules of the speed test, away from any screen. */
class RaceTest {
    private fun run(line: String, typed: String, last: Boolean = true): Race { val r = Race(line); for (i in 1..typed.length) r.look(typed.take(i)); return r }
    private fun why(line: String, typed: String) = run(line, typed).slips().map { "${it.want}|${it.got}|${it.why}" }
    private val L = "She keeps a jar of odd buttons on the shelf."

    @Test fun rightIsRight() { val r = run(L, L); assertTrue(r.over()); assertEquals(100f, r.accuracy, 0f); assertEquals(emptyList<String>(), r.slips().map { it.want }); assertEquals("", r.now()); assertEquals(L.length, r.right); assertEquals((L.length - 1) * 12000f / 6000, r.speed(6000), 0.01f) }
    @Test fun everyMistakeIsNamed() {
        assertEquals(listOf("shelf.|shelf|full stop left out"), why(L, L.dropLast(1))); assertEquals(listOf("She|she|capital left out"), why(L, L.replace("She", "she"))); assertEquals(listOf("jar|Jar|capital where none belongs"), why(L, L.replace("jar", "Jar")))
        assertEquals(listOf("jar of|jarof|space left out"), why(L, L.replace("jar of", "jarof"))); assertEquals(listOf("jar|jqr|q in place of a"), why(L, L.replace("jar", "jqr"))); assertEquals(listOf("keeps|kepes|e and p swapped"), why(L, L.replace("keeps", "kepes")))
        assertEquals(listOf("buttons|butttons|one t too many"), why(L, L.replace("buttons", "butttons"))); assertEquals(listOf("buttons|butons|t left out"), why(L, L.replace("buttons", "butons"))); assertEquals(listOf("shelf.|shelf,|comma in place of full stop"), why(L, L.replace("shelf.", "shelf,")))
        assertEquals(listOf("odd||left out"), why(L, L.replace("odd ", ""))); assertEquals(1, why(L, L.replace("jar of", "jar  of")).size); assertTrue(why(L, L.replace("jar of", "jar  of"))[0].endsWith("one space too many")); assertTrue(why(L, L.replace("buttons", "but tons"))[0].endsWith("a space inside it"))
        assertEquals(listOf("Hello,|Hello|comma left out"), why("Hello, you", "Hello you")); assertEquals(listOf("don't|dont|apostrophe left out"), why("I don't know", "I dont know"))
    }
    /** One slip marks one place. Nothing behind it turns red. */
    @Test fun oneSlipStaysOne() {
        for ((bad, n) in listOf(L.replace("jar of", "jarof") to 1, L.replace("keeps", "keps") to 1, L.replace("She", "Shee") to 0, L.replace("odd", "ood") to 1)) { val r = run(L, bad); assertEquals(bad, n, r.marks.count { it != Race.Mark.RIGHT }); assertTrue(bad, r.slips().size == 1) }
        val g = Random(7); var most = 0; repeat(400) { val i = g.nextInt(1, L.length - 1); val t = when (g.nextInt(3)) { 0 -> L.removeRange(i, i + 1); 1 -> L.substring(0, i) + "x" + L.substring(i); else -> L.substring(0, i) + "x" + L.substring(i + 1) }; val s = run(L, t).slips(); most = maxOf(most, s.size); assertTrue("$t: ${s.map { it.want + "/" + it.got }}", s.size == 1) }
    }
    @Test fun saysWhatIsWrongNow() {
        fun now(t: String) = run(L, t).now()
        assertEquals("q in place of a", now("She keeps a jq")); assertEquals("Capital S here", now("she")); assertEquals("Space missing after jar", now("She keeps a jarof")); assertEquals("", now("She keeps a ja")); assertEquals("One space too many", now("She keeps a  jar"))
        assertEquals("Full stop still to come", run(L, L.dropLast(1)).left()); assertTrue(now("She keepsa").contains("space") || now("She keepsa").contains("Space")); println("  " + listOf("She keepsa", "Shr", "She keeps a jar oof", "She keeps a jar f ").map { now(it) })
    }
    @Test fun itAlwaysEnds() {
        val r = run(L, L.dropLast(1)); assertFalse("the full stop may still come", r.over()); assertTrue(r.nearEnd); assertTrue("a space ends it", r.closes(L.dropLast(1) + " ")); assertTrue(r.closes(L.dropLast(1) + "\n")); assertEquals(1, r.slips().size)
        val w = run(L, L.replace("shelf.", "shekf.")); assertFalse("there is still time to mend it", w.over()); assertTrue(w.closes(L.replace("shelf.", "shekf.") + " ")); assertTrue(run(L, L.replace("jar", "jqr")).over()); assertFalse(run(L, "She keeps a").closes("She keeps a "))
        assertTrue("typing on and on ends as well", run(L, L.replace("shelf.", "shxlf.") + " and so on and on and on").over())
    }
    @Test fun mendedCountsInAccuracyOnly() {
        val r = Race(L); for (t in listOf("S", "Sh", "Shr", "Sh", "She", "She ", "She k", "She ke", "She kee", "She keep", "She keeps", "She keeps ")) r.look(t)
        assertEquals(1, r.deleted); assertEquals(11, r.presses); assertEquals(10, r.hits); assertEquals(listOf("She"), r.mended()); assertEquals("", r.now())
        // A whole word at once, from swiping or a suggestion.
        val s = Race("we went home"); s.look("we "); s.look("we went"); s.look("we went "); s.look("we went home"); assertTrue(s.over()); assertEquals(100f, s.accuracy, 0f); assertEquals(0, s.deleted)
        // A fix put in by the keyboard.
        val f = Race("this is it"); for (t in listOf("t", "th", "thi", "thid", "this ", "this i", "this is", "this is ", "this is i", "this is it")) f.look(t); assertTrue(f.over()); assertTrue(f.slips().isEmpty()); println("  fixed by itself: ${f.presses} ${f.hits} ${f.deleted} ${f.mended()}")
    }
    @Test fun onlyWhatWasAskedFor() {
        val g = Random(3); var seen = 0
        for (words in listOf(false, true)) for (level in listOf("easy", "normal", "hard")) for (len in listOf("short", "medium", "long")) for (m in listOf(false, true)) for (c in listOf(false, true)) for (d in listOf(false, true)) repeat(12) {
            val x = RaceText.make(RaceText.Want(words, m, c, d, level, len), r = g); val at = "$words $level $len marks $m caps $c digits $d: $x"; seen++
            assertEquals(at, x.trim(), x); assertFalse(at, "  " in x); if (!m) assertTrue(at, x.all { it.isLetterOrDigit() || it == ' ' }) else assertTrue(at, x.last() in ".?!\""); if (!c) assertTrue(at, x.none { it.isUpperCase() }) else assertTrue(at, x.any { it.isUpperCase() }); assertEquals(at, d, x.any { it.isDigit() })
            val n = x.count { it == ' ' } + 1; assertTrue(at, n in when (len) { "short" -> 5..22; "medium" -> 22..48; else -> 46..76 }); assertTrue(at, x.all { it.code < 128 }); val r = run(x, x); assertTrue(at, r.over() && r.slips().isEmpty())
        }
        println("  $seen texts"); for (len in listOf("short", "medium")) println("  " + RaceText.make(RaceText.Want(true, true, true, true, "normal", len))); println("  " + RaceText.make(RaceText.Want(false, false, false, true, "hard", "medium")))
        assertEquals("spelled for every keyboard", 10, RaceText.make(RaceText.Want(true, false, false, false, "easy", "short", "xx"), listOf("घर", "पानी", "दिन")).split(' ').size)
    }
    /** Someone fast and sloppy: every key costs next to nothing, and what is found at the end is close to what was done. */
    @Test fun fastAndSloppy() {
        val g = Random(11); var slow = 0L; var keys = 0; var made = 0; var found = 0
        repeat(60) { val x = RaceText.make(RaceText.Want(false, true, true, true, "normal", "long"), r = g); val b = StringBuilder(); var n = 0; var i = 0; while (i < x.length) { if (g.nextInt(40) == 0 && i > 0 && i < x.length - 2) { n++; when (g.nextInt(4)) { 0 -> {}; 1 -> { b.append('z'); b.append(x[i]) }; 2 -> b.append('z'); else -> { b.append(x[i + 1]); b.append(x[i]); i++ } } } else b.append(x[i]); i++ }
            val r = Race(x); for (k in 1..b.length) { val t = System.nanoTime(); r.look(b.substring(0, k)); r.now(); slow = maxOf(slow, if (it > 20) System.nanoTime() - t else 0); keys++ }; made += n; found += r.slips().size; assertTrue(b.toString(), r.slips().size <= n * 2) }
        println("  $keys keys, slowest ${slow / 1000} µs, $made slips made, $found words found"); assertTrue(found in made * 7 / 10..made * 13 / 10)
    }
}
