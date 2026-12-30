package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.*

/** Swipes drawn by a pretended thumb: it aims a little beside each letter, cuts its corners and trembles. */
class SwipeTest {
    companion object {
        fun bytes(n: String) = SwipeTest::class.java.classLoader!!.getResourceAsStream("words/$n.bin")?.readBytes() ?: SwipeTest::class.java.classLoader!!.getResourceAsStream("words/$n.txt")?.readBytes()
        fun draw(b: Board, w: String, r: Random, miss: Float, cut: Int = 5): List<FloatArray> {
            val u = b.unit; val h = b.rowHeight; val p = ArrayList<FloatArray>(); var was: Key? = null; val sx = r.nextGaussian().toFloat() * miss * 0.4f; val sy = r.nextGaussian().toFloat() * miss * 0.4f + 0.06f
            for (c in w) { val k = b.keys.firstOrNull { it.isChar && it.text == c.toString() } ?: b.keys.firstOrNull { it.isChar && c.toString() in it.alts } ?: b.keys.first { it.isChar && it.text.equals(java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD).take(1), true) }; if (k === was) continue; was = k; p += floatArrayOf(k.cx + (sx + r.nextGaussian().toFloat() * miss) * u, k.cy + (sy + r.nextGaussian().toFloat() * miss * 0.8f) * h) }
            // Slow near a letter, fast in between, a point every 8 ms.
            val q = ArrayList<FloatArray>(); for (i in 0 until p.size - 1) { val d = hypot(p[i + 1][0] - p[i][0], p[i + 1][1] - p[i][1]) / u; val n = (5 + d * 2.4f + r.nextFloat() * 4).toInt(); for (s in 0 until n) { val t = s / n.toFloat(); val f = t * t * (3 - 2 * t); q += floatArrayOf(p[i][0] + (p[i + 1][0] - p[i][0]) * f, p[i][1] + (p[i + 1][1] - p[i][1]) * f) } }; q += p.last()
            // Rounded corners.
            return q.indices.map { i -> var x = 0f; var y = 0f; var n = 0f; for (j in -cut..cut) { val z = min(min(i, q.size - 1 - i), abs(j)) * (if (j < 0) -1 else 1); val g = exp(-(j * j) / (cut * cut * 0.6f)); val a = q[(i + z).coerceIn(0, q.size - 1)]; x += a[0] * g; y += a[1] * g; n += g }; floatArrayOf(x / n + r.nextGaussian().toFloat() * u * 0.012f, y / n + r.nextGaussian().toFloat() * u * 0.012f) }
        }
        fun trail(s: Swiper, l: List<FloatArray>) = Trail().apply { for (p in l) add(s.toX(p[0]), s.toY(p[1])) }
        fun words(vararg l: String) = Words { bytes(it) }.apply { load(l.toList()) }
        /** Words the way people use them: common ones often. */
        fun pick(l: WordList, r: Random, n: Int, least: Int = 2): List<String> {
            val all = ArrayList<Pair<String, Double>>(); val b = StringBuilder(); fun go(k: Int) { for (c in l.from(k) until l.to(k)) { b.append(l.letter(c)); val f = l.freq(c); if (f > 105 && b.length >= least && b.all { it.isLetter() } && b.toString().zipWithNext().any { (x, y) -> x != y }) all += b.toString() to 10.0.pow(f / 30.0 - 9); go(c); b.setLength(b.length - 1) } }; go(0)
            val sum = all.sumOf { it.second }; val run = DoubleArray(all.size); var s = 0.0; for (i in all.indices) { s += all[i].second; run[i] = s }; return List(n) { val x = r.nextDouble() * sum; val i = run.binarySearch(x).let { if (it < 0) -it - 1 else it }.coerceIn(0, all.size - 1); all[i].first }
        }
        fun board(code: String = "en", w: Float = 1080f, h: Float = 145f) = BoardMaker.make(Langs.get(code), Layer.LETTERS, BoardShape(w, h))
    }
    @Test fun tune() {
        if (System.getenv("TUNE") == null) return; val wd = words("en"); val b = board(); val m = TouchModel(); val l = wd.lists.first().second; val r = Random(4); val s0 = Swiper(wd); s0.board(b, m)
        val sets = listOf(0.15f, 0.25f, 0.32f).map { miss -> (pick(l, r, 500) + pick(l, r, 9000, 4).distinct().take(500)).map { it to draw(b, it, r, miss, if (r.nextBoolean()) 5 else 8) } }
        fun score(): String { val res = sets.map { set -> val k = set.chunked(125).parallelStream().mapToInt { c -> val s = Swiper(wd); s.board(b, m); c.count { (w, d) -> s.read(trail(s, d)).firstOrNull()?.text == w } }.sum(); k / 10.0 }; return res.toString() + " " + "%.1f".format(res.average()) }
        val o = StringBuilder(); fun t(n: String, set: (Float) -> Unit, back: Float, l: List<Float>) { for (x in l) { set(x); val t0 = System.nanoTime(); o.append("$n $x: ${score()} ${(System.nanoTime() - t0) / 1_000_000} ms\n") }; set(back) }
        t("back", { Swiper.BACK = it }, Swiper.BACK, listOf(0f, 0.8f, 1.5f, 2.5f, 4f)); t("extra", { Swiper.EXTRA = it }, Swiper.EXTRA, listOf(0.3f, 0.5f, 0.7f)); t("stray", { Swiper.STRAY = it }, Swiper.STRAY, listOf(1.2f, 2.2f, 3.5f, 5f)); t("ends", { Swiper.ENDS = it }, Swiper.ENDS, listOf(1.6f, 2.6f, 4f)); t("corner", { Swiper.CORNER = it }, Swiper.CORNER, listOf(0.8f, 1.5f, 2.5f, 4f)); t("trust", { Swiper.TRUST = it }, Swiper.TRUST, listOf(0.3f, 0.5f, 0.7f, 0.9f)); t("down", { Swiper.DOWN = it }, Swiper.DOWN, listOf(1f, 1.6f, 2.4f)); t("room", { Swiper.ROOM = it }, Swiper.ROOM, listOf(1f, 2f))
        java.io.File("/tmp/tune.txt").writeText(o.toString())
    }
    @Test fun howWell() {
        var right = 1.0; val out = StringBuilder(); val wd = words("en"); val s = Swiper(wd); val b = board(); s.board(b, TouchModel()); val l = wd.lists.first().second; val r = Random(4)
        for (common in listOf(true, false)) for (miss in listOf(0.12f, 0.2f, 0.28f)) {
            val set = if (common) pick(l, r, 1500) else pick(l, r, 9000, 5).distinct().take(1200); var one = 0; var four = 0; var ns = 0L; var steps = 0L; val bad = ArrayList<String>()
            for (w in set) { val t = trail(s, draw(b, w, r, miss)); val t0 = System.nanoTime(); val g = s.read(t); ns += System.nanoTime() - t0; steps += s.steps; if (g.firstOrNull()?.text == w) one++ else if (bad.size < 14) bad += "$w>${g.take(3).joinToString("/") { it.text }}"; if (g.any { it.text == w }) four++ }
            if (common && miss < 0.25f) right = minOf(right, one / set.size.toDouble())
            out.append("${if (common) "as used" else "each word once"}, miss $miss: first ${one * 1000 / set.size / 10.0}%, in four ${four * 1000 / set.size / 10.0}%, ${ns / set.size / 1000} µs, ${steps / set.size} steps  $bad\n")
        }
        assertTrue(out.toString(), right > 0.9)
        println(out); java.io.File("/tmp/swipe.txt").writeText(out.toString())
    }
    /** Nothing in it knows a language, so it has to work in all that have a list. */
    @Test fun anyLanguage() {
        Langs.load(javaClass.classLoader!!.getResourceAsStream("langs.txt")!!.bufferedReader().readText()); val out = StringBuilder(); val low = ArrayList<String>()
        for (code in listOf("es", "de", "fr", "pt", "it", "ru", "tr", "pl", "ar", "hi", "bn", "id", "vi")) {
            val wd = words(code); val s = Swiper(wd); val b = board(code); s.board(b, TouchModel()); val r = Random(7); var one = 0; var four = 0; var n = 0; val bad = ArrayList<String>()
            for (w in pick(wd.lists.first().second, r, 500)) { val d = try { draw(b, w, r, 0.15f) } catch (_: NoSuchElementException) { continue }; if (d.size < 3) continue; n++; val g = s.read(trail(s, d)); if (g.firstOrNull()?.text == w) one++ else if (bad.size < 6) bad += "$w>${g.take(3).joinToString("/") { it.text }}"; if (g.any { it.text == w }) four++ }
            out.append("$code: $n words, first ${one * 100 / max(1, n)}%, in four ${four * 100 / max(1, n)}% $bad\n"); if (n < 100 || one * 100 / n < (if (code == "vi") 60 else 85)) low += code // Vietnamese writes many words with the same letters, set apart only by their tone.
        }
        // A person who mixes, with the English list and their own words.
        val mix = "haan yaar kal milte hain station ke paas kya tumne wo file bhej di boss ne phir se poocha main soch raha tha weekend pe kahin chalte koi baat nahi jab time mile bhai bahut mast hai".split(' ').filter { it.length > 2 }
        for (known in listOf(false, true)) { val wd = words("en"); if (known) wd.mine = Words.list(mix.associateWith { 4 }); val s = Swiper(wd); if (known) s.own = mix.associateWith { 4 }; s.board(board(), TouchModel()); val r = Random(7); var one = 0; var four = 0; val bad = ArrayList<String>(); repeat(10) { for (w in mix) { val g = s.read(trail(s, draw(board(), w, r, 0.15f)), other = if (known) 0.3f else 0.15f); if (g.firstOrNull()?.text == w) one++ else bad += w; if (g.any { it.text == w }) four++ } }
            out.append("mixed, own words ${if (known) "known" else "not yet known"}: first ${one * 10 / mix.size}%, in four ${four * 10 / mix.size}% ${bad.groupingBy { it }.eachCount().filter { it.value > 4 }.keys}\n") }
        java.io.File("/tmp/swipelang.txt").writeText(out.toString()); println(out); assertTrue("too low: $low\n$out", low.isEmpty())
    }
}
