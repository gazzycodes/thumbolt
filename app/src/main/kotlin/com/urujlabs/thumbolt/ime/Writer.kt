package com.urujlabs.thumbolt.ime

import android.os.SystemClock
import com.urujlabs.thumbolt.core.*

/**
 * What happens to words and signs once they are typed: slips are fixed, capitals and spaces are tidied, and words are
 * suggested. Every change is made in one step, shows on the strip, and one press of delete takes it back.
 */
class Writer(private val deck: Deck, private val words: Words) {
    val fixer = Fixer(words)
    private val s get() = deck.settings; private val e get() = deck.editor; private val m get() = deck.memory

    /** The last thing done by itself: [now] stands at the end of the text where [was] would. */
    private class Undo(val now: String, val was: String, val word: String?)
    private var undo: Undo? = null
    /** Put back a moment ago. If the person deletes into it now, it was a slip after all. */
    private var doubt: String? = null
    /** A space that was added for them, so it can make way for a comma. */
    private var added = false
    private var ruleText: String? = null

    /** May this field teach it anything? */
    private val learns get() = s.on("learnWords") && e.remembers
    /** Leave this word alone from now on. In a private field that holds only until it is left, and nothing is written down. */
    private fun keep(w: String, on: Boolean = true) { if (e.remembers) m.keepAsIs(w, on) else here0 = if (on) here0 + w.lowercase() else here0 - w.lowercase(); fixer.never = m.never + here0 }
    private var here0: Set<String> = emptySet()

    /** The switches or the languages changed. */
    fun ready() {
        words.want(s.languages); sweep(); fixer.never = m.never + here0; fixer.own = m.own
        val r = s.text("always", "{}"); if (r != ruleText) { ruleText = r; fixer.always = s.always }
        if (words.mine == null && m.own.isNotEmpty()) words.learn(m.own)
        rules = TidyRules(s.on("autoCaps"), s.on("capWords"), s.on("twoCaps"), s.on("spaceAfter"), s.on("spaceBefore"), deck.lang.code == "fr", deck.lang.hasCase)
        numbers = s.on("numberIdeas"); asks = !s.on("suggestAll"); suggests = s.on("suggest"); nexts = s.on("nextWord"); emoji = s.on("emojiIdeas"); if (emoji) EmojiIdeas.want(deck.context, s.languages); if (deck.strip.barKind == "words" || deck.strip.barKind == "next") clear(); level = levelHere(); gap = gapHere(); tidies = level != Fixer.Level.OFF || !(s.on("fitApp") && code())
    }
    private var rules = TidyRules(); private var numbers = false; private var asks = false; private var suggests = false; private var nexts = false; private var emoji = false; private var tidies = true
    var level = Fixer.Level.GENTLE; private set
    private fun code() = Rows.kind(e.app, e.kind == Rows.Field.RAW).let { it == Rows.Kind.CODE || it == Rows.Kind.TERMINAL }
    private fun levelHere(): Fixer.Level {
        val l = Fixer.Level.valueOf(s.pick("fix").uppercase()); if (l == Fixer.Level.OFF || s.has("fix") || !s.on("fitApp")) return l
        return when (Rows.kind(e.app, e.kind == Rows.Field.RAW)) { Rows.Kind.CODE, Rows.Kind.TERMINAL -> Fixer.Level.OFF; Rows.Kind.MAIL, Rows.Kind.NOTES -> Fixer.Level.FULL; else -> l }
    }
    /** How much surer than a new word a missed space must be, or null where none is put in. With autocorrect off it waits until someone asks for it. */
    private fun gapHere(): Double? {
        val v = s.pick("gapFix"); if (v == "off") return null; if (!s.has("gapFix") && (code() && s.on("fitApp") || s.pick("fix") == "off" && !s.chosen("gapFix"))) return null
        return when (v) { "careful" -> 5.0; "eager" -> 1.0; else -> 3.0 }
    }
    private var gap: Double? = null
    /** Ordinary text, in a field that did not ask to be left alone. */
    val here get() = open && !e.noHelp
    private val open get() = deck.host.writes && deck.catcher == null && e.kind == Rows.Field.TEXT && e.knows
    /** Suggestions only wait to be tapped, so they may also stand where an app asked keyboards for none. */
    private val offers get() = open && (!e.noHelp || !asks && !e.timed)
    /** Fields for names, searches and the like get suggestions, but nothing changes there by itself. */
    val changes get() = here && !e.noFix && level != Fixer.Level.OFF

    fun start() { maybe = null; found = 0; lastCount = ""; recount(); undo = null; swipe = null; swipeBoard = null; here0 = emptySet(); doubt = null; added = false; fixer.fresh(); ready(); clear() }

    // ---- typing

