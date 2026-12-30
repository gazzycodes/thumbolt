package com.urujlabs.thumbolt.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * The only place typed or copied text is ever kept: small files inside the app's own locked storage. They are
 * left out of cloud backups, forgotten after a few days, and never written for password or private fields.
 */
class Memory(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    /**
     * [how]: 0 left unsent, 1 the app still has it itself, 2 it went away and nobody can say how, 3 the person deleted it,
     * 4 it was sent. The last two are kept for an hour only. [asked]: offered once and left alone. [id]: one writing, however often it changes.
     */
    class Draft(val app: String, val field: String, val text: String, val at: Long, val how: Int = 0, val asked: Boolean = false, val id: Long = at) {
        fun with(h: Int = how, a: Boolean = asked, f: String = field) = Draft(app, f, text, at, h, a, id)
        /** Not sent, as far as anyone knows. */
        val open get() = how < DELETED
    }
    class Copy(val text: String, val at: Long, val pinned: Boolean, val from: String)

    var drafts: List<Draft> = emptyList(); private set
    var copies: List<Copy> = emptyList(); private set
    var recentEmoji: List<String> = emptyList(); private set
    /** Words this person uses, as they write them, with how often. Ones starting with ? looked like slips and don't count yet. */
    val words = HashMap<String, Int>()
    /** The same without capitals, for deciding what is a real word. */
    val own = HashMap<String, Int>()
    /** Words that were changed once and put back: never to be changed again. */
    var never: Set<String> = emptySet(); private set
    /** What this person puts after a word: other words, or emoji. Only pairs with a count, never whole sentences. */
    private val follow = LinkedHashMap<String, HashMap<String, Int>>(); private var followNew = false
    fun followed(before: String, by: String) {
        if (before.length !in 1..24 || by.length !in 1..24) return; val k = before.lowercase(); val m = follow.remove(k) ?: HashMap(); follow[k] = m; m[by] = (m[by] ?: 0) + 1; followNew = true
        if (m.size > 12) m.remove(m.minByOrNull { it.value }!!.key); if (follow.size > 4000) follow.remove(follow.keys.first())
    }
    fun after(w: String): List<Pair<String, Int>> = follow[w.lowercase()]?.entries?.sortedByDescending { it.value }?.map { it.key to it.value } ?: emptyList()
    val pairs get() = follow.size
    class Fixed(val typed: String, val text: String, val app: String, val at: Long)
    var fixes: List<Fixed> = emptyList(); private set
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "keep").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }

    fun load(draftDays: Float, copyDays: Float) {
        dir.mkdirs(); loaded = true
        drafts = array("drafts").mapNotNull { try { Draft(it.getString("a"), it.optString("f"), it.getString("t"), it.getLong("w"), it.optInt("k"), it.optBoolean("o"), it.optLong("i", it.getLong("w"))) } catch (_: Exception) { null } }
        // What was being written when the keyboard was stopped in the middle of it.
        try { val o = JSONObject(read("now")); val d = Draft(o.getString("a"), o.optString("f"), o.getString("t"), o.getLong("w"), 0, false, o.getLong("i")); if (drafts.none { it.id == d.id && it.at >= d.at }) { put(d); held = true; saveDrafts() } else write("now", "") } catch (_: Exception) { }
        lastId = drafts.maxOfOrNull { it.id } ?: 0L
        keepers = read("keepers").lines().filter { it.isNotBlank() }.toSet()
        copies = array("copies").mapNotNull { try { Copy(it.getString("t"), it.getLong("w"), it.optBoolean("p"), it.optString("a")) } catch (_: Exception) { null } }
        recentEmoji = read("emoji").split(' ').filter { it.isNotEmpty() }
        words.clear(); for (l in read("words").lineSequence()) { val i = l.lastIndexOf('\t'); if (i > 0) l.substring(i + 1).toIntOrNull()?.let { n -> val k = l.substring(0, i); if (' ' in k) { for (x in k.removePrefix("?").split(' ')) if (x.length > 1) words.merge(x, n, Int::plus) } else words.merge(k, n, Int::plus) } }
        own.clear(); for ((w, n) in words) if (w[0] != '?') own.merge(w.lowercase(), n, Int::plus)
        follow.clear(); for (l in read("follow").lineSequence()) { val p = l.split('\t'); if (p.size > 2) follow[p[0]] = HashMap<String, Int>().also { m -> for (i in 1 until p.size - 1 step 2) p[i + 1].toIntOrNull()?.let { n -> m[p[i]] = n } } }
        never = read("never").lines().filter { it.isNotBlank() }.toSet()
        fixes = array("fixes").mapNotNull { try { Fixed(it.getString("t"), it.getString("x"), it.optString("a"), it.getLong("w")) } catch (_: Exception) { null } }
        tidy(draftDays, copyDays)
    }
    fun tidy(draftDays: Float, copyDays: Float) {
        val now = clock()
        val d = drafts.filter { now - it.at < if (it.open) (draftDays * DAY).toLong() else HOUR }; if (d.size != drafts.size) { drafts = d; saveDrafts() }
        val f = fixes.filter { now - it.at < 7 * DAY }; if (f.size != fixes.size) { fixes = f; saveFixes() }
        val c = copies.filter { it.pinned || now - it.at < copyDays * DAY }; if (c.size != copies.size) { copies = c; saveCopies() }
    }

    private var lastId = 0L
    fun newId(): Long { lastId = max(clock(), lastId + 1); return lastId }
    /** The writing that goes on in the box right now, or 0. */
    var writing = 0L
    /**
     * Keeps [text] as writing number [id]. While it goes on ([ends] false) only that one text is put on the disk, in a small
     * file of its own, so it costs next to nothing and is there even if the phone goes dark in the middle of a word.
     */
    fun keepDraft(app: String, field: String, text: String, id: Long = newId(), ends: Boolean = true) {
        if (text.trim().length < 2) return
        val d = Draft(app, field, text.take(20000), clock(), 0, drafts.any { it.id == id && it.asked && it.text == text || it.app == app && it.text == text && it.asked }, id); put(d)
        if (ends) saveDrafts() else { val s = JSONObject().put("a", d.app).put("f", d.field).put("t", d.text).put("w", d.at).put("i", d.id).toString(); held = true; write("now", s) }
    }
    private var held = false
    /** Growing the same text updates its draft instead of piling up copies of it. Another text never pushes one out, however alike they begin. */
    private fun put(d: Draft) {
        val t = d.text.trim(); val rest = drafts.filterNot { it.id == d.id || it.app == d.app && (it.text.trim() == t || it.field == d.field && it.how != DELETED && t.startsWith(it.text.trim())) }
        var room = 300_000; var n = 0; drafts = (listOf(d) + rest).filter { room -= it.text.length; (room > 0 || it === d) && n++ < 60 }
    }
    /** What became of writing number [id], which last read [text]. Short things that were sent or deleted are not worth keeping even for the hour. */
    fun ended(id: Long, app: String, field: String, text: String, how: Int) {
        val t = text.trim(); val had = drafts.firstOrNull { it.id == id }; val twin = { x: Draft -> x.id == id || x.app == app && x.text.trim() == t }
        if (how == SENT || how == DELETED) { drafts = drafts.filterNot(twin); if (t.length >= 12) drafts = listOf(Draft(app, field, text.take(20000), clock(), how, true, id)) + drafts }
        else if (t.length >= 2) put(Draft(app, field, text.take(20000), had?.at ?: clock(), how, had?.asked ?: false, id))
        saveDrafts()
    }
    fun dropDraft(d: Draft) { drafts = drafts.filter { it !== d }; saveDrafts() }
    /** Boxes whose app keeps unsent text by itself, one for each chat perhaps. There an empty box means another chat, so nothing is offered in it. */
    var keepers: Set<String> = emptySet(); private set
    /** The app has the text itself. It stays in the list, only it is no longer offered as lost. Gives the number of that writing, or 0 when there is none like it. */
    fun settled(app: String, field: String, text: String): Long {
        val t = text.trim(); val d = drafts.firstOrNull { it.app == app && it.field == field && it.open && it.text.trim() == t } ?: drafts.firstOrNull { it.app == app && it.open && it.text.trim() == t } ?: return 0
        if (d.how != 1 || d.field != field) swap(d, d.with(h = 1, f = field))
        val k = "$app\t$field"; if (k !in keepers) { keepers = (keepers + k).toList().takeLast(200).toSet(); val s = keepers.joinToString("\n"); write("keepers", s) }; return d.id
    }
    private fun swap(d: Draft, n: Draft) { drafts = drafts.map { if (it === d) n else it }; saveDrafts() }
    /** Offered, and not wanted. It stays in the list and is not offered again. */
    fun asked(d: Draft) { drafts.firstOrNull { it.at == d.at && it.text == d.text }?.let { if (!it.asked) swap(it, it.with(a = true)) } }
    /** The box is empty again although nobody left the app: sent, most likely. */
    fun vanished(app: String, field: String) { drafts.firstOrNull { it.app == app && it.field == field && it.how == 0 }?.let { swap(it, it.with(h = MAYBE)) } }
    /** The writing the person left last, while this is the first box they come back to in that app. Then an empty box has lost it, whatever the app does otherwise. */
    var back = 0L
    fun draftFor(app: String, field: String): Draft? { val keeps = "$app\t$field" in keepers; return drafts.firstOrNull { it.app == app && it.field == field && it.how == 0 && !it.asked && clock() - it.at < DAY && it.id != writing && (!keeps || it.id == back) } }

    fun keepCopy(text: String, from: String, at: Long = clock()) {
        if (text.isBlank()) return
        val old = copies.firstOrNull { it.text == text }
        var room = 40
        copies = (listOf(Copy(text.take(50000), at, old?.pinned ?: false, from)) + copies.filter { it !== old }).filter { it.pinned || room-- > 0 }
        saveCopies()
    }
    fun pin(c: Copy, on: Boolean) { copies = copies.map { if (it === c) Copy(c.text, c.at, on, c.from) else it }; saveCopies() }
    fun dropCopy(c: Copy) { copies = copies.filter { it !== c }; saveCopies() }
    fun clearCopies() { copies = copies.filter { it.pinned }; saveCopies() }
    fun clearDrafts() { held = true; drafts = emptyList(); saveDrafts() }

    fun usedEmoji(e: String) { recentEmoji = (listOf(e) + recentEmoji.filter { it != e }).take(40); val s = recentEmoji.joinToString(" "); write("emoji", s) }

    fun fixed(typed: String, text: String, app: String) { fixes = (listOf(Fixed(typed, text, app, clock())) + fixes.filter { it.typed != typed || it.text != text }).take(60); fixesNew = true }
    private var fixesNew = false
    fun dropFix(f: Fixed) { fixes = fixes.filter { it !== f }; saveFixes() }
    fun clearFixes() { fixes = emptyList(); saveFixes() }
    fun keepAsIs(w: String, on: Boolean = true) { val k = w.lowercase(); never = if (on) never + k else never - k; val s = never.joinToString("\n"); write("never", s) }
    fun dropWord(w: String) { words.remove(w); follow.remove(w.lowercase()); for (m in follow.values) m.remove(w); followNew = true; own.clear(); for ((x, n) in words) if (x[0] != '?') own.merge(x.lowercase(), n, Int::plus); saveWords() }

    /** What was written after [a] at least twice, most often first. */
    fun habits(): List<Triple<String, String, Int>> = follow.entries.flatMap { (a, m) -> m.entries.filter { it.value > 1 }.map { Triple(a, it.key, it.value) } }.sortedByDescending { it.third }
    fun forgetPair(a: String, b: String) { follow[a]?.let { it.remove(b); if (it.isEmpty()) follow.remove(a) }; followNew = true; saveWords() }
    fun forgetWords() { words.clear(); own.clear(); follow.clear(); followNew = true; saveWords() }

    /** [sure] is false for a word that looks like a slip nobody fixed. It becomes one of theirs only after it keeps coming back. */
    fun word(w: String, sure: Boolean = true, back: Int = 3) {
        if (' ' in w) { for (x in w.split(' ')) if (x.isNotEmpty()) word(x, sure, back); return }
        val k = w.trim('.', ',', '!', '?', ':', ';', '"', '(', ')', '\'', '’')
        if (k.length !in 2..24 || k.any { it.isDigit() || it == '@' || it == '/' }) return
        if (!sure && k !in words) { val q = "?" + k.lowercase(); val n = (words[q] ?: 0) + 1; if (n < 6) { words[q] = n; return }; words.remove(q); words[k] = back - 1; own.merge(k.lowercase(), back - 1, Int::plus) }
        words[k] = (words[k] ?: 0) + 1; own.merge(k.lowercase(), 1, Int::plus)
        if (words.size > 6000) { val cut = words.values.sorted()[2000]; words.entries.removeIf { it.value <= cut }; own.clear(); for ((x, n) in words) if (x[0] != '?') own.merge(x.lowercase(), n, Int::plus) }
    }
    /** These turned out not to be words. They keep their count, but it no longer makes them one, and nothing is offered after them. */
    fun unsure(l: Collection<String>) {
        val bad = l.toSet(); for ((x, n) in words.entries.filter { it.key[0] != '?' && it.key.lowercase() in bad }.map { it.key to it.value }) { words.remove(x); val q = "?" + x.lowercase(); words[q] = max(words[q] ?: 0, n.coerceAtMost(5)) }
        for (x in bad) own.remove(x); for (x in bad) follow.remove(x); for (m in follow.values) m.keys.removeAll { it.lowercase() in bad }; followNew = true; saveWords()
    }
    fun saveWords() { val s = words.entries.joinToString("\n") { it.key + "\t" + it.value }; write("words", s); if (followNew) { followNew = false; val f = follow.entries.joinToString("\n") { (k, m) -> k + "\t" + m.entries.joinToString("\t") { it.key + "\t" + it.value } }; write("follow", f) }; if (fixesNew) { fixesNew = false; saveFixes() } }
    fun forgetAll() { held = false; writing = 0L; back = 0L; drafts = emptyList(); copies = emptyList(); recentEmoji = emptyList(); words.clear(); own.clear(); never = emptySet(); fixes = emptyList(); follow.clear(); keepers = emptySet(); for (n in listOf("now", "keepers", "follow", "drafts", "copies", "emoji", "words", "never", "fixes", "touch", "next")) { writer.execute { file(n).delete() } } }

    fun read(name: String): String = try { file(name).readText() } catch (_: Exception) { "" }
    private var loaded = false
    /** Nothing is written before the phone was unlocked for the first time. */
    fun write(name: String, s: String) { if (!loaded) return; writer.execute { try { dir.mkdirs(); val t = File(dir, "$name.tmp"); t.writeText(s); t.renameTo(file(name)) } catch (_: Exception) { } } }
    fun flush() { writer.submit { }.get() }

    private fun file(n: String) = File(dir, "$n.txt")
    private fun array(n: String): List<JSONObject> = try { JSONArray(read(n)).let { a -> List(a.length()) { a.getJSONObject(it) } } } catch (_: Exception) { emptyList() }
    private fun saveDrafts() { val now = held; held = false; val s = JSONArray(drafts.map { JSONObject().put("a", it.app).put("f", it.field).put("t", it.text).put("w", it.at).put("k", it.how).put("o", it.asked).put("i", it.id) }).toString(); write("drafts", s); if (now) write("now", "") }
    private fun saveCopies() { val s = JSONArray(copies.map { JSONObject().put("t", it.text).put("w", it.at).put("p", it.pinned).put("a", it.from) }).toString(); write("copies", s) }
    private fun saveFixes() { val s = JSONArray(fixes.map { JSONObject().put("t", it.typed).put("x", it.text).put("a", it.app).put("w", it.at) }).toString(); write("fixes", s) }
    companion object { const val DAY = 86_400_000L; const val HOUR = 3_600_000L; const val MAYBE = 2; const val DELETED = 3; const val SENT = 4 }
}
