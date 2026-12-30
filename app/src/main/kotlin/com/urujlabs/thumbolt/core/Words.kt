package com.urujlabs.thumbolt.core

import java.nio.ByteBuffer
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/** One language's words as a tree of letters, with how common each one is. See tools/data/words.py for the format. */
class WordList(bytes: ByteArray) {
    val size: Int; private val peak: ByteArray; private val lab: CharArray; private val kids: ByteArray; private val freq: ByteArray; private val first: IntArray
    init {
        val b = ByteBuffer.wrap(bytes); require(b.get() == 'W'.code.toByte() && b.get() == 'T'.code.toByte() && b.get() == '1'.code.toByte()); b.get()
        size = b.int; lab = CharArray(size); b.asCharBuffer().get(lab); b.position(b.position() + size * 2); kids = ByteArray(size).also { b.get(it) }; freq = ByteArray(size).also { b.get(it) }
        first = IntArray(size); var n = 1; for (i in 0 until size) { first[i] = n; n += kids[i].toInt() and 127 }
        peak = freq.clone(); for (i in size - 1 downTo 0) for (k in from(i) until to(i)) if (peak(k) > peak(i)) peak[i] = peak[k]
    }
    fun from(n: Int) = first[n]
    fun to(n: Int) = first[n] + (kids[n].toInt() and 127)
    fun letter(n: Int) = lab[n]
    /** 0 when no word ends here, else up to 255: 30 for every power of ten per billion words. */
    fun freq(n: Int) = freq[n].toInt() and 255
    /** The most common word anywhere below here, so whole branches can be skipped. */
    fun peak(n: Int) = peak[n].toInt() and 255
    /** Days, months, places: always written with a capital. */
    fun proper(n: Int) = kids[n] < 0
    fun child(n: Int, c: Char): Int { var a = from(n); var z = to(n) - 1; while (a <= z) { val m = (a + z) ushr 1; val x = lab[m]; if (x == c) return m; if (x < c) a = m + 1 else z = m - 1 }; return -1 }
    fun find(w: CharSequence): Int { var n = 0; for (c in w) { n = child(n, c); if (n < 0) return -1 }; return n }
    fun freqOf(w: CharSequence): Int { val n = find(w); return if (n < 0) 0 else freq(n) }
}