    /** A letter or sign is about to go in. True when this took care of it. */
    fun type(text: String): Boolean {
        val sw = swipe; if (sw != null) { swipe = null; clear(); if (text.isNotEmpty() && e.tail.endsWith(sw.text)) { settled(sw); if (Tidy.letter(text[0]) && text[0] !in "'’" && s.on("swipeSpace") && text.length == 1) { if (!here || !end(" ")) e.type(" "); if (text[0].isLetter() && e.sentences) deck.autoCaps() } } }
        val u = undo; undo = null; doubt = null; if (!here || text.isEmpty()) { added = false; return false }
        val c = text[0]; val t = e.tail; val last = t.lastOrNull(); val wasAdded = added; added = false
        if (Tidy.letter(c) && c != '\'' && c != '’') {
            if (u != null || deck.strip.bar.isNotEmpty() && deck.strip.barKind != "words" && deck.strip.barKind != "next") clear()
            // Straight on after a comma: the space that was meant goes in first.
            if (tidies && rules.spaceAfter && last != null && last in ",!?;" && t.length > 2 && t[t.length - 2].isLetter() && t[t.length - 3].isLetter() && Tidy.plain(run(t))) {
                val up = rules.capitals && rules.casing && last in "!?" && e.sentences; val x = if (up) text.replaceFirstChar { it.uppercase() } else text
                e.type(" $x"); undo = Undo(" $x", text, null); return true
            }
            return false
        }
        if (text.length > 1) return false
        if (!tidies) return false
        val space = last == ' ' && t.length > 1 && (t[t.length - 2].isLetterOrDigit() || t[t.length - 2] in ")\"”’'")
        if (space && wasAdded && c in ",.!?") { e.replace(1, "$c "); added = true; return true }
        if (space && rules.spaceBefore && c in (if (rules.french) ",." else ",.!?")) { e.replace(1, text); undo = Undo(text, " $text", null); return true }
        if (last != null && Tidy.letter(last) && c !in "'’@/_#\\=&+*0123456789" && !c.isDigit()) { if (end(text)) return true }
        return sign(c, last, t)
    }
    /** Quotes, brackets, dots and dashes, for those who want them done. */
    private fun sign(c: Char, last: Char?, t: CharSequence): Boolean {
        val opens = last == null || last.isWhitespace() || last in "([{“‘—–"
        if (s.on("dots") && c == '.' && t.endsWith("..") && !t.endsWith("...")) { e.replace(2, "…"); undo = Undo("…", "...", null); return true }
        if (s.on("dash") && c == '-' && last == '-' && !t.endsWith("--")) { e.replace(1, "—"); undo = Undo("—", "--", null); return true }
        if (s.on("pairs")) {
            if (c in ")]}\"" && e.after.startsWith(c) && c !in "\"" || c == '"' && e.after.startsWith('"')) { e.skip(1); return true }
            val close = when (c) { '(' -> ")"; '[' -> "]"; '{' -> "}"; '"' -> if (opens) (if (s.on("curly")) "”" else "\"") else null; else -> null }
            if (close != null && (e.after.isEmpty() || !e.after[0].isLetterOrDigit())) { val o = if (c == '"' && s.on("curly")) "“" else c.toString(); e.around(o, close); return true }
        }
        if (s.on("curly") && (c == '"' || c == '\'')) { val q = if (c == '"') (if (opens) "“" else "”") else if (opens) "‘" else "’"; e.type(q); undo = Undo(q, c.toString(), null); return true }
        return false
    }
    private fun run(t: CharSequence): String { var i = t.length; while (i > 0 && !t[i - 1].isWhitespace()) i--; return t.subSequence(i, t.length).toString().trimEnd(',', '!', '?', ';') }

    /** Space was pressed. True when this typed it. */
    fun space(): Boolean {
        undo = null; doubt = null; swipe?.let { swipe = null; if (e.tail.endsWith(it.text)) settled(it) }
        if (added) { added = false; if (e.tail.endsWith(" ")) return true }
        if (!here) return false
        return late() || end(" ")
    }

