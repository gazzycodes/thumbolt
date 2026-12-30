package com.urujlabs.thumbolt.core

/** One change to a text: at [at], [was] turns into [now]. */
class Change(val at: Int, val was: String, val now: String)

/** What a person wants done to spaces and capitals, whoever does it: the keys, or Fix it all. */
class TidyRules(val capitals: Boolean = true, val words: Boolean = true, val twoCaps: Boolean = true, val spaceAfter: Boolean = true, val spaceBefore: Boolean = true, val french: Boolean = false, val casing: Boolean = true,
    val gaps: Boolean = true, val quotes: Boolean = false, val dots: Boolean = false, val dash: Boolean = false, val stop: Boolean = false, val split: Boolean = false, val spelling: Fixer.Level = Fixer.Level.FULL)

object Tidy {
    const val ENDS = ".!?।॥؟۔…"
    /** Letters, their marks, and an apostrophe inside. */
    fun letter(c: Char) = c.isLetter() || c == '\'' || c == '’' || Character.getType(c) in 6..8 || c == '\u200c' || c == '\u200d'
    /** The word that ends right here. */
    fun word(s: CharSequence, end: Int = s.length): String { var i = end; while (i > 0 && letter(s[i - 1])) i--; while (i < end && (s[i] == '\'' || s[i] == '’')) i++; return s.subSequence(i, end).toString() }
    /** May what stands before a word be the start of an address, a tag, a path or a number? */
    fun joined(before: Char?) = before != null && !before.isWhitespace() && before !in "\"'“”‘’«¿¡(—–[*…,!?;" && before.code < 0x2000
    /** Is this the first word of a sentence? */
    fun starts(s: CharSequence, at: Int): Boolean { var i = at; while (i > 0 && (s[i - 1].isWhitespace() && s[i - 1] != '\n' || s[i - 1] in "\"'“‘(«¿¡*_")) i--; return i == 0 || s[i - 1] == '\n' || s[i - 1] in ENDS && s[i - 1] != '…' && !(i > 1 && s[i - 1] == '.' && s[i - 2] == '.') && i < at }

    private val GAP = Regex("\\S+")
    /** Everything there is to fix in a finished text, first to last. Links, addresses, tags, numbers and code are left alone. */
    fun all(text: String, fixer: Fixer, r: TidyRules, from: Int = 0, to: Int = text.length): List<Change> {
        val out = ArrayList<Change>(); val parts = GAP.findAll(text).filter { it.range.first >= from && it.range.last < to }.toList()
        val near = parts.map { p -> if (plain(p.value)) inside(p.value).map { it.second } else emptyList() }
        for ((k, p) in parts.withIndex()) {
            val s = p.value; val at = p.range.first
            if (k > 0) { val gap = text.substring(parts[k - 1].range.last + 1, at)
                if (r.spaceBefore && gap == " " && s[0] in (if (r.french) ",." else ",.!?") && (s.length == 1 || s[0] != '.' && (s.all { it == s[0] } || s[1].isLetter())) && parts[k - 1].value.last().isLetterOrDigit()) out += Change(at - 1, " ", "")
                else if (r.gaps && gap.length > 1 && gap.all { it == ' ' }) out += Change(at - gap.length, gap, " ") }
            signs(text, s, at, r, out)
            if (!plain(s)) continue
            // Judged by the words around it, so a stretch in another language is seen for what it is.
            fixer.fresh(); for (j in listOf(k - 5, k + 5, k - 4, k + 4, k - 3, k + 3, k - 2, k + 2, k - 1, k + 1)) near.getOrNull(j)?.forEach { fixer.met(it) }
            for ((i, w) in inside(s)) {
                val a = at + i; val start = starts(text, a); var t = fixer.rule(w) ?: mended(fixer, w, r, start) ?: fixer.capital(w, r.words, r.twoCaps) ?: w
                if (r.capitals && r.casing && start && t[0].isLowerCase()) t = t.replaceFirstChar { it.uppercase() }
                if (r.quotes) t = t.replace('\'', '’')
                if (r.spaceAfter && s[(i - 1).coerceAtLeast(0)] in ",!?;" && (i > 1 && s[i - 2].isLetter() && w.length > 1 || i == 1 && k > 0 && parts[k - 1].value.last().isLetter())) out += Change(a, w, " $t") else if (t != w) out += Change(a, w, t)
            }
        }
        if (r.stop && to == text.length && parts.size > 2) { val l = parts.last(); if (plain(l.value) && l.value.last().isLetterOrDigit()) out += Change(l.range.last + 1, "", ".") }
        return out.sortedBy { it.at }
    }
    /** A slip, or a space that was missed, whichever is the better story. */
    private fun mended(f: Fixer, w: String, r: TidyRules, start: Boolean): String? {
        val x = if (r.spelling == Fixer.Level.OFF) null else f.look(w, null, r.spelling, start)
        return (if (r.split) f.spaced(w, x, 3.0) else null) ?: x?.takeIf { it.enough(r.spelling) }?.text
    }
    /** Quotes, dots and dashes in one piece of the text, but not in addresses, options or code. */
    private fun signs(text: String, s: String, at: Int, r: TidyRules, out: MutableList<Change>) {
        if (!(r.quotes || r.dots || r.dash) || s.any { it.isLetterOrDigit() } && !plain(s)) return; var i = 0
        while (i < s.length) {
            val c = s[i]; var n = 1; while (i + n < s.length && s[i + n] == c) n++
            if (r.dots && c == '.' && n == 3) out += Change(at + i, "...", "…") else if (r.dash && c == '-' && n == 2 && (s.length == 2 || i > 0 && s[i - 1].isLetterOrDigit())) out += Change(at + i, "--", "—")
            else if (r.quotes && n == 1 && (c == '"' || c == '\'')) { val p = text.getOrNull(at + i - 1); val inWord = c == '\'' && p != null && p.isLetter() && text.getOrNull(at + i + 1)?.isLetter() == true; val opens = p == null || p.isWhitespace() || p in "([{“‘"; if (!inWord) out += Change(at + i, c.toString(), if (c == '"') (if (opens) "“" else "”") else if (opens) "‘" else "’") }
            i += n
        }
    }
    /** An ordinary word with its punctuation, as opposed to an address, a tag, a path, a smiley or a piece of code. */
    fun plain(s: String): Boolean {
        val b = s.trim { !it.isLetterOrDigit() }; if (b.isEmpty()) return false; if (s[0] in "@#/\\$<{=~" || '_' in b || '/' in b || '\\' in b || '@' in b || '=' in b || b.any { it.isDigit() } || "://" in s) return false
        return Regex("[^\\s.]\\.[^\\s.]").find(b) == null
    }
    private fun inside(s: String): List<Pair<Int, String>> { val out = ArrayList<Pair<Int, String>>(); var i = 0; while (i < s.length) { if (!letter(s[i]) || s[i] == '\'' || s[i] == '’') { i++; continue }; var j = i; while (j < s.length && letter(s[j])) j++; var e = j; while (e > i && (s[e - 1] == '\'' || s[e - 1] == '’')) e--; out += i to s.substring(i, e); i = j }; return out }

    fun apply(text: String, c: List<Change>): String { val b = StringBuilder(text); for (x in c.asReversed()) b.replace(x.at, x.at + x.was.length, x.now); return b.toString() }
    /** The same changes the other way round, for the text they made. */
    fun back(c: List<Change>): List<Change> { var d = 0; return c.map { x -> Change(x.at + d, x.now, x.was).also { d += x.now.length - x.was.length } } }
}