/** The word lists in use. Loaded off to the side, and only the ones this person's languages need. */
class Words(private val open: (String) -> ByteArray?) {
    @Volatile private var have: Map<String, WordList> = emptyMap(); @Volatile var world: WordList? = null; private set
    /** The words this person uses, as one more list: that is how slips get repaired in a language nobody made a list for. */
    @Volatile var mine: WordList? = null
    fun has(lang: String) = file(lang) != null
    /** English names of people and places that are never written small. */
    @Volatile var people: Set<String> = emptySet(); private set
    /** Must run away from the typing thread the first time. */
    fun load(langs: Collection<String>) {
        val want = langs.mapNotNull { file(it) }.distinct(); val now = have; if (now.keys == want.toSet() && (world != null || want.isEmpty())) return
        have = want.mapNotNull { f -> (now[f] ?: open(f)?.let { WordList(it) })?.let { f to it } }.toMap()
        people = if ("en" !in want) emptySet() else people.ifEmpty { open("en-names")?.decodeToString()?.lines()?.toHashSet() ?: emptySet() }
        if (world == null && want.isNotEmpty()) world = open("world")?.let { WordList(it) }
    }
    val lists: Collection<Pair<String, WordList>> get() = have.map { it.key to it.value }
    val ready get() = have.isNotEmpty()
    /** Loads what is missing without holding anyone up. */
    fun want(langs: Collection<String>) { val l = langs.toList(); loader.execute { try { val new = !ready; load(l); if (new && ready) warm() } catch (_: Throwable) { } } }
    /** The first look at a word is slow, because the phone has never run it before. So it is done here, off to the side, and not under someone's thumb. */
    private fun warm() { val f = Fixer(this); repeat(3) { for (w in listOf("thid", "becuase", "definately", "tommorow", "isbawesome", "wheather", "intresting", "kal", "hte", "receving")) { f.look(w, null, Fixer.Level.FULL); f.suggest(w.take(4), null, 3); f.met(w) } } }
    fun learn(own: Map<String, Int>) { val c = HashMap(own); c.values.removeAll { it < 2 }; loader.execute { mine = list(c) } }
    private val loader by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "words").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    /** For tests. */
    fun settle() { loader.submit { }.get() }
    companion object {
        /** Makes a list out of counted words. */
        fun list(w: Map<String, Int>): WordList? {
            class N { val k = java.util.TreeMap<Char, N>(); var f = 0 }
            val root = N(); val all = w.values.sum().coerceAtLeast(200).toDouble(); var any = false
            for ((t, c) in w) if (t.length in 2..24) { var n = root; for (x in t) n = n.k.getOrPut(x) { N() }; n.f = ((9 + Math.log10(0.4 * c / all)) * 30).toInt().coerceIn(1, 230); any = true }
            if (!any) return null; val o = java.io.ByteArrayOutputStream(); val d = java.io.DataOutputStream(o); val order = ArrayList<Pair<Char, N>>(); order += '\u0000' to root; var i = 0
            while (i < order.size) { for ((c, n) in order[i].second.k) order += c to n; i++ }
            d.writeBytes("WT1\u0000"); d.writeInt(order.size); for (x in order) d.writeChar(x.first.code); for (x in order) d.writeByte(x.second.k.size.coerceAtMost(127)); for (x in order) d.writeByte(x.second.f); return WordList(o.toByteArray())
        }
        val LISTS = "ar bg bn ca cs da de el en es fa fi fil fr he hi hu id is it lt lv mk ms nb nl pl pt ro ru sh sk sl sv ta tr uk ur vi".split(' ').toSet()
        private val ALSO = mapOf("no" to "nb", "nn" to "nb", "hr" to "sh", "bs" to "sh", "bs-Latn" to "sh", "sr-Latn" to "sh", "tl" to "fil", "ca-ES-valencia" to "ca", "el-polyton" to "el")
        fun file(lang: String): String? = lang.takeIf { it in LISTS } ?: ALSO[lang]
        /** Languages that build long words out of short ones: there a missing space can't be told from a real word. */
        val JOINING = setOf("de", "nl", "sv", "da", "nb", "fi", "is", "hu", "tr", "ta")
    }
}

/** Where one letter of a word was touched, and what that touch could have meant. Filled in by the board it was typed on. */
class Hit(val char: Char, val near: Map<Char, Float>, val space: Float)

/**
 * Decides whether a finished word was a slip, and what was meant.
 *
 * It weighs two stories: the person meant exactly what stands there, or they meant another word and their thumbs
 * slipped. The first story gets help from everything known about real words, in the chosen languages, in other
 * languages, and in this person's own past typing. The second depends on how close the touches were to the other
 * keys. A word is changed only when the second story is clearly better, so unknown words, names and any mix of
 * languages stay as they are.
 */
class Fixer(private val words: Words) {
    /** Words this person uses, with how often; words never to change; and words that always turn into another. */
    var own: Map<String, Int> = emptyMap(); var never: Set<String> = emptySet(); var always: Map<String, String> = emptyMap()

    class Fix(val typed: String, val text: String, val sure: Float, val others: List<String>, private val gentle: Boolean = false) {
        /** Is this sure enough to put in by itself? */
        fun enough(level: Level) = level != Level.OFF && sure >= (if (level == Level.FULL) 2.3f else 3.6f) * (if (gentle) 0.55f else 1f)
    }
    enum class Level { OFF, GENTLE, FULL }

    // How much of the recent text came from the chosen languages, from other known ones, and from nowhere known.
    var mixOther = 0.01f; var mixNew = 0.08f
    fun fresh() { mixOther = 0.01f; mixNew = 0.08f }

    private fun p(freq: Int) = if (freq == 0) 0.0 else Math.pow(10.0, freq / 30.0 - 9.0)
    private fun known(w: String): Double { var s = 0.0; for ((_, l) in words.lists) s = max(s, p(l.freqOf(w))); return s }
    fun isKnown(w: String, common: Double = 1e-7) = w.lowercase().let { known(it) >= common || (own[it] ?: 0) >= 2 || it in never }
    /** Always a capital in English: I, I'm, I'll. */
    fun isI(w: String) = w == "I" || w.length > 1 && w[0] == 'I' && (w[1] == '\'' || w[1] == '’')
    /** A word that is normally written small. Unknown words may be names, so they are not. */
    fun ordinary(w: String): Boolean = w.lowercase().let { !isProper(it) && it !in words.people && (known(it) > 0 || p(words.world?.freqOf(it) ?: 0) > 3e-6) }
    fun isProper(w: String) = words.lists.any { (_, l) -> l.find(w.lowercase()).let { it >= 0 && l.proper(it) } }