    /** A word ends with [end]. Fixes it if it was a slip, and remembers it. True when the word and its end were typed here. */
    fun end(end: String): Boolean {
        val t = e.tail; val w = Tidy.word(t); if (stray(t, w, end)) return true; if (w.isEmpty() || !here || Tidy.joined(t.getOrNull(t.length - w.length - 1)) || e.after.firstOrNull()?.let { Tidy.letter(it) } == true) { quiet(); return false }
        val rule = if (tidies) fixer.rule(w) else null; val hits = deck.pipe.hits(w); val at = t.length - w.length
        val f = if (rule == null && fixer.fixable(w)) fixer.look(w, hits, if (level == Fixer.Level.FULL) level else Fixer.Level.GENTLE, Tidy.starts(t, at)) else null
        val bar = gap; val apart = if (rule == null && bar != null && here && !e.noFix && end != ".") fixer.spaced(w, f?.takeIf { level != Fixer.Level.OFF }, bar) else null
        val fix = f?.takeIf { apart == null && changes && it.enough(level) }; maybe = if (fix == null && apart == null && f != null && f.sure > 0.9f && end == " ") w to f.text else null; val doubtful = f != null && fix == null && apart == null && f.enough(Fixer.Level.FULL)
        val to = rule ?: fix?.text ?: apart ?: (if (tidies && !e.noFix && rules.casing) fixer.capital(w, rules.words, rules.twoCaps) else null) ?: w
        if (learns && deck.host.writes && (rule == null)) { val glued = to == w && fixer.glued(w); m.word(to, !doubtful && !glued, if (glued) MEANT else 3); if (!doubtful && !glued) pair(t, t.length - w.length, to) }
        fixer.met(to)
        if (to == w) { quiet(); return false }
        e.replace(w.length, to + end); undo = Undo(to + end, w + end, w)
        Trace.note("fix") { "${Trace.text(w)} became ${Trace.text(to)}, ${if (rule != null) "your rule" else if (apart != null) "a missed space" else if (fix != null) "a slip, level $level" else "capitals"}" }
        if (fix != null) { deck.pipe.meant(w, to); fixed++ }
        if (fix != null || rule != null || apart != null) { if (e.remembers) m.fixed(w, to, e.app); showFix(w, to, end, fix?.others ?: emptyList()) } else quiet()
        return true
    }
    /** A word and a full stop could still become an address, so a missed space before one is put in only now that space follows. */
    private fun late(): Boolean {
        val t = e.tail; val bar = gap ?: return false; if (t.length < 5 || t.last() != '.' || e.noFix) return false; val w = Tidy.word(t, t.length - 1); if (w.isEmpty() || Tidy.joined(t.getOrNull(t.length - w.length - 2)) || !fixer.fixable(w) || fixer.rule(w) != null) return false
        val x = fixer.spaced(w, if (level == Fixer.Level.OFF) null else fixer.look(w, null, level), bar) ?: return false
        e.replace(w.length + 1, "$x. "); undo = Undo("$x. ", "$w. ", w); if (learns) m.word(x); if (e.remembers) m.fixed(w, x, e.app); Trace.note("fix") { "${Trace.text(w)} became ${Trace.text(x)}, a missed space" }; showFix(w, x, ". ", emptyList()); return true
    }
    /** like.separate, with the full stop hit on its very edge while space was meant. Only between two everyday words, and never in what looks like an address. */
    private fun stray(t: CharSequence, w: String, end: String): Boolean {
        val at = t.length - w.length - 1; if (gap == null || !here || e.noFix || w.length < 2 || at < 2 || t[at] != '.' || w.lowercase() in ENDINGS) return false; val b = Tidy.word(t, at)
        if (b.length < 2 || Tidy.joined(t.getOrNull(at - b.length - 1)) || !w[0].isLowerCase() || !fixer.isKnown(b, 1e-5) || !fixer.isKnown(w, 1e-5) || !deck.pipe.brushed(w.length)) return false
        e.replace(w.length + 1, " $w$end"); undo = Undo(" $w$end", ".$w$end", null); if (learns) { m.word(w); m.followed(b, w) }; fixer.met(w); quiet(); Trace.note("fix") { "a full stop hit beside the space bar became a space" }; return true
    }
    private val ENDINGS = setOf("com", "in", "net", "org", "io", "co", "me", "app", "dev", "info", "uk", "us", "de", "fr", "it", "is", "to", "so", "do", "at", "be", "my", "go", "no", "am", "as", "by", "tv", "ai", "me", "page", "site", "shop", "online", "store", "live", "news", "blog", "cloud", "link", "one", "world", "life", "today", "space", "tech", "pro", "name", "work", "works", "zip", "doc", "text", "log", "md", "py", "sh")
    var fixed = 0; private set
    private var swept = false
    /** Once after each start: words that are really two whose space was missed go out of what was learned, unless they kept coming back. */
    private fun sweep() {
        if (swept || !words.ready || !deck.host.writes) return; swept = true; val own = HashMap(m.own); val never = HashSet(m.never)
        COUNTER.execute { val f = Fixer(words); f.own = own; f.never = never; val bad = try { own.keys.filter { own[it]!! < MEANT && f.glued(it) } } catch (_: Exception) { emptyList() }; if (bad.isNotEmpty()) deck.soon({ m.unsure(bad); words.learn(m.own); fixer.own = m.own; Trace.note("words") { "${bad.size} run together, no longer learned" } }, 0) }
    }
    /** A likely slip that was left as it stands, and what it may have been. */
    private var maybe: Pair<String, String>? = null
    /** Remembers that this word came right after the one before it in the same sentence. */
    private fun pair(t: CharSequence, at: Int, what: String) { if (at < 2 || t[at - 1] != ' ') return; var b = Tidy.word(t, at - 1); for (x in what.split(' ')) { if (b.isNotEmpty()) m.followed(b, x); b = x } }
    /** An emoji went in: remember after which word. */
    fun usedEmoji(x: String) { undo = null; if (deck.strip.barKind == "emoji") clear(); if (!here || !e.remembers || !s.on("learnWords")) return; val t = e.tail.trimEnd(' '); val b = Tidy.word(t); if (b.length > 1) m.followed(b, x) }

