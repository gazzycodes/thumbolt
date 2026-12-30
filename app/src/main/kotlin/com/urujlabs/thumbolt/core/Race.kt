package com.urujlabs.thumbolt.core

import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * Follows someone typing a given line. After every key it finds the likeliest way the two belong together, so one
 * missed space or one letter too many is one mistake, and not a wrong mark on everything behind it.
 */
class Race(val line: String) {
    enum class Mark { AHEAD, RIGHT, WRONG, MISSED }
    /** A word that is not as it should be, what stands there instead, and what is wrong with it in plain words. */
    class Slip(val want: String, val got: String, val why: String)

    val marks = Array(line.length) { Mark.AHEAD }
    /** What was typed too much, right before each letter of the line. */
    val extra = arrayOfNulls<String>(line.length + 1)
    private val at = CharArray(line.length)
    /** How far the line has been typed. */
    var reached = 0; private set
    private var typed = ""; private var ok = BooleanArray(0)
    private val rows = ArrayList<IntArray>()

    // What went through the fingers, corrected or not.
    var presses = 0; private set
    var hits = 0; private set
    var deleted = 0; private set
    private val touched = LinkedHashSet<Int>()

    private val starts = ArrayList<Int>().apply { for (i in line.indices) if (line[i] != ' ' && (i == 0 || line[i - 1] == ' ')) add(i) }
    val words get() = starts.size
    private fun end(w: Int): Int { var e = starts[w]; while (e < line.length && line[e] != ' ') e++; return e }
    private fun wordAt(i: Int): Int { var w = 0; while (w + 1 < starts.size && starts[w + 1] <= i) w++; return w }

    init { rows += IntArray(line.length + 1) { it * MISS } }

    private fun cost(a: Char, b: Char) = when { a == b -> 0; a == ' ' || b == ' ' -> 150; a.lowercaseChar() == b.lowercaseChar() -> 60; else -> 100 }

    /** Everything typed so far. */
    fun look(now: String) {
        var same = 0; val most = min(now.length, typed.length); while (same < most && now[same] == typed[same]) same++
        val gone = typed.length - same; val new = now.length - same; if (gone == 0 && new == 0) return
        while (rows.size > same + 1) rows.removeAt(rows.size - 1)
        val n = line.length
        for (i in same + 1..now.length) { val p = rows[i - 1]; val r = IntArray(n + 1) { FAR }; if (i <= REACH) r[0] = i * MORE
            for (j in maxOf(1, i - REACH)..min(n, i + REACH)) r[j] = min(p[j - 1] + cost(now[i - 1], line[j - 1]), min(p[j] + MORE, r[j - 1] + MISS)); rows += r }
        typed = now; trace()
        if (gone > new) deleted += gone - new
        // A longer change is a word put in at once, or one that was changed. Only what is new in it counts.
        if (new > 0) { val from = if (gone > 0 && new >= gone) same + gone - minOf(gone, new - 1).coerceAtLeast(0) else same
            for (i in from until now.length) { presses++; if (ok[i]) hits++ else touched += wordAt(min(where(i), n - 1)) } }
    }
    private var spot = IntArray(0)
    private fun where(i: Int) = spot[i]
    private fun trace() {
        marks.fill(Mark.AHEAD); extra.fill(null); val t = typed.length; ok = BooleanArray(t); spot = IntArray(t); var j = 0; val last = rows[t]; for (k in 0..line.length) if (last[k] < last[j] || last[k] == last[j] && abs(k - t) <= abs(j - t)) j = k
        reached = j; var i = t
        while (i > 0 || j > 0) {
            val r = rows[i]; val c = r[j]
            if (i > 0 && j > 0 && rows[i - 1][j - 1] + cost(typed[i - 1], line[j - 1]) == c) { i--; j--; at[j] = typed[i]; spot[i] = j; ok[i] = typed[i] == line[j]; marks[j] = if (ok[i]) Mark.RIGHT else Mark.WRONG }
            else if (i > 0 && rows[i - 1][j] + MORE == c) { i--; spot[i] = j; extra[j] = typed[i] + (extra[j] ?: "") }
            else { j--; marks[j] = Mark.MISSED }
        }
    }

