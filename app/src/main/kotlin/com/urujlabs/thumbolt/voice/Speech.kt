package com.urujlabs.thumbolt.voice

import java.text.Normalizer

/** What to do with a piece of speech once it is text. */
sealed class Said { class Words(val text: String) : Said(); object TakeBack : Said(); object NewLine : Said(); object NewParagraph : Said(); object Stop : Said(); object Send : Said() }

/** Turns raw speech into what the person would have typed. The word lists are the person's own to change, in any language. */
class Speech(fillers: String, commands: String) {
    private val fill = fillers.split(',', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    private val cmds: List<Pair<String, String>> = commands.lines().mapNotNull { l -> val i = l.indexOf('='); if (i <= 0) null else l.substring(0, i).trim().lowercase() to l.substring(i + 1).trim() }.sortedByDescending { it.first.length }

    fun read(raw: String, dropFillers: Boolean, useCommands: Boolean): List<Said> {
        var s = raw.trim(); val out = ArrayList<Said>(); if (s.isEmpty()) return out
        if (dropFillers && fill.isNotEmpty()) s = s.split(' ').filter { it.lowercase().trim(',', '.', '…', '?', '!') !in fill }.joinToString(" ").replace(Regex("\\s+([,.!?])"), "$1").trim(' ', ',')
        if (!useCommands || cmds.isEmpty()) { if (s.isNotEmpty()) out += Said.Words(s); return out }
        // A command counts only at the start or end of a pause, so the same words inside a sentence stay words.
        val tail = ArrayList<Said>(); var again = true
        while (again && s.isNotEmpty()) {
            again = false; val low = s.lowercase().trimEnd('.', ',', '!', '?', ' ', '।')
            for ((say, act) in cmds) if (low == say || low.endsWith(" $say")) { op(act)?.let { tail.add(0, it) }; s = s.substring(0, low.length - say.length).trim().trimEnd(','); again = true; break }
        }
        again = true
        while (again && s.isNotEmpty()) { again = false; val low = s.lowercase(); for ((say, act) in cmds) if (act != "stop" && act != "send" && (low.startsWith("$say ") || low.startsWith("$say, ") || low.startsWith("$say. "))) { op(act)?.let { out += it }; s = s.substring(say.length).trimStart(' ', ',', '.'); again = true; break } }
        if (s.isNotEmpty()) out += Said.Words(s)
        return out + tail
    }
    private fun op(a: String): Said? = when (a) { "undo" -> Said.TakeBack; "line" -> Said.NewLine; "paragraph" -> Said.NewParagraph; "stop" -> Said.Stop; "send" -> Said.Send; else -> null }

    companion object {
        /**
         * Fits a piece of speech to the text it joins. The service starts every piece with a capital, also in the middle of a
         * sentence, so that capital goes unless the word needs one. [ordinary] says whether a word is normally written small.
         */
        fun join(said: String, before: CharSequence, after: CharSequence, capitals: Boolean, ordinary: (String) -> Boolean): String {
            var t = said.trim(); if (t.isEmpty()) return t; val end = before.trimEnd(' ').lastOrNull(); val opens = end == null || end == '\n' || end in ".!?।॥؟۔…"
            if (opens) { if (capitals) t = t.replaceFirstChar { it.uppercase() } }
            else { val w = t.takeWhile { it.isLetter() || it == '\'' || it == '’' }; if (w.isNotEmpty() && w[0].isUpperCase() && w.drop(1).none { it.isUpperCase() } && (w.length > 1 || w.lowercase() != "i") && ordinary(w)) t = t.replaceFirstChar { it.lowercase() } }
            val last = before.lastOrNull(); if (last != null && !last.isWhitespace() && last !in "([{“‘\"'/-" && t[0] !in ",.!?;:%)।؟،۔") t = " $t"
            if (after.isNotEmpty() && after[0].isLetterOrDigit() && !t.last().isWhitespace()) t = "$t "
            return t
        }
        const val FILLERS = "um, umm, uh, uhh, erm, hmm, mmm"
        const val COMMANDS = "delete that=undo\nscratch that=undo\nnew line=line\nnew paragraph=paragraph\nstop listening=stop"
        val ACTIONS = listOf("undo" to "Takes back the last thing you said", "line" to "New line", "paragraph" to "New paragraph", "stop" to "Stops listening", "send" to "Sends, or presses enter")
    }
}

/**
 * Spells words from another script in plain Latin letters, the casual way people type them in chats. The scripts of
 * India share one order in Unicode, so one table covers them; other scripts go through the phone's own converter.
 */
object Spell {
    private val CONS = mapOf(0x15 to "k", 0x16 to "kh", 0x17 to "g", 0x18 to "gh", 0x19 to "n", 0x1A to "ch", 0x1B to "chh", 0x1C to "j", 0x1D to "jh", 0x1E to "n", 0x1F to "t", 0x20 to "th", 0x21 to "d", 0x22 to "dh", 0x23 to "n", 0x24 to "t", 0x25 to "th", 0x26 to "d", 0x27 to "dh", 0x28 to "n", 0x29 to "n", 0x2A to "p", 0x2B to "ph", 0x2C to "b", 0x2D to "bh", 0x2E to "m", 0x2F to "y", 0x30 to "r", 0x31 to "r", 0x32 to "l", 0x33 to "l", 0x34 to "zh", 0x35 to "v", 0x36 to "sh", 0x37 to "sh", 0x38 to "s", 0x39 to "h",
        0x58 to "q", 0x59 to "kh", 0x5A to "g", 0x5B to "z", 0x5C to "d", 0x5D to "dh", 0x5E to "f", 0x5F to "y")
    private val VOW = mapOf(0x05 to "a", 0x06 to "aa", 0x07 to "i", 0x08 to "i", 0x09 to "u", 0x0A to "u", 0x0B to "ri", 0x0D to "e", 0x0E to "e", 0x0F to "e", 0x10 to "ai", 0x11 to "o", 0x12 to "o", 0x13 to "o", 0x14 to "au")
    private val SIGN = mapOf(0x3E to "a", 0x3F to "i", 0x40 to "i", 0x41 to "u", 0x42 to "u", 0x43 to "ri", 0x45 to "e", 0x46 to "e", 0x47 to "e", 0x48 to "ai", 0x49 to "o", 0x4A to "o", 0x4B to "o", 0x4C to "au")
    private val DOTTED = mapOf("k" to "q", "kh" to "kh", "g" to "g", "j" to "z", "d" to "d", "dh" to "dh", "ph" to "f", "y" to "y")
    private fun indic(c: Char) = c in '\u0900'..'\u0D7F'