    /** Delete was pressed. True when it only took back what had been done by itself. */
    fun delete(): Boolean {
        val w = swipe; swipe = null; if (w != null && e.tail.endsWith(w.text) && !e.selecting) { e.replace(w.text.length, w.was); clear(); Trace.note("swipe") { "taken back" }; return true }
        val u = undo; undo = null; added = false
        if (u != null && s.on("undoFix") && e.tail.endsWith(u.now) && !e.selecting) {
            e.replace(u.now.length, u.was); if (u.word != null) { keep(u.word); doubt = u.word; m.fixes.firstOrNull { it.typed == u.word }?.let { m.dropFix(it) } }
            Trace.note("fix") { "taken back with delete: ${Trace.text(u.was)}" }; clear(); return true
        }
        val x = doubt; if (x != null && !e.tail.endsWith(" ") && Tidy.word(e.tail).equals(x, true)) { keep(x, false); doubt = null }
        if (deck.strip.barKind != "words" && deck.strip.barKind != "next") clear()
        return false
    }

    // ---- swiping
    /** The word a finger just drew, until it is settled by what comes next. [was] stood there before. */
    private class Swiped(var text: String, val was: String, val x: Float, val y: Float, val hand: Int)
    private var swipe: Swiped? = null
    private val swiper = Swiper(words); private val early = Swiper(words); private var swipeBoard: Board? = null; @Volatile private var asking = false; @Volatile private var going = 0
    /** Swiping works in ordinary text, in any language that has a word list or where enough own words are known. */
    val swipes get() = open && (s.on("swipe") || deck.swipesHere) && !code()
    private fun aim(b: Board) { if (swipeBoard !== b) { swipeBoard = b; swiper.board(b, deck.model); early.board(b, deck.model) } }
    /** [typed] is the letter the finger landed on, already written. True when a word took its place. */
    fun swiped(way: Trail, typed: String, key: Key): Boolean {
        going++; onWay = null; val t = e.tail; val t0 = System.nanoTime(); if (!swipes || !t.endsWith(typed)) return false; aim(deck.board); swiper.own = m.own
        val head = Tidy.word(t.subSequence(0, t.length - typed.length)); val end = t.length - typed.length - head.length - 1; val prev = if (end > 0 && t[end] == ' ') Tidy.word(t, end).lowercase() else ""
        val after = m.after(prev).associate { it.first.lowercase() to it.second }; val other = fixer.mixOther.coerceAtLeast(0.02f)
        // Letters tapped right before may be the start of the same word.
        var from = head; var l = if (head.isEmpty()) emptyList() else swiper.read(way, 4, head.lowercase(), after, other, raw = true).filter { it.fit < FITS }
        val alone = swiper.read(way, 4, "", if (head.isEmpty()) after else m.after(head).associate { it.first.lowercase() to it.second }, other, raw = true).filter { it.fit < FITS && it.text.length > 1 }
        // Or they are a word of their own, and its space was forgotten. Both are weighed.
        if (l.isEmpty() || alone.isNotEmpty() && alone[0].score + fixer.chance(head) * Swiper.TRUST > l[0].score) { from = ""; l = alone }
        Trace.note("swipe") { "${way.length.toInt()} keys long, ${(System.nanoTime() - t0) / 1000} µs, ${swiper.steps} steps: ${Trace.list(l.map { it.text })}, fit ${l.firstOrNull()?.fit}" }
        if (l.isEmpty()) return false
        val sign = t.getOrNull(t.length - typed.length - head.length - 1); val behind = head.isEmpty() && s.on("swipeSpace") && sign != null && sign in ".,!?;:)…"
        val apart = head.isNotEmpty() && from.isEmpty() || behind; val first = (if (from.isNotEmpty()) from else typed).let { if (behind && sign in ".!?…" && e.sentences && rules.capitals && rules.casing) it.uppercase() else it }; val loud = deck.pipe.shift == Shift.LOCK || first.length > 1 && first.all { it.isUpperCase() }
        val words = l.map { fixer.dress(it.text, first, loud) }.map { if (loud) it else natural(it, first) }.distinct(); val best = words[0]
        undo = null; doubt = null; added = false; e.replace(from.length + typed.length, (if (apart) " " else "") + best); swipe = Swiped(best, if (apart) "" else from, 0f, 0f, 0)
        if (apart && head.isNotEmpty() && here && learns) m.word(head)
        offerSwipes(words, best); return true
    }
    private fun offerSwipes(all: List<String>, now: String) {
        deck.hold(later); val l = all.filter { it != now }.take(3).map { x -> Strip.Item("word", x, null, say = "Word $x") { val w = swipe; if (w != null && e.tail.endsWith(w.text)) { e.replace(w.text.length, x); w.text = x; offerSwipes(all, x); deck.host.edited() } } }
        val i = if (emoji) EmojiIdeas.of(now, m.after(now)).let { a -> a.take(1).map { idea(it, now, a) } } else emptyList(); if (l.isEmpty() && i.isEmpty()) clear() else deck.strip.offer("swipe", l + i)
    }
    /** It was kept, so the letters it began with were meant. */
    private fun settled(w: Swiped) { if (!here && learns) m.word(w.text) }
    /** While the finger is still on its way: the likeliest word so far, worked out beside the typing, and once more when it comes to rest. */
    fun swiping(way: Trail, now: Long) { if (way.length < 1.5f || !swipes) return; onWay = way; if (!planned) { planned = true; deck.soon(peep, 90) } }
    private var onWay: Trail? = null; private var planned = false
    private val peep = Runnable { planned = false; val way = onWay ?: return@Runnable
        if (asking) { planned = true; again(); return@Runnable }; aim(deck.board); asking = true; val t = Trail().apply { for (i in 0 until way.n) add(way.x[i], way.y[i]) }; val id = going; val own = m.own; val other = fixer.mixOther.coerceAtLeast(0.02f); val first = e.tail.lastOrNull()?.toString() ?: ""
        COUNTER.execute { val l = try { early.own = own; early.read(t, 3, "", emptyMap(), other, raw = true).filter { it.fit < FITS }.map { it.text } } catch (_: Exception) { emptyList() }; asking = false
            if (l.isNotEmpty()) deck.soon({ if (going == id && first.isNotEmpty()) deck.strip.offer("swipe", l.map { x -> fixer.dress(x, first, false).let { Strip.Item("word", it, null, say = "Word $it") {} } }) }, 0) } }
    private fun again() { deck.soon(peep, 60) }