    val right get() = marks.count { it == Mark.RIGHT }
    /** Words a minute, from right letters only. Five letters are a word, as everywhere. */
    fun speed(ms: Long) = if (ms < 400) 0f else (right - 1).coerceAtLeast(0) * 12000f / ms
    /** Of all letters typed, how many were right at once. */
    val accuracy get() = if (presses == 0) 100f else 100f * hits / presses

    /** Words that were wrong for a moment and are right now. */
    fun mended(): List<String> { val bad = (0 until words).filter { slip(it) != null }.toSet(); return touched.filter { it !in bad }.sorted().map { line.substring(starts[it], end(it)).trim(*SIGNS) }.filter { it.isNotEmpty() }.distinct() }
    fun slips(): List<Slip> = (0 until words).mapNotNull { slip(it) }
    private fun slip(w: Int): Slip? {
        val a = starts[w]; val b = end(w); val want = line.substring(a, b); if (a >= reached && marks[a] == Mark.AHEAD) return Slip(want, "", "left out")
        val got = StringBuilder(); var bad = false; var short = false
        for (i in a..b) { val x = extra[i]; if (x != null) { got.append(x); bad = true }
            if (i < b) when (marks[i]) { Mark.RIGHT -> got.append(at[i]); Mark.WRONG -> { got.append(at[i]); bad = true }; Mark.MISSED -> bad = true; Mark.AHEAD -> { bad = true; short = true } } }
        // The space behind it belongs to this word.
        fun gone(x: Int) = (starts[x] until end(x)).all { marks[it] == Mark.MISSED || marks[it] == Mark.AHEAD }
        if (b < line.length && !gone(w) && !gone(w + 1) && (marks[b] == Mark.MISSED || marks[b] == Mark.WRONG)) { val next = line.substring(starts[w + 1], end(w + 1)); val g = got.toString(); return if (bad) Slip(want, g, "wrong, and no space after it") else if (marks[b] == Mark.MISSED) Slip("$want $next", g + next, "space left out") else Slip("$want $next", g + at[b] + next, "${name(at[b])} in place of the space") }
        if (!bad) return null; val g = got.toString(); if (g.isBlank()) return Slip(want, "", "left out"); return Slip(want, g, why(want, g, a, b, short))
    }
    private fun why(want: String, g: String, a: Int, b: Int, short: Boolean): String {
        if (g == want) return "wrong"; if (g.replace(" ", "") == want) return if (g.trim() == want) "one space too many" else "a space inside it"
        if (g.equals(want, true)) return if (want.count { it.isUpperCase() } > g.count { it.isUpperCase() }) "capital left out" else "capital where none belongs"
        val off = (a until b).filter { marks[it] != Mark.RIGHT }; val more = (a..b).mapNotNull { extra[it] }.joinToString("")
        if (off.size == 1 && more.isEmpty()) { val i = off[0]; val c = line[i]; if (marks[i] == Mark.WRONG) return "${name(at[i])} in place of ${name(c)}"; return "${name(c)} left out" }
        if (off.isEmpty() && more.length == 1) return "one ${if (more[0].isLetter()) "${more[0]} " else name(more[0]) + " "}too many"
        if (g.length == want.length && off.size == 2 && more.isEmpty() && off[1] == off[0] + 1 && at[off[0]] == line[off[1]] && at[off[1]] == line[off[0]]) return "${line[off[0]]} and ${line[off[1]]} swapped"
        return if (short) "not finished" else "wrong"
    }

    /** What is wrong right now, about the last mistake that still stands. Empty when all is well. */
    fun now(): String {
        for (i in reached downTo 0) {
            extra[i]?.let { x -> return if (x.isBlank()) "One space too many" else "Too much: $x" }
            if (i > 0) when (marks[i - 1]) {
                Mark.WRONG -> { val c = line[i - 1]; val t = at[i - 1]; return if (c == ' ') "A space goes here, you typed ${name(t)}" else if (t == ' ') "Space too early, ${name(c)} was next" else if (c.lowercaseChar() == t.lowercaseChar()) (if (c.isUpperCase()) "Capital ${c} here" else "Small $c here") else "${name(t).replaceFirstChar { it.uppercase() }.let { if (t.isLetter()) t.toString() else it }} in place of ${name(c)}" }
                Mark.MISSED -> { val c = line[i - 1]; val w = wordAt((i - 1).coerceAtMost(line.length - 1)); return if (c == ' ') "Space missing after ${line.substring(starts[w], end(w))}" else "${if (c.isLetterOrDigit()) c.toString() else name(c).replaceFirstChar { it.uppercase() }} missing in ${line.substring(starts[w], end(w))}" }
                else -> {}
            }
        }
        return ""
    }

