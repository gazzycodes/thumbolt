package com.urujlabs.thumbolt.ime

import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.urujlabs.thumbolt.core.Hangul
import com.urujlabs.thumbolt.core.Rows
import com.urujlabs.thumbolt.core.TextTools

/**
 * The one place that talks to the app being typed in. It remembers the text just before the cursor itself, so
 * typing a letter never has to wait for the app to answer a question first.
 */
class Editor(private val connection: () -> InputConnection?) {
    var info: EditorInfo = EditorInfo(); private set
    val tail = StringBuilder()
    /** The start of what stands after the cursor. Our own typing never changes it. */
    var after = ""; private set
    /** False when the app won't tell us what is in the field. Then keys are sent as plain key presses. */
    var knows = false; private set
    var selStart = 0; private set
    var selEnd = 0; private set
    val selecting get() = selStart != selEnd
    private val expected = ArrayDeque<Int>()
    private val hangul = Hangul()
    /** Words taken away by sliding on delete, so sliding back can return them. */
    private val taken = ArrayDeque<String>()
    var ctrl = false; var alt = false
    /** Every edit, for the "what changed" listeners. */
    var onEdit: () -> Unit = {}

    val app: String get() = info.packageName ?: ""
    val field: String get() = "${info.fieldId}/${info.fieldName ?: ""}/${info.inputType and InputType.TYPE_MASK_CLASS}"
    val kind: Rows.Field get() {
        val t = info.inputType; val v = t and InputType.TYPE_MASK_VARIATION
        return when (t and InputType.TYPE_MASK_CLASS) {
            0 -> Rows.Field.RAW
            InputType.TYPE_CLASS_NUMBER -> if (v == InputType.TYPE_NUMBER_VARIATION_PASSWORD) Rows.Field.PASSWORD else Rows.Field.NUMBER
            InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Rows.Field.NUMBER
            else -> when (v) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> Rows.Field.PASSWORD
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Rows.Field.EMAIL
                InputType.TYPE_TEXT_VARIATION_URI -> Rows.Field.URL
                else -> Rows.Field.TEXT
            }
        }
    }
    /** Password fields, and fields where the app asks keyboards to remember nothing (private browsing, secret chats). */
    val secret: Boolean get() = kind == Rows.Field.PASSWORD || info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    /** May anything typed here be learned from or kept? Terminals say nothing about themselves and may be asking for a password. */
    val remembers: Boolean get() = !secret && kind != Rows.Field.RAW
    val numeric get() = (info.inputType and InputType.TYPE_MASK_CLASS) in setOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME)
    /** The app wants no help with words here at all. */
    val noHelp get() = info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
    /** A field for a name, a search or the like: nothing in it should change by itself. The same test Android's own keyboard makes. */
    val noFix: Boolean get() { val t = info.inputType; val auto = t and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT != 0; return !auto && (t and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT || t and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0) }
    /** The app's own speed test. Nothing is learned from its made-up lines, and with help switched off nothing is offered either. */
    val timed get() = info.privateImeOptions == TIMED
    val sentences get() = info.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0
    val multiline get() = info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0

    fun start(i: EditorInfo) {
        info = i; emptied = false; selStart = i.initialSelStart.coerceAtLeast(0); selEnd = i.initialSelEnd.coerceAtLeast(0); expected.clear(); taken.clear(); ctrl = false; alt = false
        val before = if (android.os.Build.VERSION.SDK_INT >= 30) i.getInitialTextBeforeCursor(TAIL, 0) else null
        tail.setLength(0)
        if (before != null) { tail.append(before); knows = true; blind = false; after = (if (android.os.Build.VERSION.SDK_INT >= 30) i.getInitialTextAfterCursor(AFTER, 0) else null)?.toString() ?: "" } else { blind = false; refresh() }
    }

    /** Asks the app what stands before the cursor. Only when something outside moved it. */
    fun refresh() {
        val b = connection()?.getTextBeforeCursor(TAIL, 0); if (b == null && blind) { knows = false; return } // Nothing but our own keys to go by, so that is kept.
        tail.setLength(0); if (b != null) tail.append(b); after = if (b != null) connection()?.getTextAfterCursor(AFTER, 0)?.toString() ?: "" else ""
        knows = b != null && info.inputType != 0; blind = b == null && info.inputType != 0
    }
    /** The app never says what is in this box. [tail] is then what our own keys put there. */
    var blind = false; private set
    /**
     * All of the text, worked out from what is known already and without asking the app, which may be gone by now.
     * [seen] is the text as it was a moment ago and [rest] what stood after the cursor then.
     */
    fun known(seen: String, rest: String): String? {
        if (blind) return tail.toString(); if (!knows) return null
        val from = minOf(selStart, selEnd) - tail.length; val end = if (after.length < AFTER) after else rest
        return if (from <= 0) tail.toString() + end else if (seen.length >= from) seen.substring(0, from) + tail + end else null
    }

    /** Our own keys took the last of the text away, so nobody sent it. */
    var emptied = false; private set
    private fun took() { emptied = knows && tail.isEmpty() && after.isEmpty() && minOf(selStart, selEnd) <= 0 }
    /** Will [moved] say that this was not us? */
    fun foreign(ns: Int, ne: Int) = !(ns == ne && expected.contains(ns)) && !(ns == selStart && ne == selEnd)

    /** Returns true when the cursor was moved by the app or a finger, not by our own typing. */
    fun moved(ns: Int, ne: Int): Boolean {
        val ours = ns == ne && expected.contains(ns)
        if (ours) { while (expected.isNotEmpty() && expected.first() != ns) expected.removeFirst(); if (expected.size > 0) expected.removeFirst() }
        val same = ns == selStart && ne == selEnd
        // While our own letters are still on their way to the app, its older reports must not pull us back.
        if (!ours || expected.isEmpty()) { selStart = ns; selEnd = ne }
        return !ours && !same
    }
    private fun advance(by: Int) { emptied = false; val s = minOf(selStart, selEnd) + by; selStart = s.coerceAtLeast(0); selEnd = selStart; expected.addLast(selStart); if (expected.size > 40) expected.removeFirst() }

    fun type(s: String) {
        val ic = connection() ?: return
        taken.clear()
        if ((ctrl || alt) && s.length == 1) { chord(s[0]); return }
        if (s.length == 1 && hangul.handles(s[0]) && tail.isNotEmpty() && !selecting) {
            val j = hangul.join(tail.last(), s[0])
            if (j != null) { replace(1, j); return }
        }
        ic.commitText(s, 1)
        tail.append(s); trim(); advance(s.length); onEdit()
    }

    /** Puts [with] in place of the last [n] characters as one step, so apps see one change. */
    fun replace(n: Int, with: String) {
        val ic = connection() ?: return
        ic.beginBatchEdit()
        if (n > 0) { if (knows || info.inputType != 0) ic.deleteSurroundingText(n, 0) else repeat(n) { key(KeyEvent.KEYCODE_DEL) } }
        ic.commitText(with, 1)
        ic.endBatchEdit()
        tail.setLength((tail.length - n).coerceAtLeast(0)); tail.append(with); trim()
        advance(with.length - n); onEdit()
    }

    fun delete() {
        val ic = connection() ?: return
        taken.clear()
        if (selecting) { ic.commitText("", 1); advance(0); refresh(); took(); onEdit(); return }
        if (!knows || tail.isEmpty()) { key(KeyEvent.KEYCODE_DEL); if (blind && tail.isNotEmpty()) tail.setLength(tail.length - TextTools.lastPiece(tail)); onEdit(); return }
        hangul.split(tail.last())?.let { replace(1, it); return }
        cut(TextTools.lastPiece(tail))
    }
    private fun cut(n: Int) {
        if (n <= 0) return
        connection()?.deleteSurroundingText(n, 0)
        tail.setLength((tail.length - n).coerceAtLeast(0)); advance(-n)
        if (tail.isEmpty() && selStart > 0) refresh()
        took(); onEdit()
    }

    fun deleteWord() {
        if (selecting) { delete(); return }
        if (!knows || tail.isEmpty()) { key(KeyEvent.KEYCODE_DEL); if (blind && tail.isNotEmpty()) tail.setLength(tail.length - TextTools.lastPiece(tail)); return }
        val n = TextTools.lastWord(tail); taken.addLast(tail.substring(tail.length - n)); cut(n)
    }
    fun restoreWord() { val w = taken.removeLastOrNull() ?: return; val rest = ArrayList(taken); connection()?.commitText(w, 1); tail.append(w); trim(); advance(w.length); taken.clear(); taken.addAll(rest); onEdit() }

    fun move(steps: Int) { repeat(kotlin.math.abs(steps).coerceAtMost(30)) { key(if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT) } }

    fun key(code: Int, meta: Int = 0) {
        val ic = connection() ?: return
        val t = SystemClock.uptimeMillis()
        val m = meta or (if (ctrl) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or (if (alt) KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON else 0)
        ctrl = false; alt = false
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, m, -1, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, m, -1, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
    }
    private fun chord(c: Char) {
        val l = c.lowercaseChar()
        val code = when (l) { in 'a'..'z' -> KeyEvent.KEYCODE_A + (l - 'a'); in '0'..'9' -> KeyEvent.KEYCODE_0 + (l - '0'); '/' -> KeyEvent.KEYCODE_SLASH; '[' -> KeyEvent.KEYCODE_LEFT_BRACKET; ']' -> KeyEvent.KEYCODE_RIGHT_BRACKET; '\\' -> KeyEvent.KEYCODE_BACKSLASH; '-' -> KeyEvent.KEYCODE_MINUS; '=' -> KeyEvent.KEYCODE_EQUALS; else -> 0 }
        if (code != 0) key(code) else { ctrl = false; alt = false; type(c.toString()) }
    }

    /** Puts a pair in place with the cursor between its halves. */
    fun around(open: String, close: String) { val ic = connection() ?: return; val at = minOf(selStart, selEnd) + open.length; ic.beginBatchEdit(); ic.commitText(open + close, 1); ic.setSelection(at, at); ic.endBatchEdit(); tail.append(open); trim(); after = close + after; advance(open.length); onEdit() }
    /** Steps over what already stands there. */
    fun skip(n: Int) { val at = minOf(selStart, selEnd) + n; connection()?.setSelection(at, at); tail.append(after.take(n)); after = after.drop(n); advance(n); onEdit() }
    /** Puts [with] in place of the word around the cursor. */
    fun swapAround(b: Int, a: Int, with: String) { val ic = connection() ?: return; ic.beginBatchEdit(); ic.deleteSurroundingText(b, a); ic.commitText(with, 1); ic.endBatchEdit(); tail.setLength((tail.length - b).coerceAtLeast(0)); tail.append(with); after = after.drop(a); trim(); advance(with.length - b); onEdit() }
    /** The whole text and where it starts, for changes in the middle of it. */
    fun all(): Pair<String, Int>? {
        val ic = connection() ?: return null; val x = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 20000 }, 0)
        if (x?.text != null && x.partialStartOffset <= 0) return x.text.toString() to x.startOffset
        val b = ic.getTextBeforeCursor(10000, 0) ?: return null; return b.toString() + (ic.getSelectedText(0) ?: "") + (ic.getTextAfterCursor(10000, 0) ?: "") to (minOf(selStart, selEnd) - b.length).coerceAtLeast(0)
    }
    /** Makes changes anywhere in the text, last one first so the others stay where they are, and returns to the end of what was being written. */
    fun change(list: List<com.urujlabs.thumbolt.core.Change>, base: Int) {
        val ic = connection() ?: return; var at = maxOf(selStart, selEnd); for (c in list) if (base + c.at + c.was.length <= maxOf(selStart, selEnd)) at += c.now.length - c.was.length
        ic.beginBatchEdit(); for (c in list.asReversed()) { ic.setSelection(base + c.at, base + c.at + c.was.length); ic.commitText(c.now, 1) }; ic.setSelection(at, at); ic.endBatchEdit()
        selStart = at; selEnd = at; expected.clear(); expected.addLast(at); refresh(); onEdit()
    }

    fun menu(id: Int) { if (id == android.R.id.cut) emptied = selecting; connection()?.performContextMenuAction(id) }

    val action: Int get() = if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE else info.imeOptions and EditorInfo.IME_MASK_ACTION
    /** Will the enter key start a new line here? */
    val breaks get() = info.actionLabel == null && (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) && info.inputType != 0 && multiline
    /** When a send, search or done key was last pressed here. */
    var sentAt = -60_000L; private set
    private var sentAs = ""
    private fun pressed() { sentAt = SystemClock.uptimeMillis(); sentAs = tail.takeLast(60).toString() + after }
    /** Is [t] just what stood here when that key was pressed? Then nobody has seen it go yet. The box itself may have been started over since. */
    fun sending(t: String) = SystemClock.uptimeMillis() - sentAt < 2500 && sentAs.isNotEmpty() && t.endsWith(sentAs)
    fun enter(newLine: Boolean) {
        val ic = connection() ?: return
        val a = action
        if (!newLine && info.actionLabel != null && info.actionId != 0) { pressed(); ic.performEditorAction(info.actionId); return }
        if (!newLine && a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED) { pressed(); ic.performEditorAction(a); return }
        if (info.inputType == 0 || !newLine && !multiline) { pressed(); key(KeyEvent.KEYCODE_ENTER); return }
        ic.commitText("\n", 1); tail.append('\n'); trim(); advance(1); onEdit()
    }

    fun wantsCapital(): Boolean {
        val req = info.inputType and (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        if (req == 0 || info.inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT || !knows) return false
        var n = tail.length; while (n > 0 && tail[n - 1] in "“‘«¿¡") n-- // Android itself looks past straight quotes only.
        return TextUtils.getCapsMode(tail, n, req) != 0
    }

    /** All of the text in the field, or null if the app won't say. Never called while letters are being typed. */
    fun whole(): String? {
        val ic = connection() ?: return null
        val e = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 20000 }, 0)
        if (e?.text != null) return e.text.toString()
        val a = ic.getTextBeforeCursor(10000, 0) ?: return null
        return a.toString() + (ic.getSelectedText(0) ?: "") + (ic.getTextAfterCursor(10000, 0) ?: "")
    }

    private fun trim() { if (tail.length > (if (blind) 20000 else TAIL * 3)) tail.delete(0, tail.length - TAIL) }
    companion object { const val TAIL = 256; const val TIMED = "com.urujlabs.thumbolt.timed"; const val AFTER = 48 }
}