    /** Notes which kind of word just went by, so a stretch of another language makes it more careful. */
    fun met(word: String) {
        val w = word.lowercase(); if (w.length < 2) return
        val a = known(w) * (1 - mixOther - mixNew); val b = p(words.world?.freqOf(w) ?: 0) * mixOther; val c = unseen(w.length) * mixNew / 0.08; val s = a + b + c; if (s <= 0) return
        mixOther = (mixOther * 0.86f + 0.14f * (b / s).toFloat()).coerceIn(0.003f, 0.75f); mixNew = (mixNew * 0.9f + 0.1f * (c / s).toFloat()).coerceIn(0.03f, 0.5f)
    }
    private fun unseen(n: Int) = 6e-6 * exp(-1.25 * n)

    /** How likely it is that this exact word was meant. */
    private fun meant(w: String): Double {
        val o = own[w] ?: 0
        return known(w) * (1 - mixOther - mixNew) + p(words.world?.freqOf(w) ?: 0) * mixOther + (if (o > 1) 2e-5 * o else 0.0) + unseen(w.length) * mixNew / 0.08
    }

    /** How likely it is that someone writes this, as a logarithm. */
    fun chance(w: String) = ln(meant(w.lowercase())).toFloat()
    fun fix(typed: String, hits: List<Hit>?, level: Level, start: Boolean = false): Fix? = look(typed, hits, level, start)?.takeIf { it.enough(level) }

    /** A word of the person's own that always turns into another, or null. */
    fun rule(typed: String): String? = always[typed.lowercase()]?.let { like(typed, it) }

    /** The best guess at what was meant, even when it is not sure enough to use. Null when the word looks right. */
    fun look(typed: String, hits: List<Hit>?, level: Level, start: Boolean = false): Fix? {
        val low = typed.lowercase().replace('’', '\'')
        if (!words.ready || !fixable(typed) || low in never || (own[low] ?: 0) >= 3) return null
        val asIs = straight(low, hits) + ln(meant(low)); val need = if (level == Level.FULL) 2.3f else 3.6f
        val found = search(low, hits, level == Level.FULL, asIs + need * 0.5); val best = found.firstOrNull() ?: return null; var sure = (best.score - asIs).toFloat()
        // A capital in the middle of a sentence is probably a name.
        if (!start && typed[0].isUpperCase()) sure -= 4f
        val t = cased(typed, best.text, start); return if (t == typed) null else Fix(typed, t, sure, found.drop(1).map { cased(typed, it.text, start) }.filter { it != typed && it != t }.distinct().take(3), best.gentle)
    }

    /** A word that came without being typed letter by letter, with the capitals it should have. */
    fun dress(x: String, first: String, loud: Boolean): String = if (loud) x.uppercase() else cased(first, x, false)
    /** Letters and inner apostrophes only, not shouting, and short enough to be a word. */
    fun fixable(w: String): Boolean {
        if (w.length !in 2..24) return false; var up = 0
        for (c in w) { if (c.isUpperCase()) up++; val t = Character.getType(c); if (!c.isLetter() && t !in 6..8 && c != '\'' && c != '’' && c != '\u200c') return false }
        return up == 0 || up == 1 && w[0].isUpperCase() || up == 2 && w.length > 3 && w[1].isUpperCase()
    }
    private fun like(typed: String, t: String) = if (typed.length > 1 && typed.all { it.isUpperCase() }) t.uppercase() else if (typed[0].isUpperCase()) t.replaceFirstChar { it.uppercase() } else t
    private fun cased(typed: String, t: String, start: Boolean): String {
        val x = t.split(' ').joinToString(" ") { if (english && (it == "i" || it.startsWith("i'"))) "I" + it.drop(1) else if (isProper(it) || it in words.people) it.replaceFirstChar { c -> c.uppercase() } else it }
        return if (typed[0].isUpperCase()) x.replaceFirstChar { it.uppercase() } else x
    }
    private val english get() = words.lists.any { it.first == "en" }