    private val lastWord get() = starts.last()
    /** Is the last word begun? From here on a space, enter or a rest ends it. */
    val nearEnd get() = reached > lastWord
    /** What is still to come at the very end, such as a full stop. */
    fun left(): String { val l = line.substring(reached); return if (l.length == 1 && !l[0].isLetterOrDigit()) name(l[0]).replaceFirstChar { it.uppercase() } + " still to come" else "" }
    /** Is it over with this key? */
    fun over(): Boolean {
        if (typed.isEmpty()) return false; if (typed.length > line.length + 12) return true
        if (reached == line.length && marks.last() == Mark.RIGHT && extra[line.length] == null && (lastWord until line.length).all { marks[it] == Mark.RIGHT && extra[it] == null }) return true
        return false
    }
    /** A space or enter in the last word says: that was it. It is no letter of the line and counts for nothing. */
    fun closes(now: String) = nearEnd && reached >= line.length - 3 && now.length == typed.length + 1 && now.last().isWhitespace() && now.startsWith(typed)

    /** It is over: what never came is left out for good. */
    fun close() { for (i in marks.indices) if (marks[i] == Mark.AHEAD) marks[i] = Mark.MISSED }

    companion object {
        private const val MISS = 101; private const val MORE = 101; private const val FAR = 1_000_000; private const val REACH = 60
        private val SIGNS = ".,!?;:\"()'".toCharArray()
        private val NAMES = mapOf(' ' to "space", '.' to "full stop", ',' to "comma", '?' to "question mark", '!' to "exclamation mark", '\'' to "apostrophe", '’' to "apostrophe", '"' to "quote mark", ':' to "colon", ';' to "semicolon", '-' to "hyphen", '(' to "bracket", ')' to "bracket", '\n' to "enter")
        fun name(c: Char) = NAMES[c] ?: c.toString()
    }
}

/** Finds something to type that holds exactly what the person asked for: no comma when punctuation is off, no digit when numbers are. */
object RaceText {
    class Want(val words: Boolean, val marks: Boolean, val caps: Boolean, val digits: Boolean, val level: String, val length: String, val lang: String = "en")
    private val used = ArrayDeque<String>()
    fun goal(length: String) = when (length) { "short" -> 9; "long" -> 50; else -> 25 }

    fun make(w: Want, pool: List<String> = emptyList(), r: Random = Random.Default): String = if (w.words) words(w, pool.ifEmpty { WORDS[w.level]!! }, r) else lines(w, r)

    private fun fits(l: String, w: Want) = w.marks || l.none { it == '\'' || it == '-' } && !BETWEEN.containsMatchIn(l)
    private fun lines(w: Want, r: Random): String {
        val plain = LINES[w.level]!!.filter { fits(it, w) }; val num = NUMBERS[w.level]!!.filter { fits(it, w) }; val out = ArrayList<String>(); var n = 0; val goal = goal(w.length)
        while (n < goal - 2) { val from = if (w.digits && (out.isEmpty() || out.size % 2 == 0)) num else plain; val free = from.filter { it !in out }.ifEmpty { from }; val x = free.filter { it !in used }.ifEmpty { free }.random(r)
            out += x; used += x; while (used.size > 24) used.removeFirst(); n += x.count { it == ' ' } + 1; if (w.length == "short") break }
        if (w.digits && w.length != "short") out.shuffle(r)
        return clean(out.joinToString(" "), w)
    }
    private fun clean(s: String, w: Want): String { var x = if (w.marks) s else s.filter { it.isLetterOrDigit() || it == ' ' || Character.getType(it) in 6..8 }.replace(Regex(" +"), " ").trim(); if (!w.caps) x = x.lowercase(); return x }

