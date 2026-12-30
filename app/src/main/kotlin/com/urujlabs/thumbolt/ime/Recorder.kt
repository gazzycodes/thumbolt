package com.urujlabs.thumbolt.ime

import android.app.ActivityManager
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.View
import com.urujlabs.thumbolt.core.*
import java.io.File
import java.io.FileOutputStream

/** The parts of the problem recorder that need Android. */
object Recorder {
    private fun folder(c: Context) = File(c.noBackupFilesDir, "record")
    /** Follows the switches. Until the phone is unlocked nothing is recorded. */
    fun ready(c: Context, s: Settings, open: Boolean) { if (Trial.RECORDER) Trace.setup(if (open) folder(c) else null, open && s.flagOr("recorder", true), s.flagOr("recordWords", false)) }
    fun button(s: Settings) = Trial.RECORDER && Trace.on && s.flagOr("recordButton", true)

    private var watching = false
    /** The keyboard process began. Why did the one before it end? And should this one end badly, it is written down first. */
    fun begun(c: Context) {
        if (!Trial.RECORDER || !Trace.on) return; Trace.tidy(); Trace.note("start") { "keyboard ${version(c)} on Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})" }
        if (!watching) {
            watching = true; val was = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e -> try { if (Trace.on) { Trace.add("CRASH", story(e)); Trace.flushNow() } } catch (_: Throwable) { }; was?.uncaughtException(t, e) }
            if (Build.VERSION.SDK_INT >= 30) try { for (x in (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getHistoricalProcessExitReasons(null, 0, 5)) Trace.note("ended") { "${ago(x.timestamp)}: ${why(x.reason)}, status ${x.status}, importance ${x.importance}, memory ${x.pss / 1024} MB${x.description?.let { ", $it" } ?: ""}" } } catch (_: Exception) { }
        }
    }
    private fun ago(t: Long) = "${(System.currentTimeMillis() - t) / 60_000} min ago"
    private fun why(r: Int) = when (r) { 1 -> "it ended itself"; 2 -> "ended by a signal"; 3 -> "low memory"; 4 -> "crash"; 5 -> "crash in native code"; 6 -> "did not answer in time"; 7 -> "could not start"; 8 -> "a permission changed"; 9 -> "used too much"; 10 -> "stopped by the person"; 11 -> "stopped by the person's profile"; 12 -> "something it needs ended"; 13 -> "other"; else -> "reason $r" }
    /** Where it went wrong. What the error says may repeat typed text, so that part is only there with words allowed. */
    fun story(e: Throwable): String { val s = StringBuilder(); var x: Throwable? = e; var n = 0; while (x != null && n++ < 4) { s.append(if (n > 1) " because of " else "").append(x.javaClass.name); if (Trace.words) s.append(": ").append(x.message); x.stackTrace.take(14).forEach { s.append(" | ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}") }; x = x.cause }; return s.toString() }
    private fun version(c: Context) = try { @Suppress("DEPRECATION") c.packageManager.getPackageInfo(c.packageName, 0).versionName } catch (_: Exception) { "?" }

    /** "That was odd": this moment is marked, with how everything stands and a small picture of the keys. */
    fun mark(k: Deck, whole: View?) {
        if (!Trace.on) return
        if (k.editor.secret || Trace.hush) { Trace.note("ODD", true) { "in a private field, so nothing else is written down" }; Trace.flush(); return }
        Trace.note("ODD") { "marked. ${k.state()}" }
        // Text of the person can stand on the strip and in most panels. Without their word those stay out of the picture.
        val v = whole ?: k; if (v.width > 0 && v.height > 0 && (Trace.words || k.openPanel in setOf(null, "home", "size", "correct", "looks", "guide", "languages"))) try {
            val z = 0.5f; val b = Bitmap.createBitmap((v.width * z).toInt().coerceAtLeast(1), (minOf(v.height, 2400) * z).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565); val c = Canvas(b); c.scale(z, z)
            val low = v.height - 2400; if (low > 0) c.translate(0f, -low.toFloat()); v.draw(c)
            if (!Trace.words && k.openPanel == null) { val at = IntArray(2); val o = IntArray(2); k.getLocationInWindow(at); v.getLocationInWindow(o); val y = (at[1] - o[1]).toFloat(); c.drawRect(k.strip.left + 48 * k.d, y + k.strip.top, k.strip.right - 88 * k.d, y + k.strip.bottom, android.graphics.Paint().apply { color = 0xFF808080.toInt() }) }
            Trace.shot()?.let { f -> FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.JPEG, 70, it) } }; b.recycle()
        } catch (_: Throwable) { }
        Trace.flush()
    }

    fun head(c: Context, s: Settings): String {
        val m = c.resources.displayMetrics; val g = c.resources.configuration; val o = StringBuilder()
        o.append("PHONE\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), keyboard ${version(c)}\nscreen ${m.widthPixels} x ${m.heightPixels}, ${m.density} px per dp, text size ${g.fontScale}, ${if (g.orientation == 2) "sideways" else "upright"}, ${if (g.uiMode and 48 == 32) "dark" else "light"}\n")
        o.append("bottom bar: ${try { when (android.provider.Settings.Secure.getInt(c.contentResolver, "navigation_mode", 0)) { 2 -> "gestures"; 1 -> "two buttons"; else -> "three buttons" } } catch (_: Exception) { "?" }}\n\nSETUP\n")
        val main = Settings(c); for (x in Settings.ALL) { val v = main.value(x.key); o.append(x.key).append('=').append(v).append(if (v != x.default) "  (changed)" else "").append('\n') }
        o.append("look=${main.look(main.lookId).let { if (it.id.startsWith("my")) "own" else it.id }} languages=${main.languages} language=${main.language} bottom=${main.bottom} extraRow=${main.extraRow.size} shortcuts=${main.shortcuts.size} rules=${main.always.size} hidden words=${main.muted.size}\n")
        for (a in main.ownApps) o.append("own setup for $a: ").append(Settings(c, a).let { y -> Settings.ALL.filter { y.has(it.key) }.joinToString(" ") { "${it.key}=${y.value(it.key)}" } }).append('\n')
        return o.toString()
    }
    /** Hands the one file to whichever app the person picks. */
    fun send(c: Context, s: Settings): Boolean {
        val f = Trace.report(head(c, s)) ?: return false; val u = Uri.parse("content://${c.packageName}.record/${f.name}")
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, "Keyboard record").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.clipData = ClipData.newRawUri("", u)
        return try { c.startActivity(Intent.createChooser(i, "Send the record").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)); true } catch (_: Exception) { false }
    }
}

/** Lets the app that was picked read that one file, and nothing else. */
class RecordProvider : ContentProvider() {
    private fun file(u: Uri): File? = if (Trial.RECORDER && u.lastPathSegment == "keyboard-record.txt") context?.let { File(File(it.noBackupFilesDir, "record"), "keyboard-record.txt") }?.takeIf { it.exists() } else null
    override fun onCreate() = true
    override fun getType(u: Uri) = "text/plain"
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? { val f = file(u) ?: return null; val k = p ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE); return MatrixCursor(k).apply { addRow(k.map { if (it == OpenableColumns.DISPLAY_NAME) f.name else if (it == OpenableColumns.SIZE) f.length() else null }) } }
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor? = file(u)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