    fun latin(s: String, other: (String) -> String = ::phone): String {
        val out = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\u0964' || c == '\u0965') { out.append('.'); i++; continue }
            if (Character.isDigit(c)) { out.append(Character.digit(c, 10)); i++; continue }
            if (indic(c)) { var j = i; while (j < s.length && (indic(s[j]) || s[j] == '\u200d' || s[j] == '\u200c') && !Character.isDigit(s[j]) && s[j] != '\u0964') j++; out.append(word(s.substring(i, j))); i = j; continue }
            if (c.code < 0x250) { out.append(c); i++; continue }
            var j = i; while (j < s.length && s[j].code >= 0x250 && !indic(s[j]) && !s[j].isWhitespace()) j++; if (j == i) j++
            out.append(other(s.substring(i, j))); i = j
        }
        return out.toString()
    }

    /** Two consonants that end a word keep the "a" only where they can't be said without it: mitra, satya, but dost, dharm. */
    private fun heard(a: String, b: String) = b == "r" || b == "y" || (b == "v" || b == "n") && a != "r"
    private class Syl(val con: String, var vow: String?, var end: String = "")
    private fun word(w: String): String {
        val block = (w.first { indic(it) }.code - 0x900) / 0x80; val list = ArrayList<Syl>(); var i = 0
        while (i < w.length) {
            val o = w[i].code - 0x900 - block * 0x80
            if (o in CONS) {
                var con = CONS[o]!!; i++
                if (i < w.length && w[i].code - 0x900 - block * 0x80 == 0x3C) { con = DOTTED[con] ?: con; i++ }
                val n = if (i < w.length) w[i].code - 0x900 - block * 0x80 else -1
                if (n in SIGN) { list += Syl(con, SIGN[n]); i++ } else if (n == 0x4D) { list += Syl(con, null); i++; while (i < w.length && (w[i] == '\u200d' || w[i] == '\u200c')) i++ } else list += Syl(con, "")
            } else if (o in VOW) { list += Syl("", VOW[o]); i++ }
            else if (o == 0x02 || o == 0x01) { if (list.isNotEmpty()) list.last().end += if (i + 1 < w.length && (w[i + 1].code - 0x900 - block * 0x80) in 0x2A..0x2E) "m" else "n"; i++ }
            else if (o == 0x03) { if (list.isNotEmpty()) list.last().end += "h"; i++ }
            else i++
        }
        // The unwritten "a" is not said at the end of a word, nor between two spoken syllables. Southern scripts say it always.
        val drops = block in setOf(0, 1, 2, 3); val a = if (block == 1) "o" else "a"
        if (drops && list.size > 1 && list.last().vow == "" && list.last().end.isEmpty() && (list[list.size - 2].vow != null || block == 0 && !heard(list[list.size - 2].con, list.last().con))) list.last().vow = null
        if (block == 0 || block == 2 || block == 3) for (k in list.size - 2 downTo 1) if (list[k].vow == "" && list[k].end.isEmpty() && list[k - 1].vow != null && list[k + 1].vow != null && list[k + 1].con.isNotEmpty() && !(k + 1 == list.size - 1 && list[k + 1].vow == "")) list[k].vow = null
        val b = StringBuilder()
        for ((k, x) in list.withIndex()) { if (x.con == "n" && k > 0 && list[k - 1].con == "j" && list[k - 1].vow == null && w.contains((0x91E + block * 0x80).toChar())) { b.setLength(b.length - 1); b.append("gy") } else b.append(x.con); if (x.vow == "") b.append(a) else if (x.vow != null) b.append(if (x.vow == "aa" && list.size > 1) "a" else x.vow); b.append(x.end) }
        return b.toString()
    }

    /** Whatever the phone itself knows about a script; the text stays as it is where it knows nothing. */
    private fun phone(s: String): String {
        val t = if (android.os.Build.VERSION.SDK_INT >= 29) try { android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII").transliterate(s) } catch (_: Throwable) { s } else s
        return Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    }
    fun isLatin(s: String) = s.none { it.isLetter() && it.code >= 0x250 }
}