    /** Capital I, days and months, and TWo capitals in a row. Never touches anything else. */
    fun capital(typed: String, names: Boolean = true, twice: Boolean = true): String? {
        val low = typed.lowercase(); if (low in never) return null
        if (names && english && (typed == "i" || typed.startsWith("i'") && known(low) > 1e-7)) return "I" + typed.drop(1)
        if (twice && typed.length > 3 && typed[0].isUpperCase() && typed[1].isUpperCase() && typed.drop(2).all { it.isLowerCase() } && known(low) > 1e-7) return typed[0] + low.drop(1)
        if (names && typed.length > 3 && typed == low && isProper(low) && known(low) * (1 - mixOther) > p(words.world?.freqOf(low) ?: 0) * mixOther) return low.replaceFirstChar { it.uppercase() }
        return null
    }

    // ---- looking for what was meant
    /** How far the last search went, for tests. */
    var steps = 0; private set
    private class Found(val text: String, val score: Double, val gentle: Boolean)
    private val sameCache = HashMap<Char, Char>()
    /** The plain letter under an accent. */
    private fun plain(c: Char): Char = if (c.code < 128) c else sameCache.getOrPut(c) { Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0] }
    private fun straight(low: String, hits: List<Hit>?): Double { var s = 0.0; for (i in low.indices) s += slip(low, hits, i, low[i]); return s }
    private fun slip(low: String, hits: List<Hit>?, i: Int, c: Char): Double {
        val t = low[i]; val h = hits?.getOrNull(i)?.takeIf { it.char == t }
        val g = h?.near?.get(c) ?: h?.near?.get(plain(c))
        if (c == t) return if (g != null) ln(max(g, 0.2f).toDouble()) else ln(0.95)
        val floor = if (plain(c) == plain(t)) 0.2 else if (h == null && near(t, c)) 0.007 else if (h != null && g != null) 0.004 else if (t in VOWELS && c in VOWELS) 0.0025 else 0.00003
        return ln(max(floor, (g ?: 0f).toDouble() * (if (plain(c) == c || g != null && h!!.near.containsKey(c)) 1.0 else 0.4)))
    }

    private fun search(low: String, hits: List<Hit>?, full: Boolean, least: Double): List<Found> {
        val out = HashMap<String, Found>(); val n = low.length; val lists = words.lists + (words.mine?.let { listOf("" to it) } ?: emptyList()); val share = ln(max(0.15, 1.0 - mixOther - mixNew)); var top = -1e9; var left = MOST
        val bottom = if (low[0] == 'a' && n < 3) -11.0 else if (n < 4) -11.5 else if (n < 7) -14.5 else -18.0
        for ((code, l) in lists) {
            val split = code.isNotEmpty() && lists.none { it.first in Words.JOINING }; val w = StringBuilder()
            fun go(node: Int, i: Int, lp: Double, edits: Int, half: Int, gentle: Boolean) {
                if (left-- <= 0) return
                val hope = lp + (l.peak(node) / 30.0 - 9.0) * LN10 + share
                if ((if (split && half == 0) max(hope, lp - 8.0) else hope) < max(top - 4.5, least)) return
                if (lp < bottom - (if (half > 0) 14.0 else 0.0) || lp - 2.0 < top - 9.0) return
                val f = l.freq(node)
                if (f > 0 && i == n && w.length - half > 0 && (half == 0 || w.length - half > 1 || w[w.length - 1] in "ai")) {
                    val s = lp + (f / 30.0 - 9.0) * LN10 + share; val t = w.toString()
                    if (t != low) { val was = out[t]; if (was == null || was.score < s) out[t] = Found(t, s, gentle); if (s > top) top = s }
                }
                // The letter that stands there first: a good answer found early cuts most of the rest away.
                val same = if (i < n) l.child(node, low[i]) else -1
                if (same >= 0) { w.append(low[i]); go(same, i + 1, lp + slip(low, hits, i, low[i]), edits, half, gentle); w.setLength(w.length - 1) }
                // A thumb that meant space and hit the row above it, or a space that never came.
                if (split && half == 0 && f > 105 && i in 1 until n) {
                    val here = lp + (f / 30.0 - 9.0) * LN10; val one = w.length == 1 && w[0] !in "aio"
                    val sp = hits?.getOrNull(i)?.space ?: if (low[i] in "vbn") 0.004f else if (low[i] in "cm") 0.0015f else 0f
                    if (!one) { w.append(' '); if (sp > 0f && i + 1 < n) go(0, i + 1, here + ln(sp.toDouble()) + JOIN, edits + 1, w.length, false); if (full && f > 140) go(0, i, here + ln(0.0008) + JOIN, edits + 1, w.length, false); w.setLength(w.length - 1) }
                }
                if (i < n && edits < 4) go(node, i + 1, lp + ln(if (i > 0 && low[i] == low[i - 1]) 0.02 else if (i > 0 && near(low[i], low[i - 1]) || i + 1 < n && near(low[i], low[i + 1])) 0.007 else 0.0012), edits + 1, half, false)
                for (k in l.from(node) until l.to(node)) {
                    val c = l.letter(k); w.append(c)
                    if (i < n) { val s = slip(low, hits, i, c); val hit = c == low[i]; if (!hit && edits < 4 && s > -10.5) go(k, i + 1, lp + s, if (hit) edits else edits + 1, half, gentle && (hit || plain(c) == low[i])) }
                    if (edits < 4 && (i > 0 || c == '\'')) go(k, i, lp + ln(if (c == '\'') 0.4 else if (i > 0 && c == low[i - 1]) 0.025 else if (c in VOWELS) 0.005 else 0.0035), edits + 1, half, gentle && c == '\'')
                    if (edits < 4 && i + 1 < n && c == low[i + 1] && c != low[i]) { val k2 = l.child(k, low[i]); if (k2 >= 0) { w.append(low[i]); go(k2, i + 2, lp + ln(if (i == 0) 0.004 else 0.008), edits + 1, half, false); w.setLength(w.length - 1) } }
                    w.setLength(w.length - 1)
                }
            }
            go(0, 0, 0.0, 0, 0, true)
        }
        steps = MOST - left; return out.values.sortedByDescending { it.score }.take(6)
    }

    /**
     * Words run together without their spaces: howareyou. Null when it is a word, or when nothing likely comes out.
     * Every way to cut it is weighed at once, so three or six words cost no more than two.
     */
    fun split(typed: String, sure: Double = 0.5): String? = if ((own[typed.lowercase()] ?: 0) >= 2) null else apart(typed, sure)?.text
    /** Several words, and how much more likely they are than one word nobody knows. */
    class Cut(val text: String, val gain: Double)
    fun cut(typed: String): Cut? = if ((own[typed.lowercase()] ?: 0) >= 2) null else apart(typed, 0.5)
    /** Two or more words that lost their space, and no word of its own in any language here. However often it was written. */
    fun glued(w: String) = w.length > 5 && known(w.lowercase()) == 0.0 && apart(w, 2.5, false) != null
    private fun apart(typed: String, sure: Double, self: Boolean = true): Cut? {
        val low = typed.lowercase().replace('’', '\''); val n = low.length; if (n !in 4..60 || !words.ready || low in never) return null; val whole = max(known(low), p(words.world?.freqOf(low) ?: 0) * 0.3)
        if (words.lists.any { it.first in Words.JOINING } || low.any { !it.isLetter() && it != '\'' && Character.getType(it) !in 6..8 }) return null
        val best = DoubleArray(n + 1) { -1e9 }; val from = IntArray(n + 1); best[0] = 0.0
        for (i in 0 until n) { if (best[i] < -1e8) continue; for (j in i + 1..minOf(n, i + 18)) {
            val w = low.substring(i, j); val o = if (self || w.length < n) own[w] ?: 0 else 0; val full = if (english) BARE[w] else null; val f = max(if (full != null) known(full) * 0.6 else known(w), if (o >= 3) 1e-5 * o else 0.0); val len = j - i
            if (f < (if (len == 1) 4e-3 else if (len == 2) 4e-4 else if (len == 3) 2e-5 else if (len == 4) 1.5e-6 else 1e-7) || len == 1 && w[0] !in "aio") continue
            val s = best[i] + ln(f) + (if (len < 3) -1.0 else 0.0) - (if (i > 0 && (from[i] > 0 || j < n) && known(low.substring(from[i], j)) > 4e-6) 3.0 else 0.0) - (if (i > 0 && j == n && (w in TAILS || len > 5 && w.endsWith("ness"))) (if (i - from[i] > 2 && known(low.substring(from[i], i)) > 4e-3) 0.0 else 5.0) else if (i > 1 && j == n && (w == "a" || w == "i")) (if (known(low.substring(from[i], i)) > (if (w == "i") 2e-5 else 2e-4)) 2.0 else 6.0) else if (i > 2 && j == n && w in SMALL && known(low.substring(from[i], i)) < 1e-4) 2.0 else if (i > 1 && j == n && w == "in" && known(low + "g") > 0.0) 6.0 else 0.0); if (s > best[j]) { best[j] = s; from[j] = i }
        } }
        if (best[n] < -1e8 || from[n] == 0) return null; if (low.endsWith("thin") && known(low + "g") > 0.0 || low in SPOKEN) return null; val cut = ArrayList<String>(); var e = n; while (e > 0) { cut.add(0, low.substring(from[e], e).let { if (english) BARE[it] ?: it else it }); e = from[e] }
        // Weighed against a new word that nobody knows yet, such as a name. The more letters, the less likely that is.
        val gain = best[n] - (ln(6e-6) - 1.25 * minOf(n, 11) - 2.4 * (n - 11).coerceAtLeast(0)); if (gain < sure) return null
        // Some people write goodmorning so often that it is in the lists. A real word such as without stands far above its parts.
        if (whole > 0 && best[n] - ln(whole) < (if (whole < 5e-7) -1.5 else 4.0)) return null
        return Cut(cased(typed, cut.joinToString(" "), false), gain)
    }

    /**
     * What a word with a missed space should become, or null to leave it. [bar] is how much surer than a new word it must be.
     * [slip] is what looking for a slip came up with: a small slip is often the better story, so the two are compared.
     */
    fun spaced(typed: String, slip: Fix?, bar: Double): String? {
        val c = cut(typed) ?: return null; val need = bar + (mixOther - 0.05f).coerceAtLeast(0f) * 6 // In the middle of another language it has to be surer.
        // A slip that was to become two words anyway: then the two that need no letter changed.
        if (slip != null && slip.enough(Level.GENTLE) && ' ' in slip.text) return c.text
        return if (c.gain < need || slip != null && slip.sure > c.gain - missed) null else c.text
    }
    /** How much likelier a missed space is than any one slip of a letter. */
    private val missed = -1.0
    private val SMALL = setOf("as", "is", "an", "am", "at", "in", "it", "if", "us", "or")
    /** Written as one on purpose, though every part is a word. */
    private val SPOKEN = setOf("icloud", "iplayer", "imessage", "iwatch", "itunes", "iphone", "ipad", "imac", "iwork", "backend", "gameday", "shoulda", "woulda", "coulda", "musta", "mighta", "oughta", "hafta", "useta", "lookit")

    /** Ends that make new words of old ones. Behind another word they are seldom a word of their own. */
    private val TAILS = setOf("ive", "ill", "id", "im", "days", "thin", "on", "ness", "able", "ally", "ship", "like", "less", "land", "ville", "town", "burg", "wood", "ford", "worth", "ling", "ling's", "ate", "son", "ism", "ist", "ing", "age", "ion", "ian", "hood", "wise", "ware", "work", "works", "book", "books", "man", "men", "field", "house", "berry", "head", "board", "stone", "port", "line", "side", "proof", "craft", "shire", "way", "ways", "tech", "soft", "net", "bot", "coin", "gate", "verse", "tube", "pay", "app", "apps", "hub", "lab", "labs", "cast", "punk", "core", "wave", "fest", "con", "ish", "gram", "graph", "phone", "scope", "zilla", "stan", "pur", "bad", "ji", "nagar", "ganj", "pore")

    /** Words close to this one, for picking another by hand. */
    fun near(w: String, n: Int): List<String> {
        if (!words.ready || !fixable(w)) return emptyList(); val low = w.lowercase().replace('’', '\'')
        return search(low, null, true, straight(low, null) + ln(meant(low)) - 13).map { cased(w, it.text, false) }.filter { it != w }.distinct().take(n)
    }

    /** Words that could be on their way, and close ones if the letters so far look like a slip. Best first. */
    fun suggest(typed: String, hits: List<Hit>?, n: Int): List<String> {
        if (typed.isEmpty() || !typed.all { it.isLetter() || it == '\'' || it == '’' || Character.getType(it) in 6..8 }) return emptyList()
        val low = typed.lowercase().replace('’', '\''); val got = HashMap<String, Double>()
        for (l in words.lists.map { it.second } + listOfNotNull(words.mine)) { val at = l.find(low); if (at >= 0) finish(l, at, low, got) }
        // One place each: birthday, not birthday and birthdays and birthday's.
        // And only what people would really mean here: tomorrow, not tomography beside it. Their own words always count.
        val bar = max(3e-7, maxOf(got.values.maxOrNull() ?: 0.0, known(low)) * 0.025)
        val best = got.entries.filter { it.value >= bar || (own[it.key] ?: 0) >= 3 }.sortedByDescending { it.value }.map { it.key }; val ends = best.filter { x -> (own[x] ?: 0).let { it == 0 || it >= 6 } || !glued(x) }.filter { x -> (!x.endsWith("'s") || '\'' in low) && !(x.endsWith("s") && best.indexOf(x.dropLast(1)).let { it >= 0 && it < best.indexOf(x) }) }.toMutableList()
        if (low.length > 2 && known(low) < 5e-6) { val close = search(low, hits, true, straight(low, hits) + ln(meant(low))).firstOrNull(); if (close != null && close.score - straight(low, hits) - ln(meant(low)) > 0) ends.add(if ((ends.firstOrNull()?.let { got[it] } ?: 0.0) > known(close.text.lowercase()) * 0.005) minOf(2, ends.size) else 0, close.text) } // A slip leads only when nothing likely goes on from these letters: birthday before bit.
        return ends.map { cased(typed, it, false) }.filter { it != typed }.distinct().take(n)
    }
    private class Way(val node: Int, val text: String, val end: Boolean, val rank: Int)
    /** Walks the most promising branches first, so it only ever looks at a handful. */
    private fun finish(l: WordList, at: Int, low: String, got: HashMap<String, Double>) {
        val q = java.util.PriorityQueue<Way>(32) { a, b -> b.rank - a.rank }; q += Way(at, low, false, l.peak(at)); var left = 7; var steps = 0
        while (q.isNotEmpty() && left > 0 && steps++ < 300) {
            val x = q.poll()!!; if (x.end) { got[x.text] = max(got[x.text] ?: 0.0, p(x.rank)); left--; continue }
            if (l.freq(x.node) > 0 && x.text.length > low.length) q += Way(x.node, x.text, true, l.freq(x.node))
            for (k in l.from(x.node) until l.to(x.node)) q += Way(k, x.text + l.letter(k), false, l.peak(k))
        }
    }

    companion object {
        /** Where a search gives up, so that no word can ever hold a thumb up. */
        const val MOST = 60_000
        /** Often typed without their apostrophe. */
        private val BARE = "don't can't won't i'm i've that's what's let's isn't didn't doesn't you're it's he's she's they're couldn't wouldn't haven't wasn't".split(' ').associateBy { it.replace("'", "") } - setOf("wont", "cant", "its") + mapOf("cant" to "can't", "wont" to "won't")
        const val LN10 = 2.302585093; private const val JOIN = 2.5
        private const val VOWELS = "aeiouy"
        private val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"); private val AT = HashMap<Char, Pair<Float, Int>>().apply { for ((r, s) in ROWS.withIndex()) for ((i, c) in s.withIndex()) put(c, i + r * 0.5f + (if (r == 2) 0.5f else 0f) to r) }
        /** Next to each other on a common board, for text whose touches nobody saw. */
        fun near(a: Char, b: Char): Boolean { val x = AT[a] ?: return false; val y = AT[b] ?: return false; return a != b && kotlin.math.abs(x.second - y.second) < 2 && kotlin.math.abs(x.first - y.first) < 1.1f }
    }
}
