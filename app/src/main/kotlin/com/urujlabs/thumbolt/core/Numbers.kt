package com.urujlabs.thumbolt.core

/** What a number just typed could go on to be: a sum worked out, a time made clear, or an emoji for it. */
object Numbers {
    /** The run of digits and signs that ends right here, or nothing. */
    fun at(s: CharSequence): String {
        var i = s.length; while (i > 0 && (s[i - 1].isDigit() || s[i - 1] in ".,:/%+-*×÷xX()=$€₹£#^" || s[i - 1].isLetter() && s.length - i < 2)) i--
        val t = s.subSequence(i, s.length).toString(); val before = s.getOrNull(i - 1)
        return if (t.none { it.isDigit() } || before != null && !before.isWhitespace() && before !in "\"'“‘(") "" else t
    }
    private val EMOJI = mapOf("100" to "💯", "100%" to "💯", "1st" to "🥇", "2nd" to "🥈", "3rd" to "🥉", "#1" to "🥇", "18+" to "🔞", "007" to "🕵️", "911" to "🚨", "112" to "🚨", "10/10" to "💯 🔥", "5/5" to "⭐", "24/7" to "🕛", "0" to "0️⃣", "10" to "🔟", "143" to "❤️", "10k" to "🏃", "5k" to "🏃", "50/50" to "⚖️", "404" to "🤷", "420" to "🌿", "360" to "🔄")
    private val DAYS = mapOf("25/12" to "🎄", "24/12" to "🎄", "31/12" to "🎉 🎆", "1/1" to "🎉", "14/2" to "❤️", "31/10" to "🎃", "1/4" to "🤡", "17/3" to "☘️")
    fun emoji(t: String, year: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)): List<String> {
        EMOJI[t.lowercase()]?.let { return it.split(' ') }
        if (t.length == 1 && t[0] in '1'..'9') return listOf("$t\uFE0F\u20E3")
        if (t.length > 1 && t[0] in "$€₹£" && t.drop(1).all { it.isDigit() || it in ".,k" }) return listOf(if (t[0] == '€') "💶" else if (t[0] == '£') "💷" else "💵", "💰")
        clock(t)?.let { return listOf(it) }
        if (t.length == 4 && (t.toIntOrNull() ?: 0) == year + 1) return listOf("🎉")
        val p = t.split('/', '.', '-'); if (p.size == 2 && p.all { it.isNotEmpty() && it.length < 3 && it.all(Char::isDigit) }) { val a = p[0].toInt(); val b = p[1].toInt(); (DAYS["$a/$b"] ?: DAYS["$b/$a"])?.let { return it.split(' ') } }
        return emptyList()
    }
    private val TIME = Regex("(\\d{1,2})(?::(\\d{2}))?\\s?([aApP][mM])?")
    private fun clock(t: String): String? { val m = TIME.matchEntire(t) ?: return null; if (m.groupValues[2].isEmpty() && m.groupValues[3].isEmpty()) return null; val h = m.groupValues[1].toInt(); val min = m.groupValues[2].ifEmpty { "0" }.toInt(); if (h > 23 || min > 59) return null
        val half = min in 15..44; val k = ((if (min > 44) h + 1 else h) + 11) % 12; return String(Character.toChars((if (half) 0x1F55C else 0x1F550) + k)) }

    /** 7:30 may be in the morning or the evening. The one that comes next stands first. */
    fun times(t: String, hourNow: Int, halves: Boolean): List<String> {
        val m = Regex("(\\d{1,2}):(\\d{2})").matchEntire(t) ?: return emptyList(); val h = m.groupValues[1].toInt(); if (!halves || h !in 1..12 || m.groupValues[2].toInt() > 59 || t[0] == '0') return emptyList()
        val am = h % 12; val next = if (am > hourNow || am + 12 <= hourNow) listOf("AM", "PM") else listOf("PM", "AM"); return next.map { "$t $it" }
    }

    /** 12*45= gives 540. Null when it is no sum, or one without an answer. */
    fun sum(t: String): String? {
        if (!t.endsWith("=") || t.length < 4 || t.length > 60) return null; val s = t.dropLast(1); if (s.drop(1).none { it in "+-*×÷/xX%^" }) return null
        val v = try { Sum(s).all() } catch (_: Exception) { return null }; if (v.isNaN() || v.isInfinite() || kotlin.math.abs(v) >= 1e15) return null
        val b = java.math.BigDecimal(v).setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros(); return (if (b.signum() == 0) "0" else b.toPlainString())
    }
    private class Sum(val s: String) {
        var i = 0
        fun all(): Double { val v = plus(); require(i == s.length); return v }
        fun plus(): Double { var v = times(); while (i < s.length && s[i] in "+-") { val o = s[i++]; val at = i; val x = times(); val y = if (percent(at)) v * x else x; v = if (o == '+') v + y else v - y }; return v }
        /** 200+10% is ten percent of the 200. */
        fun percent(at: Int) = s.getOrNull(i - 1) == '%' && s.substring(at, i - 1).all { it.isDigit() || it == '.' }
        fun times(): Double { var v = power(); while (i < s.length && s[i] in "*×xX/÷") { val o = s[i++]; val x = power(); v = if (o in "/÷") v / x else v * x }; return v }
        fun power(): Double { val v = one(); return if (i < s.length && s[i] == '^') { i++; Math.pow(v, power()) } else v }
        fun one(): Double {
            if (s[i] == '-') { i++; return -one() }; if (s[i] == '(') { i++; val v = plus(); require(s[i++] == ')'); return v }
            val a = i; while (i < s.length && (s[i].isDigit() || s[i] in ".,")) i++; val v = s.substring(a, i).replace(",", "").let { x -> x.map { c -> if (c == '.') c else Character.forDigit(Character.digit(c, 10), 10) }.joinToString("") }.toDouble(); if (i < s.length && s[i] == '%') { i++; return v / 100 }; return v
        }
    }
}