    private fun words(w: Want, pool: List<String>, r: Random): String {
        val goal = goal(w.length).coerceAtLeast(10); val b = StringBuilder(); var start = true; var last = ""; var since = 0
        for (i in 0 until goal) {
            var x = if (w.digits && (i % 6 == 3 || i > 0 && r.nextInt(9) == 0)) r.nextInt(1, listOf(10, 100, 1000, 10000).random(r)).toString() else { var y: String; var tries = 0; do y = pool.random(r) while (y == last && tries++ < 5); y }
            last = x; if (w.caps && x[0].isLetter() && (start || !w.marks && r.nextInt(7) == 0)) x = x.replaceFirstChar { it.uppercase() }; if (x[0].isLetter()) start = false; since++
            if (b.isNotEmpty()) b.append(' '); b.append(x)
            if (w.marks) { if (i == goal - 1) b.append('.') else if (since > 4 && r.nextInt(5) == 0) { b.append(listOf('.', '.', '?', '!').random(r)); start = true; since = 0 } else if (since > 1 && r.nextInt(6) == 0) b.append(',') }
        }
        return b.toString()
    }

    private val BETWEEN = Regex("\\d[.,:]\\d|[%$]")
    private fun l(s: String) = s.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
    val LINES = mapOf(
        "easy" to l("""
            We went to the park and sat in the sun for a while.
            The cat is on the bed and the dog is by the door.
            Can you call me when you get home?
            I like my tea hot and my toast warm.
            She said yes, so we can go now.
            It was a good day and we had a lot of fun.
            Put the red cup next to the blue one.
            Do you want to eat here or take it home?
            He has a new bike and he rides it to work.
            The shop is open until nine, so take your time.
            My friend lives near the lake with two old dogs.
            We can walk there, it is not far at all.
            I will be there soon, please wait for me.
            The bus was late but the ride was nice.
            Look at the moon, it is so big tonight!
            Is this your bag or is it mine?
            They made soup and we ate it with bread."""),
        "normal" to l("""
            The train was late again, so we walked along the river and talked about nothing in particular.
            Can you send me the address once more? I deleted the message by mistake.
            She keeps a jar of odd buttons on the shelf and knows the story of every one of them.
            Let's meet at six near the old cinema, and please bring the charger you borrowed last week.
            Nobody expected the smallest shop on the street to have the longest line outside.
            I will finish the first part tonight and leave the rest for tomorrow morning.
            The rain stopped just as we found the umbrella at the bottom of the bag.
            Thanks for waiting, the meeting ran long and my phone was on silent the whole time.
            There is a small bakery behind the station that sells out before most people wake up.
            Have you tried turning it off and on again, or should I come over and take a look?
            The garden looked tired in August, but one good storm brought everything back.
            We painted the kitchen yellow, and now even Monday mornings feel a little lighter.
            Please leave the keys with the neighbour, she is home until late in the evening.
            It took three tries to park the car, and of course everybody was watching.
            The film was too long, but the music alone was worth the ticket.
            If the weather holds, we could take the early boat and be back for dinner.
            Someone left a book on the bench with a note inside: read me, then pass me on."""),
        "hard" to l("""
            Although the committee had promised transparency, its quarterly summary raised more questions than it answered.
            The archaeologist brushed away centuries of sediment; beneath it lay an exquisitely preserved mosaic.
            "Precision," she whispered, "is merely patience wearing a very expensive wristwatch."
            Quantum mechanics is counterintuitive: particles behave like waves until somebody insists on looking.
            His handwriting (barely legible at the best of times) deteriorated whenever inspiration struck.
            An unforeseen discrepancy in the calibration rendered every subsequent measurement questionable.
            The lighthouse keeper's vocabulary was extraordinary, yet he rarely spoke above a murmur.
            Bureaucracy flourishes wherever responsibility is distributed and accountability evaporates.
            Rhythm, syncopation and silence: the percussionist treated all three with equal reverence.
            Zigzagging through the bazaar, the courier juggled six packages, a phone and a lukewarm espresso.
            The hypothesis was elegant, plausible and, unfortunately, contradicted by every experiment.
            Photosynthesis, fermentation, crystallization: ordinary kitchens conceal extraordinary chemistry.
            Whether through negligence or optimism, nobody had rehearsed the evacuation procedure.
            Her acknowledgement was characteristically brief; the silence afterwards was considerably longer.
            The orchestra's conductor paused, adjusted his cufflinks and dismissed the entire brass section."""))
    val NUMBERS = mapOf(
        "easy" to l("""
            I have 2 cats and 3 dogs at home.
            We need 12 eggs and 4 cups of milk.
            The bus is number 48 and it comes at 9.
            She is 7 and her brother is 10.
            Can you bring 5 more plates, or maybe 6?
            It is 30 steps to the top and 30 back down.
            He ran 5 miles in 45 minutes.
            Our seats are 21 and 22, right by the door."""),
        "normal" to l("""
            The flight leaves at 6:45, so we should be at gate 32 by 6 at the latest.
            Flat 14 is on the 3rd floor, just past the lift.
            About 250 people signed up, but only 180 of them came.
            The recipe says 350 grams of flour, 2 eggs and 75 grams of sugar.
            We drove 420 miles in 2 days and stopped at least 9 times for coffee.
            My locker is number 1073, and yes, I have forgotten the code twice.
            The old bridge opened in 1936 and still carries 9000 cars a day.
            Page 212 is missing, so the story jumps straight to chapter 18.
            Room 5 fits 40 chairs, and room 8 fits almost 65."""),
        "hard" to l("""
            Between 1987 and 2014 the observatory catalogued 48291 asteroids, roughly 1788 every year.
            The invoice totals 13650, including 2275 for transportation and 940 for insurance.
            Approximately 71 percent of the 3640 respondents abandoned the questionnaire after question 29.
            Laboratory 407 recorded 98.6 degrees at 11:52, then 101.3 degrees at 12:17.
            Serial number 7750318 was manufactured in 1994; only 260 comparable instruments survive.
            The marathon's 26.2 miles attracted 15873 participants from 64 countries.
            Combination 38, 17, 52 opens the archive; combination 83, 71, 25 triggers the alarm.
            Compartment 19 accommodates 136 kilograms, whereas compartment 20 withstands 485."""))
    private fun w(s: String) = s.trim().split(Regex("\\s+"))
    val WORDS = mapOf(
        "easy" to w("""the and you that was for are with they this have from one had word but what some can out other were all your when use how said each she which their time will way about many then them would like so these her long make thing see him two has look more day could go come did my no most who over know than call first may down side been now find any new work part take get place made live where after back little only round man year came show every good give our under name very through just form much great think say help low line before turn cause same mean differ move right boy old too does tell set three want air well also play small end put home read hand port large spell add even land here must big high such follow act why ask men change went light kind off need house try us again animal point mother world near build self earth father"""),
        "normal" to w("""answer basket better bottle bridge bright button camera candle carpet castle center change circle coffee colour common corner cotton country covers creek dinner doctor during early engine enough evening family farmer finger flower forest friend future garden gentle ground guitar happen harbour honest hundred island jacket journey kitchen ladder letter listen little market matter middle minute mirror moment monkey morning mountain narrow nature nothing number office orange paper pencil people pepper picture planet pocket possible present pretty problem purple question quick rabbit really record remember ribbon river safety school season second shadow shoulder silver simple single sister slowly smooth something spring square station story street strong summer sunday sweater switch table teacher thunder ticket together tomorrow travel twelve umbrella under village visit voice water weather weekend whisper window winter wonder yellow yesterday"""),
        "hard" to w("""accommodate acknowledge acquaintance aesthetic algorithm ambiguous anonymous apparatus archaeology architecture atmosphere awkward beautifully boulevard bureaucracy camouflage catastrophe chronological circumference coincidence colleague comfortable conscience conscientious consequence curriculum deliberately deteriorate dictionary discipline efficiency eloquent embarrass encyclopedia enthusiasm environment equilibrium exaggerate exhausted extraordinary fascinating fluorescent friction gauge gorgeous guarantee handkerchief hierarchy hypothesis hypnotize illuminate imagination independent indigenous infrastructure instantaneous jeopardy kaleidoscope knowledge labyrinth lieutenant luxurious magnificent maintenance manoeuvre meticulous miscellaneous mischievous molecule mortgage mysterious necessary neighbourhood nevertheless obscure occasionally occurrence onomatopoeia parallel perpendicular perseverance phenomenon philosophy physically possession precipitation privilege psychology questionnaire quizzical reconnaissance rhythm saxophone schedule silhouette simultaneous sophisticated spontaneous strengthen subconscious surveillance synchronize technique temperature thoroughly tranquil unanimous unprecedented vacuum vegetable vigorous vocabulary xylophone yacht zealous zigzag"""))
}
