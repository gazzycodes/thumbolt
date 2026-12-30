package com.urujlabs.thumbolt.ime

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import com.urujlabs.thumbolt.core.*
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Hands this person's things to the same keyboard under another name, on the same phone, when they ask for it over there.
 * Only an app signed with the very same key gets anything. No other app can have that key, whatever it calls itself.
 */
class HandOver : ContentProvider() {
    private var texts: ByteArray? = null
    override fun onCreate() = true
    private fun check(): Context { val c = context!!; if (!same(c, Binder.getCallingUid())) throw SecurityException("Only the same keyboard may ask"); return c }

    override fun call(what: String, arg: String?, b: Bundle?): Bundle {
        val c = check(); val who = Binder.clearCallingIdentity()
        try {
            return Bundle().apply {
                when (what) {
                    // How much there is of each, for the ticks over there.
                    "what" -> { ready(c); val m = Memory(File(c.filesDir, "kept")).also { it.load(400f, 400f) }; putInt(Load.SETUP.name, 1); putInt(Load.LEARNED.name, m.own.size + (m.read("touch").lineSequence().firstOrNull()?.substringAfter(' ')?.toIntOrNull() ?: 0)); putInt(Load.COPIES.name, m.copies.size); putInt(Load.DRAFTS.name, m.drafts.count { it.open }); putInt(Load.HISTORY.name, if (history(c).any) 1 else 0) }
                    // The history opens only while the phone says the person is there. It is held for the one reading that follows.
                    "history" -> putString("is", try { texts = Moving.packHistory(history(c).read()); "open" } catch (_: Shut) { "shut" } catch (_: Lost) { "lost" })
                }
            }
        } finally { Binder.restoreCallingIdentity(who) }
    }
    /** Straight from one app into the other through a pipe, never through a file. */
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor {
        val b = part(u.lastPathSegment ?: "") ?: throw FileNotFoundException("Nothing there"); val (r, w) = ParcelFileDescriptor.createPipe()
        Thread { try { ParcelFileDescriptor.AutoCloseOutputStream(w).use { it.write(b) } } catch (_: Exception) { } }.start(); return r
    }
    fun part(n: String): ByteArray? {
        val c = check(); val who = Binder.clearCallingIdentity()
        try {
            return when (val l = Load.entries.firstOrNull { it.name == n }) {
                null -> if (n == "PHOTO") photo(c).takeIf { it.exists() }?.readBytes() else null
                Load.SETUP -> Settings(c).backup().toByteArray()
                Load.HISTORY -> texts.also { texts = null }
                else -> { ready(c); val m = Memory(File(c.filesDir, "kept")); Moving.pack(l.files.associateWith { m.read(it) }.filter { it.value.isNotEmpty() }) }
            }
        } finally { Binder.restoreCallingIdentity(who) }
    }
    private fun history(c: Context) = KeyboardService.now?.history ?: History(File(c.noBackupFilesDir, "history"), PhoneLock(c))
    /** What is still only in the running keyboard's head goes to the disk first. */
    private fun ready(c: Context) { val done = CountDownLatch(1); Handler(Looper.getMainLooper()).post { try { KeyboardService.now?.tidyUpForMove() } finally { done.countDown() } }; done.await(3, TimeUnit.SECONDS) }

    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    companion object {
        fun photo(c: Context) = File(c.createDeviceProtectedStorageContext().filesDir, "photo.jpg")
        /** Tests on a computer have no signatures to look at. */
        var same: (Context, Int) -> Boolean = { c, uid -> uid != Process.myUid() && c.packageManager.checkSignatures(Process.myUid(), uid) == PackageManager.SIGNATURE_MATCH }
    }
}

/** The other side: fetches those things from the keyboard under its earlier name. */
class Fetch(private val c: Context, val from: String) {
    private val door = Uri.parse("content://$from.move")
    private fun ask(what: String): Bundle? = with { it.call(what, null, null) }
    /** Not the usual way in: with that, Android would take this app down too if the other one ended in the middle. */
    private fun <T> with(f: (android.content.ContentProviderClient) -> T?): T? = try { val p = c.contentResolver.acquireUnstableContentProviderClient(door); if (p == null) null else try { f(p) } finally { p.close() } } catch (_: Exception) { null }
    /** How much there is of each, or null when it can't be asked. */
    fun what(): Map<Load, Int>? = ask("what")?.let { b -> Load.entries.associateWith { b.getInt(it.name) } }
    /** Can its history be read now? open, shut or lost. */
    fun history(): String = ask("history")?.getString("is") ?: "lost"
    private fun read(n: String): ByteArray? = direct?.let { f -> try { f(n) } catch (_: Exception) { null } } ?: with { p -> p.openFile(Uri.withAppendedPath(door, n), "r")?.let { ParcelFileDescriptor.AutoCloseInputStream(it).use { i -> i.readBytes() } } }

    /** Brings one part over. Not on the main thread. True when it is here. */
    fun bring(l: Load, s: Settings, m: Memory, h: History): Boolean = try {
        val b = read(l.name)
        if (b == null) false else when (l) {
            Load.SETUP -> { val ok = s.restore(Moving.renamed(b.decodeToString(), from, c.packageName, called(c, from), called(c, c.packageName))); if (ok) { s.set("moved", true); read("PHOTO")?.let { HandOver.photo(c).writeBytes(it) } }; ok }
            Load.HISTORY -> { h.take(Moving.unpackHistory(b)); h.settle(); true }
            else -> { val x = Moving.unpack(b); for (n in l.files) { val t = x[n] ?: ""; if (l == Load.LEARNED) { if (t.isNotEmpty()) m.write(n, t) } else m.write(n, if (n == "keepers") (m.read(n).lines() + t.lines()).filter { it.isNotBlank() }.distinct().joinToString("\n") else Moving.join(m.read(n), t)) }; m.flush(); true }
        }
    } catch (_: Exception) { false }

    companion object {
        /** What an app on this phone is called. */
        fun called(c: Context, app: String): String = try { c.packageManager.getApplicationInfo(app, 0).loadLabel(c.packageManager).toString() } catch (_: Exception) { app }
        /** A computer has no pipes between apps, so tests there go straight to the other side. */
        var direct: ((String) -> ByteArray?)? = null
        /** Names this keyboard went by before, the newest first. */
        val EARLIER = listOf("com.urujlabs.thumbolt", "com.uruj.keyboard")
        /** The one of them that is on this phone and really is ours, or null. An old version of it may still be unable to hand anything over; the page says so. */
        fun earlier(c: Context): String? = EARLIER.firstOrNull { it != c.packageName && try { c.packageManager.checkSignatures(c.packageName, it) == PackageManager.SIGNATURE_MATCH } catch (_: Exception) { false } }
    }
}
