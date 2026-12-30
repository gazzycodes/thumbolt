package com.urujlabs.thumbolt.core

/** Finds what must never be written down, by its form, in text from ordinary boxes. */
object Secrets {
    private val RUN = Regex("(?<![\\p{L}\\d])\\+?\\d(?:[ \\-]?\\d){3,22}(?![\\p{L}\\d])")
    private val CODE_WORD = Regex("(?iu)\\b(otp|code|codes|pin|cvv|cvc|passcode|password|passwort|kennwort|contraseña|clave|senha|mot de passe|пароль|код|पासवर्ड|ओटीपी|verification|2fa|token)\\b")
    private val PASSWORD_IS = Regex("(?iu)\\b(password|passcode|passwort|kennwort|contraseña|clave|senha|пароль|पासवर्ड|pwd|pass)\\b(\\s*(?:is|=|:|hai|ist|es|é|-)\\s*)(\\S{4,})")
    private val KEY = Regex("(?<![\\p{L}\\d])(?:sk-|ghp_|gho_|github_pat_|xox[bpars]-|AKIA|AIza|eyJ)[A-Za-z0-9_\\-.]{12,}")
    const val HIDDEN = "•••"

    /** The text without card numbers, codes, passwords and access keys, or null when nothing else is left. */
    fun clean(text: String): String? {
        val t = text.trim(); if (t.isEmpty()) return null
        // Nothing but a short number or one jumble of signs: that is a code or a password typed into an ordinary box.
        if (t.length in 4..8 && t.all { it.isDigit() } || t.length in 5..9 && Regex("\\d{3}[ -]\\d{3,4}").matches(t)) return null
        if (jumble(t)) return null
        var out = KEY.replace(text, HIDDEN); out = PASSWORD_IS.replace(out) { it.groupValues[1] + it.groupValues[2] + HIDDEN }
        val near = CODE_WORD.findAll(out).map { it.range }.toList()
        out = RUN.replace(out) { m -> val d = m.value.filter { it.isDigit() }; val r = m.range
            if (d.length in 12..19 && luhn(d) || d.length == 12 && verhoeff(d) || d.length in 4..8 && near.any { r.first - it.last in 0..28 || it.first - r.last in 0..16 }) HIDDEN else m.value }
        return if (out.replace(HIDDEN, "").isBlank()) null else out
    }
    /** One piece without spaces, mixing small and capital letters, digits and signs the way generated passwords do. */
    fun jumble(t: String): Boolean {
        if (t.length !in 8..64 || t.any { it.isWhitespace() } || "://" in t || '@' in t && '.' in t.substringAfter('@') || t.startsWith("www.")) return false
        val low = t.any { it.isLowerCase() }; val up = t.drop(1).any { it.isUpperCase() }; val dig = t.any { it.isDigit() }; val sign = t.any { !it.isLetterOrDigit() && it !in ".,'’-/" }
        return dig && (listOf(low, up, sign).count { it } >= 2)
    }
    fun luhn(d: String): Boolean { var s = 0; for ((i, c) in d.reversed().withIndex()) { var x = c - '0'; if (i % 2 == 1) { x *= 2; if (x > 9) x -= 9 }; s += x }; return s % 10 == 0 && d.any { it != '0' } }
    private val D = arrayOf("0123456789", "1234067895", "2340178956", "3401289567", "4012395678", "5987604321", "6598710432", "7659821043", "8765932104", "9876543210")
    private val P = arrayOf("0123456789", "1576283094", "5803796142", "8916043527", "9453126870", "4286573901", "2793806415", "7046913258")
    /** The check that long identity numbers carry in some countries. */
    fun verhoeff(d: String): Boolean { var c = 0; for ((i, x) in d.reversed().withIndex()) c = D[c][P[i % 8][x - '0'] - '0'] - '0'; return c == 0 }
}
