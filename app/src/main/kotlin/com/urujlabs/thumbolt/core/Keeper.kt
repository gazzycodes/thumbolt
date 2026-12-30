package com.urujlabs.thumbolt.core

/**
 * Follows the writing in one box and says what is to become of it. It is told the text when the thumbs rest and when the
 * box is left. Two rules: what is typed is on the disk within seconds, and nothing is taken away on a guess. A text counts as
 * sent only if a send key was just pressed, or if the person stays in the box after it went. If nobody can say how it went, it stays.
 */
class Keeper(private val memory: () -> Memory) {
    var on = false
    var app = ""; private set
    var field = ""; private set
    /** The text as last seen. */
    var text = ""; private set
    /** Has anything been typed here, or is a text known to be a draft standing here? */
    var live = false; private set
    private var typed = false
    private val m get() = memory()

    fun start(app: String, field: String, text: String) { this.app = app; this.field = field; this.text = text; live = false; typed = false; went = null; m.writing = 0L }
    /** A key was pressed or something was put in. */
    fun touched() { stayed(); typed = true; live = true; if (m.writing == 0L) m.writing = m.newId() }
    /** The text in the box is the draft [id]. What is typed now goes on with that one. */
    fun joined(id: Long) { live = true; m.writing = id }

    /** Went from the box a moment ago, and whether that was a send is not known yet. */
    private var went: Pair<Long, String>? = null
    val waits get() = went != null
    /** The box is still open and empty, or something new is typed in it: so it was sent. An app that only tidies up while it closes doesn't do that. */
    fun stayed() { val w = went ?: return; went = null; if (on) m.ended(w.first, app, field, w.second, Memory.SENT) }

    /** What stands there now. [mine]: our own keys emptied it, or changed it since the last look. [sure]: a send key was just pressed. */
    fun see(t: String, mine: Boolean, sure: Boolean = false) {
        val was = text; if (t == was) return; text = t; if (!on || !live) return; val id = m.writing
        if (t.isBlank()) { if (was.isNotBlank() && id != 0L) { m.ended(id, app, field, was, if (mine) Memory.DELETED else if (sure) Memory.SENT else Memory.MAYBE); if (!mine && !sure) went = id to was }; m.writing = 0L; typed = false; live = false; return }
        if (was.isBlank()) return
        // Another chat's text took its place, or most of it was thrown away at once. Either way the fuller text is not lost.
        if (!mine && !akin(was, t)) { if (typed) m.keepDraft(app, field, was, id); m.writing = m.newId(); typed = false; live = false }
        else if (was.length >= 12 && (!mended(was, t) || was.length - t.length >= 12 && t.length < was.length / 2)) { m.ended(id, app, field, was, Memory.DELETED); m.writing = m.newId() }
    }
    /** Puts it on the disk while the writing goes on. */
    fun hold(t: String = text, mine: Boolean = true) { see(t, mine); if (on && typed && t.isNotBlank()) { m.keepDraft(app, field, t, m.writing, false) } }
    /**
     * The box is left with [t] in it. [how]: 0 as it is, or what is known about a text that was just gone. Gives the number of the
     * writing if there is one that may still turn out to have been sent.
     */
    fun leave(t: String, how: Int = 0): Long {
        var id = if (live && on) m.writing else 0L
        if (id != 0L) { if (t.isBlank()) id = 0L else if (how != 0) m.ended(id, app, field, t, how) else if (typed) m.keepDraft(app, field, t, id) }
        live = false; typed = false; went = null; text = ""; m.writing = 0L; return id
    }
    companion object {
        /** The same, for a change of our own: Fix it all may touch every word and still leave the same writing. */
        fun mended(a: String, b: String): Boolean {
            val x = a.lowercase(); val y = b.lowercase(); if (akin(x, y)) return true; val p = WORD.findAll(x).map { it.value }.toList(); val q = WORD.findAll(y).map { it.value }.toHashSet()
            return p.isNotEmpty() && p.count { it in q } * 2 >= p.size
        }
        private val WORD = Regex("[\\p{L}\\p{M}\\p{N}'’]+")
        /** Is this the same writing, only changed? Then a good part of its start and end is still there. */
        fun akin(a: String, b: String): Boolean {
            val x = a.trim(); val y = b.trim(); val n = minOf(x.length, y.length); if (n == 0) return false; if (x.contains(y) || y.contains(x)) return true
            var i = 0; while (i < n && x[i] == y[i]) i++; var j = 0; while (j < n - i && x[x.length - 1 - j] == y[y.length - 1 - j]) j++; return (i + j) * 2 >= n
        }
    }
}
