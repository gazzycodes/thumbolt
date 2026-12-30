package com.urujlabs.thumbolt.core

import java.text.BreakIterator

object TextTools {
    /** How many chars one press of delete takes: a whole emoji, but one mark at a time in scripts built from marks. */
    fun lastPiece(s: CharSequence): Int {
        if (s.isEmpty()) return 0
        val end = s.length
        val cp = Character.codePointBefore(s, end)
        val emojiLike = cp > 0xFFFF || cp == 0xFE0F || cp == 0x20E3 || cp == 0x200D
        if (!emojiLike) return if (s[end - 1] == '\n' && end > 1 && s[end - 2] == '\r') 2 else 1
        // Walk back over the parts of one emoji: joins, skin tones, variation marks, flags and tag letters.
        var i = end
        fun prev(): Int = if (i > 0) Character.codePointBefore(s, i) else 0
        fun step() { i -= Character.charCount(prev()) }
        fun isMod(c: Int) = c == 0xFE0F || c == 0x20E3 || c in 0x1F3FB..0x1F3FF || c in 0xE0020..0xE007F
        fun isFlag(c: Int) = c in 0x1F1E6..0x1F1FF
        if (isFlag(prev())) {
            var n = 0; var j = end
            while (j > 0 && isFlag(Character.codePointBefore(s, j))) { n++; j -= 2 }
            return if (n % 2 == 0) 4 else 2
        }
        while (true) {
            while (i > 0 && isMod(prev())) step()
            if (i > 0) step()
            if (i > 0 && prev() == 0x200D) { step(); continue }
            break
        }
        return (end - i).coerceAtLeast(1)
    }

    /** Length of the last word with the spaces after it. */
    fun lastWord(s: CharSequence): Int {
        var i = s.length
        if (i == 0) return 0
        while (i > 0 && s[i - 1].isWhitespace() && s[i - 1] != '\n') i--
        if (i == s.length && i > 0 && s[i - 1] == '\n') return 1
        if (i == 0) return s.length
        fun word(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’' || Character.getType(c) in 6..8 || c == '\u200c' || c == '\u200d'
        if (word(s[i - 1])) while (i > 0 && word(s[i - 1])) i--
        else { val n = lastPiece(s.subSequence(0, i)); i -= n; while (n == 1 && i > 0 && s[i - 1] == s[i]) i-- }
        return s.length - i
    }

    fun lastWordText(s: CharSequence): String { val n = lastWord(s); return s.subSequence(s.length - n, s.length).toString() }

    /** The run of letters right before the cursor, without spaces. */
    fun wordBefore(s: CharSequence): String { var i = s.length; while (i > 0 && !s[i - 1].isWhitespace()) i--; return s.subSequence(i, s.length).toString() }

    fun graphemes(s: String): Int { val b = BreakIterator.getCharacterInstance(); b.setText(s); var n = 0; while (b.next() != BreakIterator.DONE) n++; return n }

    /** A sign-in code inside a copied or received text, if there clearly is one. */
    fun code(s: String): String? {
        if (s.length > 400) return null
        val m = Regex("(?<![\\d₹$€£.,-])\\d{3}[- ]?\\d{3}(?![\\d.,-]\\d|\\d)|(?<![\\d₹$€£.,-])\\d{4,8}(?!\\d|[.,-]\\d)").findAll(s).map { it.value }.toList()
        return m.singleOrNull()?.filter { it.isDigit() }
    }
}

/** Builds Korean syllables from single letters as they are typed. */
class Hangul {
    private val L = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"; private val V = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
    private val T = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"
    private val VV = mapOf("ㅗㅏ" to 'ㅘ', "ㅗㅐ" to 'ㅙ', "ㅗㅣ" to 'ㅚ', "ㅜㅓ" to 'ㅝ', "ㅜㅔ" to 'ㅞ', "ㅜㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ')
    private val TT = mapOf("ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ', "ㄹㅂ" to 'ㄼ', "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ')

    fun handles(c: Char) = c in 'ㄱ'..'ㅣ'

    /** What the last typed character and a new letter become together, or null to leave them side by side. */
    fun join(last: Char, c: Char): String? {
        val vowel = c in V
        if (last in L && vowel) return syl(L.indexOf(last), V.indexOf(c), 0)
        if (last in V && vowel) return VV["$last$c"]?.toString()
        if (last !in '가'..'힣') return null
        val n = last - '가'; val l = n / 588; val v = n % 588 / 28; val t = n % 28
        if (vowel) {
            if (t == 0) { val j = VV["${V[v]}$c"] ?: return null; return syl(l, V.indexOf(j), 0) }
            val pair = TT.entries.firstOrNull { it.value == T[t] }?.key
            if (pair != null) return syl(l, v, T.indexOf(pair[0])) + syl(L.indexOf(pair[1]), V.indexOf(c), 0)
            val li = L.indexOf(T[t]); if (li < 0) return null
            return syl(l, v, 0) + syl(li, V.indexOf(c), 0)
        }
        if (t == 0) { val ti = T.indexOf(c); return if (ti > 0) syl(l, v, ti) else null }
        val j = TT["${T[t]}$c"] ?: return null
        return syl(l, v, T.indexOf(j))
    }

    /** One press of delete takes the last letter off the syllable. */
    fun split(last: Char): String? {
        if (last !in '가'..'힣') return null
        val n = last - '가'; val l = n / 588; val v = n % 588 / 28; val t = n % 28
        if (t > 0) { val pair = TT.entries.firstOrNull { it.value == T[t] }?.key; return syl(l, v, if (pair != null) T.indexOf(pair[0]) else 0) }
        val pv = VV.entries.firstOrNull { it.value == V[v] }?.key
        return if (pv != null) syl(l, V.indexOf(pv[0]), 0) else L[l].toString()
    }
    private fun syl(l: Int, v: Int, t: Int) = ('가' + (l * 21 + v) * 28 + t).toString()
}

/** Typing speed and energy, for the visuals and the speed page. A word is five letters, as in every typing test. */
class Pace {
    private val times = LongArray(64); private var n = 0
    private var energyAt = 0L; private var e = 0f
    fun hit(t: Long) { times[n % 64] = t; n++; e = (energy(t) + 0.13f).coerceAtMost(1f); energyAt = t }
    /** Words a minute over the last few seconds; zero after a pause. */
    fun wpm(now: Long): Float {
        if (n < 5) return 0f
        var c = 0; var first = now; var prev = now
        for (i in 1..minOf(n, 64)) { val t = times[(n - i) % 64]; if (now - t > 8000 || prev - t > 1600) break; first = t; prev = t; c++ }
        if (c < 5) return 0f
        val span = (times[(n - 1) % 64] - first).coerceAtLeast(1)
        return (c - 1) * 12000f / span
    }
    /** 0 to 1: how lively the board should look now. Falls to exactly zero in under two seconds. */
    fun energy(now: Long): Float { val d = (now - energyAt) / 1500f; return if (d >= 1f || d < 0f) 0f else e * (1 - d) * (1 - d) }
}