    // ---- what the strip offers
    private fun quiet() { clear() }
    fun clear() { deck.hold(later); if (deck.strip.bar.isNotEmpty()) deck.strip.offer("", emptyList()) }
    private val later = Runnable { waits = 0; suggest() }
    /** Since when something typed has been waiting to be looked at. */
    private var waits = 0L
    /** After each change of the text. Words are looked up only once the thumbs rest for a moment, so fast typing never pays for it. */
    fun typed() {
        recount(); if (deck.strip.barKind == "emoji") clear(); if (!(suggests || nexts || emoji || numbers) || !offers) return; deck.hold(later); val last = e.tail.lastOrNull(); val k = deck.strip.barKind; val now = SystemClock.uptimeMillis()
        // Very fast typing never rests, so every now and then it is looked at all the same.
        if (last != null && (Tidy.letter(last) || last == ' ' || last.isDigit() || last in "=%+/") && k != "fix" && k != "all") { if (waits == 0L || now - waits > 1200) waits = now; deck.soon(later, (if (k == "words") 45L else 90L).coerceAtMost((waits + 260 - now).coerceAtLeast(12))) } else { waits = 0; if (k == "words" || k == "next") clear() }
    }
    private fun idea(x: String, w: String, all: List<String>) = Strip.Item("^$x", x, null, say = "Emoji $x") { emojiFor(x, w, all) }
    /**
     * An emoji that was offered for [w], a word or a number. While that is still being typed the emoji takes its place.
     * Once a space was pressed the word is there to stay, and the emoji goes behind it. Or always one of the two, as the person likes.
     */
    private fun emojiFor(x: String, w: String, all: List<String>) {
        if (e.remembers) { m.usedEmoji(x); if (learns) m.followed(w, x) }; undo = null; added = false; swipe = null; val t = e.tail; val gap = if (t.endsWith(" ")) " " else ""
        // One more letter may have come in since it was offered.
        val b = t.subSequence(0, t.length - gap.length); val now = Tidy.word(b).takeIf { it.startsWith(w) } ?: Numbers.at(b).takeIf { it.startsWith(w) }
        val swap = now != null && !e.selecting && when (s.pick("emojiPut")) { "swap" -> true; "add" -> false; else -> gap.isEmpty() }
        if (swap) { val was = now + gap; e.replace(was.length, x); undo = Undo(x, was, null); moreEmoji(x, now!!, was, all) } else { e.type(if (gap.isEmpty() && t.isNotEmpty()) " $x" else x); moreEmoji(x, w, null, all) }
        Trace.note("offer") { "an emoji " + if (swap) "in place of ${Trace.text(now!!)}" else "behind it" }; deck.host.edited(); deck.autoCaps()
    }
    /** Right after an emoji: the word it replaced, to put back, and the same or another one to go with it. */
    private fun moreEmoji(x: String, w: String, was: String?, all: List<String>) {
        deck.hold(later); val back = if (was == null) null else Strip.Item("back", w, "undo-2", strong = true, say = "Put back $w") { if (e.tail.endsWith(x)) { undo = null; e.replace(x.length, was); clear(); deck.host.edited(); deck.autoCaps() } }
        deck.strip.offer("emoji", listOfNotNull(back) + (listOf(x) + all).distinct().map { y -> Strip.Item("^$y", y, null, say = "Emoji $y") { if (e.remembers) m.usedEmoji(y); undo = null; if (e.tail.endsWith(x)) e.type(y); moreEmoji(y, w, null, all); deck.host.edited() } })
    }
    private fun numberEmoji(t: String) = (m.after(t).filter { it.second > 1 && EmojiIdeas.isEmoji(it.first) }.map { it.first } + Numbers.emoji(t)).distinct().take(2)
    /** Between two words: what this person tends to write next, and an emoji for the word just written. */
    private fun next() {
        val t = e.tail; val w = Tidy.word(t, t.length - 1); val k = deck.strip.barKind
        if (w.isEmpty() && emoji && !code() && e.after.firstOrNull()?.isWhitespace() != false) { val n = Numbers.at(t.subSequence(0, t.length - 1)); val a = if (n.isEmpty()) emptyList() else numberEmoji(n); if (a.isNotEmpty()) { deck.strip.offer("next", a.map { idea(it, n, a) }); return } }
        if (w.isEmpty() || t.length < 2 || t[t.length - 2] == ' ' || Tidy.joined(t.getOrNull(t.length - w.length - 2)) || e.after.firstOrNull()?.let { !it.isWhitespace() } == true) { if (k == "words" || k == "next") clear(); return }
        val f = m.after(w); val l = ArrayList<Strip.Item>()
        // The word just written may have been something else, only not surely enough to change it unasked.
        val alt = maybe?.takeIf { it.first == w }?.second ?: if (suggests) fixer.split(w)?.takeIf { it.lowercase() !in s.muted } else null
        if (alt != null) l += Strip.Item("word", alt, null, say = "Word $alt") { if (e.tail.endsWith("$w ")) { undo = null; e.replace(w.length + 1, "$alt "); undo = Undo("$alt ", "$w ", w); if (learns) for (x in alt.split(' ')) m.word(x); clear(); deck.host.edited(); deck.autoCaps(); typed() } }
        if (nexts) for ((x, n) in f) if (n > 1 && l.size < 3 && !EmojiIdeas.isEmoji(x) && x.lowercase() !in s.muted) l += Strip.Item("word", x, null, say = "Word $x") { if (e.tail.endsWith("$w ")) { undo = null; e.type("$x "); added = true; if (learns) { m.word(x); m.followed(w, x) }; fixer.met(x); clear(); deck.host.edited(); deck.autoCaps(); typed() } }
        if (emoji) EmojiIdeas.of(w, f).let { a -> for (x in a) l += idea(x, w, a) }
        if (l.isEmpty()) { if (k == "words" || k == "next") clear() } else deck.strip.offer("next", l)
    }
    private fun suggest() {
        if (swipe != null) return
        if (e.tail.endsWith(" ") && offers) { next(); return }
        if (offers && e.tail.isNotEmpty() && !Tidy.letter(e.tail.last()) || offers && Numbers.at(e.tail).isNotEmpty()) { number(); return }
        val w = Tidy.word(e.tail); if (!offers || w.isEmpty()) Trace.note("offer") { "nothing: " + if (!offers) "this field wants no help" else "no word" }; val t0 = System.nanoTime(); if (!offers || w.isEmpty() || Tidy.joined(e.tail.getOrNull(e.tail.length - w.length - 1)) || e.after.firstOrNull()?.let { Tidy.letter(it) } == true) { if (deck.strip.barKind == "words") clear(); return }
        if (!words.ready && tries++ < 40) deck.soon(later, 150) else if (words.ready) tries = 0 // Right after the phone starts the words are still being read.
        val l = if (suggests) fixer.suggest(w, deck.pipe.hits(w), 3).map { natural(it, w) }.distinct().filter { it.lowercase() !in s.muted }.let { l -> val x = fixer.split(w); if (x == null || x.lowercase() in s.muted) l else (listOf(x) + (l - x)).take(3) } else emptyList(); val i = if (emoji) EmojiIdeas.of(w, m.after(w)) else emptyList()
        Trace.note("offer") { "for ${Trace.text(w)}: ${Trace.list(l)}, ${i.size} emoji, ${(System.nanoTime() - t0) / 1000} µs${if (!words.ready) ", words still loading" else ""}" }
        if (l.isEmpty() && i.isEmpty()) { if (deck.strip.barKind == "words" || deck.strip.barKind == "next") clear(); return }
        deck.strip.offer("words", l.map { x -> Strip.Item("word", x, null, say = "Word $x") { pick(w, x) } } + i.map { idea(it, w, i) })
    }
    private var tries = 0
    /** A number was typed: a sum, a time, or an emoji for it. */
    private fun number() {
        val t = Numbers.at(e.tail); val k = deck.strip.barKind; val l = ArrayList<Strip.Item>()
        if (t.isNotEmpty() && !code() && e.after.firstOrNull()?.isDigit() != true) {
            if (numbers) { Numbers.sum(t)?.let { r -> l += Strip.Item("word", r, "calculator", say = "Word $r") { if (e.tail.endsWith(t)) { undo = null; e.type(r); clear(); deck.host.edited() } } }
                for (x in Numbers.times(t, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), !android.text.format.DateFormat.is24HourFormat(deck.context))) l += Strip.Item("word", x, null, say = "Word $x") { if (e.tail.endsWith(t)) { undo = null; e.replace(t.length, "$x "); added = true; clear(); deck.host.edited(); deck.autoCaps() } } }
            if (emoji) numberEmoji(t).let { a -> for (x in a) l += idea(x, t, a) }
        }
        Trace.note("offer") { "for a number, ${t.length} long: ${l.size}" }
        if (l.isEmpty()) { if (k == "words" || k == "next") clear() } else deck.strip.offer("next", l)
    }
    /** Names keep the capitals this person gives them. */
    private fun natural(x: String, typed: String): String { if (typed[0].isUpperCase()) return x; val a = m.words[x] ?: 0; val c = x.replaceFirstChar { it.uppercase() }; return if ((m.words[c] ?: 0) > a * 3 + 2) c else x }
    private fun pick(w: String, x: String) { if (!e.tail.endsWith(w)) return; undo = null; e.replace(w.length, "$x "); added = true; if (learns) { m.word(x); val t = e.tail; pair(t, t.length - x.length - 1, x) }; fixer.met(x); clear(); deck.host.edited(); deck.autoCaps(); typed() }
    private fun showFix(w: String, to: String, end: String, others: List<String>) {
        deck.hold(later); fun swap(x: String, keep: Boolean) { if (e.tail.endsWith(to + end)) { undo = null; e.replace(to.length + end.length, x + end); if (keep) { keep(w) }; m.fixes.firstOrNull { it.typed == w }?.let { m.dropFix(it) }; clear(); deck.host.edited() } }
        deck.strip.offer("fix", listOf(Strip.Item("back", w, "undo-2", strong = true, say = "Put back $w") { swap(w, true) }) + others.take(2).map { x -> Strip.Item("other", x, null, say = "Change to $x") { swap(x, false) } })
    }

    /** The cursor was put somewhere by a finger. On a word, the strip shows what can be done with it. */
    fun moved() {
        recount(); if (SystemClock.uptimeMillis() < calmUntil) return
        undo = null; doubt = null; added = false; swipe = null; deck.pipe.forget(); clear()
        if (!here || !s.on("tapWord") || e.selecting) return
        val b = Tidy.word(e.tail); var n = 0; while (n < e.after.length && Tidy.letter(e.after[n])) n++; val a = e.after.substring(0, n).trimEnd('\'', '’'); val w = b + a; if (w.length < 2 || b.isEmpty() && e.tail.isNotEmpty() && !e.tail.last().isWhitespace() || Tidy.joined(e.tail.getOrNull(e.tail.length - b.length - 1))) return
        val out = ArrayList<Strip.Item>(); fun put(x: String, learn: Boolean = true) { if (e.tail.endsWith(b) && e.after.startsWith(a)) { calmUntil = SystemClock.uptimeMillis() + 350; e.swapAround(b.length, a.length, x); if (learn && learns) m.word(x); clear(); deck.host.edited() } }
        val was = m.fixes.firstOrNull { it.text == w }
        if (was != null) out += Strip.Item("back", "You typed ${was.typed}", "undo-2", strong = true, say = "Put back ${was.typed}") { keep(was.typed); m.dropFix(was); put(was.typed, false) }
        for (x in fixer.near(w, 3)) if (x != was?.typed) out += Strip.Item("other", x, null, say = "Change to $x") { put(x) }
        val low = w.lowercase(); val kept = low in fixer.never
        out += Strip.Item("never", if (kept) "Never changed" else "Never change", "ban", on = kept, say = "Never change $w") { keep(w, !kept); moved() }
        out += Strip.Item("always", "Always turn into…", "arrow-right-left", say = "Always turn $w into") { deck.host.act("page:rule:$w") }
        deck.strip.offer("tap", out)
    }
    private var calmUntil = 0L

    // ---- the whole message at once
    /** How many things Fix it all would change. The strip shows it only when there is something. */
    var found = 0; private set
    private var lastCount = ""
    private val counting = Runnable { count() }
    /** Looked at only after the thumbs have rested for a while, and away from the thread that types and draws. */
    private fun recount() {
        if (e.tail.isEmpty() && e.after.isEmpty()) { deck.hold(counting); lastCount = ""; show(0); return } // Sent or deleted: there is nothing left to fix, and that shows at once.
        deck.hold(counting); deck.soon(counting, 450)
    }
    /** The button has a place of its own on the strip wherever there is something it could do. */
    val canFix get() = open && !e.timed && (e.multiline || !e.noFix) && "!fixAll" in Rows.forField(e.app, e.kind, s::row)
    fun count() {
        if (!canFix || !words.ready) { show(0); return }
        val (t, _) = e.all() ?: return show(0); if (t == lastCount) return; lastCount = t; if (t.isBlank()) return show(0)
        val r = whole(); val own = HashMap(m.own); val never = HashSet(fixer.never); val always = HashMap(fixer.always); val from = (t.length - 3000).coerceAtLeast(0)
        COUNTER.execute { val f = Fixer(words); f.own = own; f.never = never; f.always = always; val n = try { Tidy.all(t, f, r, from).size } catch (_: Exception) { 0 }; deck.soon({ if (lastCount == t && deck.strip.barKind != "all") show(n) }, 0) }
    }
    private fun show(n: Int) { if (found != n) { found = n; deck.strip.refresh() } }
    private var done: List<Change>? = null; private var doneText = ""
    /** Fixes everything in the message, or takes that back if it was just done. */
    fun fixAll() {
        val d = done; if (d != null && deck.strip.barKind == "all") { putBack(d); return }
        if (!deck.host.writes || deck.catcher != null || e.kind != Rows.Field.TEXT || !e.knows) { tell("Not in this kind of field"); return }
        val (t, base) = e.all() ?: return tell("This app doesn't let me read the text"); if (t.isBlank()) return tell("Nothing here yet")
        if (!words.ready) return tell("Words are still loading, try again")
        val from = if (e.selecting) minOf(e.selStart, e.selEnd) - base else 0; val to = if (e.selecting) maxOf(e.selStart, e.selEnd) - base else t.length
        val c = Tidy.all(t, fixer, whole(), from.coerceAtLeast(0), to.coerceAtMost(t.length)); if (c.isEmpty()) return tell("Nothing to fix")
        Trace.note("fixall") { "${c.size} changes in ${t.length} letters" }; found = 0; make(c, base); done = c; doneText = Tidy.apply(t, c); offerAll(c, base)
    }
    /** What one tap on Fix it all does is the person's own choice. */
    private fun whole() = TidyRules(s.on("allCaps"), s.on("allNames"), s.on("allTwo"), s.on("allAfter"), s.on("allBefore"), deck.lang.code == "fr", deck.lang.hasCase, s.on("allGaps"), s.on("allQuotes"), s.on("allDots"), s.on("allDash"), s.on("allStop"), s.on("allSplit"), Fixer.Level.valueOf(s.pick("allSpell").uppercase()))
    private fun make(c: List<Change>, base: Int) { undo = null; added = false; calmUntil = SystemClock.uptimeMillis() + 600; e.change(c, base); deck.host.edited() }
    private fun offerAll(c: List<Change>, base: Int) {
        deck.strip.offer("all", listOf(Strip.Item("putAll", "${c.size} fixed. Put back", "undo-2", strong = true, say = "Put all back") { putBack(c) }) + c.filter { it.was.isNotBlank() && it.now.isNotBlank() }.take(20).map { x ->
            Strip.Item("one", "${x.was.trim()} → ${x.now.trim()}", null, say = "Put back ${x.was.trim()}") {
                val i = c.indexOf(x); val r = Tidy.back(c)[i]; val now = e.all()
                if (now != null && now.first == doneText) { make(listOf(r), now.second); val left = c.filterIndexed { k, _ -> k != i }; done = left; doneText = Tidy.apply(doneText, listOf(r)); if (x.was.all { it.isLetter() }) { keep(x.was) }; if (left.isEmpty()) clear() else offerAll(left, base) } else clear() } } + Strip.Item("allSet", "What it fixes", "settings", say = "Choose what Fix it all does") { deck.host.act("page:fixall") })
    }
    private fun putBack(c: List<Change>) { val now = e.all(); if (now != null && now.first == doneText) make(Tidy.back(c), now.second); done = null; clear() }
    private fun tell(x: String) { deck.strip.offer("say", listOf(Strip.Item("say", x, "circle-help", say = x) { clear() })); deck.soon(later2, 1800) }
    /** The moment was marked. Sending it is one more tap, now or later. */
    fun odd() {
        deck.hold(later); deck.hold(later2); if (!Trace.on) return
        deck.strip.offer("odd", listOf(Strip.Item("sendRecord", "Marked. Send it", "share-2", strong = true, say = "Send the record", close = { clear() }) { clear(); deck.host.act("sendRecord") }, Strip.Item("record", "What's in it", "info", say = "What is in the record") { deck.host.act("page:record") }))
        deck.soon(later3, 12_000)
    }
    private val later3 = Runnable { if (deck.strip.barKind == "odd") clear() }
    companion object { /** Two words written as one count as meant only after this many times. */ const val MEANT = 6; /** More trouble than this for each letter, and the finger drew no word. */ private const val FITS = 2.6f; private val COUNTER by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "count").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } } }; /** For tests. */ fun settle() { COUNTER.submit { }.get() } }
    private val later2 = Runnable { if (deck.strip.barKind == "say") clear() }
}
