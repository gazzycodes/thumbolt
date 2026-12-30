package com.urujlabs.thumbolt.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** What only belongs in versions that are still being tried out. */
object Trial {
    /**
     * The problem recorder: a flag above the keys, its page, and the record itself. It must be false in any version for a
     * store. With false, none of it is built in, and `-Pstore` refuses to build while this says true.
     */
    const val RECORDER = true
}

/**
 * Remembers what the keyboard did in the last hours of use, so that "that was odd" can be looked into afterwards. It stays on the
 * phone until the person shares it. Without [words] it holds only what kind of key was hit and how long words were, and
 * from private fields it never holds anything.
 */
object Trace {
    @Volatile var on = false; private set
    @Volatile var words = false; private set
    /** Set while a private field is in use: then nothing is noted. */
    @Volatile var hush = false
    /** Numbers, codes and commands stay out even with words allowed. */
    @Volatile var mask = false
    private const val MOST = 260_000L; const val HOURS = 24
    private var dir: File? = null; private val waiting = ArrayList<String>(); private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "record").apply { priority = Thread.MIN_PRIORITY } }
    /** For tests: how many lines were noted, and what noting them cost. */
    var count = 0; private set

    fun setup(folder: File?, on: Boolean, words: Boolean) {
        if (!Trial.RECORDER) return
        val less = this.words && !words; dir = folder; this.words = words
        if (this.on && !on || less) erase()
        this.on = on && folder != null
    }
    inline fun note(kind: String, private: Boolean = false, what: () -> String) { if (Trial.RECORDER && on && (!hush || private)) add(kind, what()) }
    fun add(kind: String, what: String) { synchronized(waiting) { count++; waiting += "${System.currentTimeMillis()}\t$kind\t${what.replace('\n', ' ')}"; if (waiting.size > 1500) flush() } }
    /** A piece of someone's text: the text itself only if they allowed that, else how long it is. */
    fun text(t: CharSequence?): String = if (t == null) "none" else if (words && !mask) "“$t”" else "${t.length} long"
    fun list(l: List<String>): String = l.joinToString(", ", "[", "]") { text(it) }
    fun key(t: String): String = if (words && !mask) "“$t”" else when { t.isEmpty() -> "nothing"; t[0].isLetter() -> "letter"; t[0].isDigit() -> "digit"; t[0].isWhitespace() -> "space"; t[0] in ".,!?'\"-" -> "“$t”"; else -> "sign" }

    private fun take(): List<String> = synchronized(waiting) { ArrayList(waiting).also { waiting.clear() } }
    /** Written only when the keyboard goes away, after the last frame. */
    fun flush() { if (!Trial.RECORDER || !on) return; val l = take(); val d = dir; if (l.isNotEmpty() && d != null) writer.execute { save(d, l) } }
    fun flushNow() { val l = take(); val d = dir; if (l.isNotEmpty() && d != null) save(d, l) }
    @Synchronized private fun save(d: File, l: List<String>) { try { d.mkdirs(); val f = File(d, "now"); if (f.length() > MOST) { val o = File(d, "before"); o.delete(); f.renameTo(o) }; f.appendText(l.joinToString("\n", postfix = "\n")) } catch (_: Exception) { } }
    fun erase() { take(); val d = dir ?: return; writer.execute { wipe(d) } }
    @Synchronized private fun wipe(d: File) { d.listFiles()?.forEach { it.delete() } }
    /** Old lines leave by themselves, also when nobody shares anything. */
    fun tidy(now: Long = System.currentTimeMillis()) { val d = dir ?: return; writer.execute { trim(d, now) } }
    @Synchronized private fun trim(d: File, now: Long) { for (n in listOf("before", "now")) { val f = File(d, n); if (!f.exists()) continue; val l = f.readLines(); val k = l.filter { fresh(it, now) }; if (k.size < l.size) { if (k.isEmpty()) f.delete() else f.writeText(k.joinToString("\n", postfix = "\n")) } }; d.listFiles()?.forEach { if (it.name.startsWith("shot-") && now - it.lastModified() > HOURS * 3600_000L) it.delete() } }
    private fun fresh(l: String, now: Long) = (l.substringBefore('\t').toLongOrNull() ?: 0) > now - HOURS * 3600_000L
    fun settle() { try { writer.submit { }.get() } catch (_: Exception) { } }

    @Synchronized fun lines(now: Long = System.currentTimeMillis()): List<String> { val d = dir ?: return emptyList(); flushNow(); return listOf("before", "now").flatMap { n -> File(d, n).takeIf { it.exists() }?.readLines() ?: emptyList() }.filter { fresh(it, now) } }
    val marks: Int get() = lines().count { it.split('\t').getOrNull(1) == "ODD" }
    fun shot(): File? = dir?.let { it.mkdirs(); it.listFiles { f -> f.name.startsWith("shot-") }?.sortedBy { f -> f.name }?.dropLast(2)?.forEach { f -> f.delete() }; File(it, "shot-${System.currentTimeMillis()}") }
    /** One file with everything in it: what the phone and the setup are, what was marked, what happened, and pictures of the keys. */
    fun report(head: String): File? {
        val d = dir ?: return null; val l = lines(); val t = SimpleDateFormat("MMM d HH:mm:ss.SSS", Locale.US)
        fun nice(x: String): String { val p = x.split('\t', limit = 3); return "${t.format(Date(p[0].toLongOrNull() ?: 0))}  ${p.getOrElse(1) { "" }.padEnd(7)} ${p.getOrElse(2) { "" }}" }
        val out = StringBuilder("Keyboard record, made ${t.format(Date())}. ${if (words) "It holds the words that were typed." else "It holds no typed words, only how long they were."}\n\n").append(head).append("\n\nMARKED\n")
        l.filter { "\tODD\t" in it }.forEach { out.append(nice(it)).append('\n') }; out.append("\nWHAT HAPPENED\n"); l.forEach { out.append(nice(it)).append('\n') }
        d.listFiles { f -> f.name.startsWith("shot-") }?.sortedBy { it.name }?.forEach { out.append("\nPICTURE ${nice(it.name.drop(5) + "\tPICTURE\t")}\n").append(java.util.Base64.getMimeEncoder(120, "\n".toByteArray()).encodeToString(it.readBytes())).append('\n') }
        return try { File(d, "keyboard-record.txt").apply { writeText(out.toString()) } } catch (_: Exception) { null }
    }
}
