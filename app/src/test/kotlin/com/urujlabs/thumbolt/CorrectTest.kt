package com.urujlabs.thumbolt

import com.urujlabs.thumbolt.core.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.Random

/** Measures correction: how many slips it repairs, and how often it changes a word that was right. */
class CorrectTest {
    private fun bytes(n: String) = javaClass.classLoader!!.getResourceAsStream("words/$n.bin")?.readBytes()
    private fun lines(n: String) = javaClass.classLoader!!.getResourceAsStream("texts/$n.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }
    @Before fun load() { Langs.load(javaClass.classLoader!!.getResourceAsStream("langs.txt")!!.bufferedReader().readText()) }
    private var last: Words? = null
    private fun fixer(vararg l: String) = Fixer(Words(::bytes).also { it.load(l.toList()); last = it })
    /** The star in the results: after this person has used these words a few times. */
    private fun words2(f: Fixer, o: Map<String, Int>) { last!!.mine = Words.list(o) }
    private val W = Regex("[\\p{L}\\p{M}'’]+")

    /** Goes through texts word by word as if typed cleanly and returns every change made to them. */
    private fun harm(f: Fixer, text: List<String>, level: Fixer.Level, hits: (String) -> List<Hit>? = { null }): Pair<Int, List<String>> {
        var n = 0; val bad = ArrayList<String>()
        for (l in text) { var start = true; for (m in W.findAll(l)) { val w = m.value; n++; val x = f.fix(w, hits(w), level, start); if (x != null) bad += "$w>${x.text}"; f.met(w); start = false } }
        return n to bad
    }

    /** Only words people would really mean, never a rare one just to fill the line. */
    @Test fun endings() {
        val f = fixer("en"); val o = LinkedHashMap<String, List<String>>()
        for (w in "tomo pizza hel hello birt th wh tog defin becau the sch exp mee how Mond gonn awe lol thank restau exa prob beau congr teh becua birth wrok adn thnk definat tomm".split(" ")) o[w] = f.suggest(w, null, 3)
        println("ENDINGS $o"); assertEquals(listOf("tomorrow"), o["tomo"]); assertTrue("$o", "pizzagate" !in o["pizza"]!! && "definitely" in o["defin"]!! && "because" in o["becau"]!! && o["th"]!!.size == 3 && o["Mond"]!![0] == "Monday" && o["birt"]!![0].startsWith("birth") && o["teh"]!![0] == "the" && "definatly" !in o["definat"]!!)
        f.own = mapOf("tomoko" to 5); assertTrue("tomoko" in f.suggest("tomo", null, 3) || last!!.mine == null)
    }
    @Test fun missingSpaces() {
        val f = fixer("en"); val good = mapOf("howareyou" to "how are you", "ontheway" to "on the way", "seeyoutomorrow" to "see you tomorrow", "iwillbethere" to "I will be there", "thankyousomuch" to "thank you so much", "goodmorning" to "good morning", "illbeback" to null, "letsgo" to null, "whatisthis" to "what is this", "talktoyoulater" to "talk to you later", "ofthe" to "of the", "inthe" to "in the", "whereareyounow" to "where are you now", "idontknowwhattodo" to "I don't know what to do", "imontheway" to "I'm on the way", "without" to null, "into" to null, "nobody" to null, "today" to null, "cannot" to null, "whenever" to null, "happybirthday" to "happy birthday")
        for (x in listOf("i", "don't", "know", "what", "to", "do", "i'm", "on", "the", "way", "dont", "im")) print(" $x ${last!!.lists.first().second.freqOf(x)}"); println()
        var bad = 0; for ((a, b) in good) { val t0 = System.nanoTime(); val x = f.split(a); println("  $a -> $x  ${(System.nanoTime() - t0) / 1000} µs"); if (b != null && x != b) bad++ }
        
        for (n in listOf("english", "hinglish", "spanish", "german", "french")) for (g in listOf(listOf("en"), listOf("en", "hi"))) { val h = fixer(*g.toTypedArray()); val w = lines(n).flatMap { it.split(Regex("[^\\p{L}\\p{M}'’]+")) }.filter { it.length > 1 }.distinct(); val x = w.mapNotNull { a -> h.split(a)?.let { "$a>$it" } }; println("  $n with $g: ${x.size} of ${w.size} right words would be offered in pieces $x"); assertTrue("$x", x.size <= w.size * 0.03) }
        assertTrue("$bad of ${good.size}", bad == 0); val names = "Riya Chennai Meenakshi Workday whatsapp instagram zomato swiggy flipkart paytm youtube netflix hyderabad bengaluru chatgpt ganesh priyanka abhishek subhash motorola redmi lakshmi arjun krishna sreejith aniket debjit".split(' '); println("  names: " + names.mapNotNull { a -> f.split(a)?.let { "$a>$it" } })
    }
    @Test fun numbers() {
        for ((a, b) in mapOf("12*45=" to "540", "5+3=" to "8", "2.5x4=" to "10", "200+10%=" to "220", "(1+2)*3=" to "9", "10/4=" to "2.5", "1/3=" to "0.333333", "2^10=" to "1024", "1,200*2=" to "2400", "5/0=" to null, "a=" to null, "5=" to null, "=" to null, "5+=" to null, "-5+3=" to "-2")) assertEquals(a, b, Numbers.sum(a))
        assertEquals("100", Numbers.at("I give it 100")); assertEquals("", Numbers.at("v100")); assertEquals("1st", Numbers.at("he came 1st")); assertEquals("", Numbers.at("hello")); assertEquals("12*45=", Numbers.at("so 12*45="))
        assertEquals(listOf("💯"), Numbers.emoji("100")); assertEquals(listOf("🕢"), Numbers.emoji("7:30")); assertEquals(listOf("🎄"), Numbers.emoji("25/12")); assertEquals(listOf("🎄"), Numbers.emoji("12/25")); assertEquals(listOf("🕖"), Numbers.emoji("7pm")); assertEquals(listOf("🎉"), Numbers.emoji("2027", 2026)); assertEquals(emptyList<String>(), Numbers.emoji("437")); assertEquals(emptyList<String>(), Numbers.emoji("9876543210"))
        assertEquals(listOf("7:30 PM", "7:30 AM"), Numbers.times("7:30", 15, true)); assertEquals(listOf("7:30 AM", "7:30 PM"), Numbers.times("7:30", 5, true)); assertEquals(listOf("7:30 AM", "7:30 PM"), Numbers.times("7:30", 21, true)); assertEquals(emptyList<String>(), Numbers.times("17:30", 5, true))
    }
    @Test fun rightWordsStay() {
        for (lv in listOf(Fixer.Level.GENTLE, Fixer.Level.FULL)) for ((name, langs) in listOf("english" to "en", "hinglish" to "en", "spanish" to "es", "german" to "de", "french" to "fr", "indonesian" to "en", "bangla" to "en", "russian" to "ru", "hindi" to "hi", "arabic" to "ar")) {
            val f = fixer(langs); val (n, bad) = harm(f, lines(name), lv); println("  $lv, $name typed with only $langs chosen: ${bad.size} of $n right words changed (${"%.2f".format(100.0 * bad.size / n)}%) ${bad.take(30)}")
        }
    }

    @Test fun realSlips() {
        for (lv in listOf(Fixer.Level.GENTLE, Fixer.Level.FULL)) { val f = fixer("en"); var ok = 0; var wrong = 0; val miss = ArrayList<String>(); val l = lines("slips")
            for (x in l) { val (a, b) = x.split('\t'); val g = f.fix(a, null, lv)?.text; if (g == b) ok++ else { if (g != null) wrong++; miss += "$a>${g ?: "-"} ($b)" } }
            println("  $lv, slips people really made: $ok of ${l.size} repaired, $wrong turned into something else; $miss")
            var a = 0; var b = 0; val o = ArrayList<String>(); val c = lines("misspellings"); for (x in c) { val (t, m) = x.split('\t'); val g = f.fix(t, null, lv)?.text; if (g == m) a++ else if (g != null) { b++; o += "$t>$g ($m)" } else o += "$t>- ($m)" }; println("  $lv, common misspellings: ${100 * a / c.size}% repaired, ${100 * b / c.size}% turned into something else; ${o.take(40)}") }
    }

    /** The same made-up thumbs as in TypingTest, aiming at each letter and sometimes missing. */
    @Test fun thumbSlips() {
        for (lv in listOf(Fixer.Level.GENTLE, Fixer.Level.FULL)) for ((name, lang) in listOf("english" to "en", "hinglish" to "en", "hinglish*" to "en", "spanish" to "es", "german" to "de")) {
            val used = name.endsWith("*"); val text = lines(name.trimEnd('*')); var words = 0; var slipped = 0; var fixed = 0; var other = 0; var harmed = 0; val show = ArrayList<String>(); val sh = ArrayList<String>(); var ns = 0L
            for (p in 0 until 3) { val g = TypingTest.Rig(lang); val f = fixer(lang); val r = Random(p + 40L); val bx = r.nextGaussian().toFloat() * 0.08f; val by = r.nextGaussian().toFloat() * 0.08f; g.model.smartEdges = true
                if (used) { val o = HashMap<String, Int>(); for (z in text) for (m in W.findAll(z)) o[m.value.lowercase()] = (o[m.value.lowercase()] ?: 0) + 4; f.own = o; words2(f, o) }
                for (line in text) for (m in W.findAll(line)) { val w = m.value.lowercase(); if (w.length < 2 || w.any { c -> g.pipe.board.keys.none { it.isChar && it.text == c.toString() } }) continue
                    val hits = ArrayList<Hit>(); val got = StringBuilder(); for (c in w) { val k = g.key(c); val x = k.cx + (bx + r.nextGaussian().toFloat() * 0.27f) * g.pipe.board.unit; val y = k.cy + (by + r.nextGaussian().toFloat() * 0.21f) * k.h; val h = if (x < 540) 0 else 1; val d = g.model.decode(g.pipe.board, x, y, h, "") ?: k; if (!d.isChar) { if (d.act == Act.SPACE) got.append(' '); continue }; got.append(d.text); hits += g.model.read(g.pipe.board, d, x, y, h) }
                    val t = got.toString(); if (' ' in t) continue; words++; val at = System.nanoTime(); val x = f.fix(t, hits, lv)?.text?.lowercase(); ns += System.nanoTime() - at; f.met(x ?: t)
                    if (t != w) { slipped++; if (x == w) fixed++ else { if (x != null) other++; if (show.size < 25) show += "$t>${x ?: "-"} ($w)" } } else if (x != null && x.replace("'", "") != w) { harmed++; if (sh.size < 30) sh += "$w>$x" } } }
            println("  $lv, $name: $words words, $slipped slipped, ${100 * fixed / maxOf(1, slipped)}% repaired, ${100 * other / maxOf(1, slipped)}% became another word, $harmed right words changed (${"%.2f".format(100.0 * harmed / (words - slipped))}%), ${ns / words / 1000} us a word\n      $show\n      changed: $sh") }
    }
    @Test fun neverSlow() {
        val f = fixer("en"); var most = 0; var word = ""; val st = ArrayList<Int>(); val all = lines("misspellings").map { it.split('\t')[0] } + lines("english").flatMap { it.split(' ') } + listOf("internationalisationz", "qwertyuiopasdfghjklzx", "aeiouaeiouaeiou", "supercalifragilistic", "ggggggggg")
        for (w in all) { f.look(w, null, Fixer.Level.FULL); st += f.steps; if (f.steps > most) { most = f.steps; word = w } }; st.sort(); println("  longest search: $most steps for $word; middle ${st[st.size / 2]}, 95 of 100 under ${st[st.size * 95 / 100]}"); assertTrue(most <= Fixer.MOST + 500)
    }
}
