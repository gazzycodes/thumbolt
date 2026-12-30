package com.urujlabs.thumbolt.core

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/** One thing that was written. [state] is 0 when it was left unsent, 1 when it was sent or put away, 2 when it was deleted. */
class Entry(val id: Long, val app: String, val text: String, val at: Long, val state: Int)

/** Locks a small key away and brings it back. The real one lives in the phone's own key store; tests bring theirs. */
interface Lock {
    fun close(key: ByteArray): ByteArray
    /** Throws [Shut] when the person has to unlock first, and [Lost] when it can never be opened again. */
    fun open(x: ByteArray): ByteArray
    /** Does opening it need the person's finger or screen lock? */
    val guarded: Boolean
    /** Can what was closed last still be opened one day? Not once the screen lock was taken off or replaced. */
    fun holds(): Boolean = true
    fun forget() {}
}
class Shut : Exception()
class Lost : Exception()

/**
 * What was typed, kept only for the person themselves.
 *
 * Writing needs nothing but a public key, so it goes on at any time. Reading needs the private one, and the phone hands
 * that out only for a few minutes after a finger or the screen lock. Not even this app can look inside without it.
 * Every run of the keyboard has a file of its own, so writing means adding a line and never rewriting what is there.
 */
class History(private val dir: File, private val lock: Lock, private val clock: () -> Long = System::currentTimeMillis) {
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "history").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private var key: SecretKey? = null; private var out: File? = null; private var born = 0L; private var seen = emptyList<File>(); private val rnd = SecureRandom()
    /** For measuring. */
    @Volatile var writes = 0; private set
    @Volatile var spent = 0L; private set

    fun add(e: Entry) { worker.execute { val t = System.nanoTime(); try { append(e) } catch (_: Exception) { key = null; out = null; try { append(e) } catch (_: Exception) { key = null; out = null } }; // A second try with a new file, or one hiccup would cost an entry.
 spent += System.nanoTime() - t; writes++ } }
    /** A file holds a day at most, so that old days can go without anything being opened. */
    private fun append(e: Entry, name: String? = null) {
        var f = out; var k = key
        if (f == null || k == null || !f.exists() || !lock.holds() || clock() - born > Memory.DAY) {
            dir.mkdirs(); k = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(); val shut = lock.close(k!!.encoded); born = clock(); val after = maxOf(born, (files().lastOrNull()?.name?.substringBefore('-')?.toLongOrNull() ?: 0L) + 1); f = File(dir, name ?: "$after-${Integer.toHexString(rnd.nextInt())}.h")
            FileOutputStream(f).use { o -> DataOutputStream(o).apply { writeByte(1); writeShort(shut.size); write(shut); flush() } }; key = k; out = f
        }
        val b = ByteArrayOutputStream(); DataOutputStream(b).apply { writeLong(e.id); writeLong(e.at); writeByte(e.state); writeUTF(e.app); val t = e.text.toByteArray(); writeInt(t.size); write(t) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }; val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv)) }.doFinal(b.toByteArray())
        FileOutputStream(f, true).use { o -> DataOutputStream(o).apply { writeInt(c.size); write(iv); write(c); flush() } }
    }
    private fun files() = dir.listFiles { f -> f.name.endsWith(".h") }?.sortedBy { it.name } ?: emptyList()
    val guarded get() = lock.guarded
    val any: Boolean get() = files().isNotEmpty()

    /** Older texts are there that nobody can open again, because the screen lock they were tied to is gone. */
    @Volatile var older = false; private set
    /** Everything, newest first. The last word on an entry is the one that counts. Throws [Shut] until the person has unlocked, and [Lost] when nothing can be opened any more. */
    @Synchronized fun read(): List<Entry> {
        // From here on new lines go into a new file, so what is written while someone looks can't be lost when they delete.
        val now = worker.submit(java.util.concurrent.Callable { key = null; out = null; files() }).get(); val all = LinkedHashMap<Long, Entry>(); var gone = 0
        for (f in now) try {
            DataInputStream(f.inputStream().buffered()).use { i ->
                if (i.readByte().toInt() != 1) return@use; val shut = ByteArray(i.readUnsignedShort()).also { i.readFully(it) }; val k = SecretKeySpec(lock.open(shut), "AES")
                while (true) { val n = try { i.readInt() } catch (_: java.io.EOFException) { break }; if (n !in 17..4_000_000) break; val iv = ByteArray(12).also { i.readFully(it) }; val c = ByteArray(n).also { i.readFully(it) }
                    val p = DataInputStream(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) }.doFinal(c).inputStream()); val id = p.readLong(); val at = p.readLong(); val st = p.readByte().toInt(); val app = p.readUTF(); val t = ByteArray(p.readInt()).also { p.readFully(it) }.decodeToString()
                    all.remove(id); if (t.isNotEmpty()) all[id] = Entry(id, app, t, at, st) }
            }
        } catch (e: Shut) { throw e } catch (_: Lost) { gone++ } catch (_: Exception) { /* A line cut short by a dying battery. What came before it is fine. */ }
        older = gone > 0; if (gone > 0 && gone == now.size) throw Lost()
        seen = now; return all.values.sortedByDescending { it.at }
    }
    /** Old files go without being opened. Whole files at a time, so nothing stays longer than a day over. */
    fun tidy(days: Int) { val now = clock(); worker.execute { for (f in files()) if (f != out && now - f.lastModified() > days * Memory.DAY) f.delete() } }
    /** Of what was read, keeps only these. They are written anew, a file for each day, so what was taken out is gone from the disk too. */
    fun keep(l: List<Entry>) { worker.execute { val old = seen; val last = old.lastOrNull()?.name?.removeSuffix(".h") ?: return@execute; val made = ArrayList<File>(); key = null; out = null
        try { for ((d, day) in l.sortedBy { it.at }.groupBy { it.at / Memory.DAY }) { key = null; out = null; for (e in day) append(e, "$last+%06d.h".format(d)); out!!.setLastModified(day.last().at); made += out!! }; for (f in old) f.delete(); seen = made } catch (_: Exception) { for (f in made) f.delete(); out?.delete() }; key = null; out = null } }
    /** Texts from this keyboard under its earlier name. Each day gets a file of its own, as old as that day, so they also go when they would have gone. */
    fun take(l: List<Entry>) { worker.execute { key = null; out = null; var n = 0
        for ((_, day) in l.sortedBy { it.at }.groupBy { it.at / Memory.DAY }) { val f = "%013d-moved%d.h".format(day.last().at, n++); if (File(dir, f).exists()) continue; key = null; out = null; for (e in day) append(e, f); out!!.setLastModified(day.last().at) }
        key = null; out = null } }
    fun erase() { worker.execute { for (f in files()) f.delete(); key = null; out = null; lock.forget() } }
    fun settle() { worker.submit { }.get() }
}

/** The phone's own key store, in its secure chip where it has one. */
class PhoneLock(private val c: Context) : Lock {
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }
    private val safe get() = (c.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager)?.isDeviceSecure == true
    /** One key goes with the person's lock. Each time that lock is a new one so is the key, and its number says which files are whose. */
    private fun locked(): List<String> = store.aliases().toList().filter { it.startsWith(LOCKED) }
    /** Android 8 empties its key store when the lock goes, and then can't delete what it still lists. That must not keep new texts from being written. */
    /** A number is not used again, or an older file would be tried with the wrong key, and newer Androids then say "locked" for good. Remembered outside the key store, which may be empty by now. */
    private val count by lazy { java.io.File(c.noBackupFilesDir, "history-key") }
    private fun next(old: List<String>): String {
        val was = try { count.readText().trim().toInt() } catch (_: Exception) { if (old.isEmpty() && !java.io.File(c.noBackupFilesDir, "history").let { d -> d.list()?.isNotEmpty() == true }) -1 else 1 }
        var n = if (was < 0) 0 else was; if (was >= 0) do n = if (n in 2..120) n + 1 else 2 while (old.any { number(it) == n })
        count.writeText("$n"); return label(n)
    }
    private fun drop(s: String) { try { store.deleteEntry(s) } catch (_: Exception) { } }
    private fun label(n: Int) = if (n == 1) FREE else if (n == 0) LOCKED else "$LOCKED-$n"
    private fun number(s: String) = if (s == FREE) 1 else if (s == LOCKED) 0 else s.substringAfterLast('-').toInt()
    /** Was the lock it was tied to taken off or replaced? Then what is written with it could never be read. */
    private fun dead(s: String): Boolean = try { val k = store.getKey(s, null); if (k == null) true else { Cipher.getInstance("RSA/ECB/OAEPPadding").init(Cipher.DECRYPT_MODE, k, pad); false } } catch (_: KeyPermanentlyInvalidatedException) { true } catch (_: java.security.UnrecoverableKeyException) { true } catch (_: Exception) { false }
    override val guarded: Boolean get() = safe
    private var last = -1; private var lookedAt = 0L
    override fun holds(): Boolean {
        if (last < 0) return true; if (safe != (last != 1)) return false; val t = android.os.SystemClock.elapsedRealtime(); if (last == 1 || t - lookedAt < 600_000) return true
        lookedAt = t; return !dead(label(last))
    }
    private fun public(): Pair<Int, PublicKey> {
        val old = locked(); if (!safe) { old.forEach { drop(it) }; if (store.containsAlias(FREE) && !dead(FREE)) store.getCertificate(FREE)?.let { return 1 to it.publicKey } }
        else for (o in old) { if (!dead(o)) store.getCertificate(o)?.let { return number(o) to it.publicKey }; drop(o) }
        val n = if (!safe) FREE else next(old)
        return number(n) to KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply { initialize(KeyGenParameterSpec.Builder(n, KeyProperties.PURPOSE_DECRYPT).setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP).apply {
            if (n != FREE) { setUserAuthenticationRequired(true); if (Build.VERSION.SDK_INT >= 30) setUserAuthenticationParameters(OPEN_S, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL) else @Suppress("DEPRECATION") setUserAuthenticationValidityDurationSeconds(OPEN_S) }
        }.build()) }.generateKeyPair().public
    }
    // The store does the outer half of the padding with SHA-256 and the inner with SHA-1, whatever it is told, so both sides say so.
    private val pad = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
    override fun close(key: ByteArray): ByteArray { val (n, p) = public(); val free = java.security.KeyFactory.getInstance(p.algorithm).generatePublic(java.security.spec.X509EncodedKeySpec(p.encoded)); last = n; lookedAt = android.os.SystemClock.elapsedRealtime(); return byteArrayOf(n.toByte()) + Cipher.getInstance("RSA/ECB/OAEPPadding").apply { init(Cipher.ENCRYPT_MODE, free, pad) }.doFinal(key) }
    override fun open(x: ByteArray): ByteArray = try { val s = label(x[0].toInt()); if (s != FREE && !safe) throw Lost() // Android 11 and older would go on handing the key out for up to two minutes after the lock is gone.
        val k = store.getKey(s, null) ?: throw Lost(); Cipher.getInstance("RSA/ECB/OAEPPadding").apply { init(Cipher.DECRYPT_MODE, k, pad) }.doFinal(x, 1, x.size - 1) }
        catch (_: KeyPermanentlyInvalidatedException) { throw Lost() } catch (_: java.security.UnrecoverableKeyException) { throw Lost() } catch (_: javax.crypto.BadPaddingException) { throw Lost() } catch (_: android.security.keystore.UserNotAuthenticatedException) { throw Shut() } catch (e: javax.crypto.IllegalBlockSizeException) { if (x[0].toInt() == 1) throw Lost(); if (e.cause is android.security.keystore.UserNotAuthenticatedException || Build.VERSION.SDK_INT >= 33 && e.cause is android.security.KeyStoreException) throw Shut() else throw e }
    override fun forget() { for (n in store.aliases().toList()) if (n == FREE || n.startsWith(LOCKED)) drop(n) }
    companion object { /** With the person's lock, and without one for phones that have none. */ private const val LOCKED = "history-locked"; private const val FREE = "history-open"; /** How long one unlock lasts, in seconds. */ const val OPEN_S = 120 }
}

/**
 * Watches one box and decides what is worth an entry. It is told the text only when the thumbs rest, and compares: more
 * text grows the same entry, a lot taken away leaves the fuller text behind as deleted, and an emptied box means sent.
 */
class Pen(private val put: (Entry) -> Unit, private val clock: () -> Long = System::currentTimeMillis) {
    private var id = 0L; private var app = ""; private var full = ""; private var last = ""; private var saved = ""; private var next = 0L
    /** 0 keeps nothing, 1 only what was not sent, 2 everything. */
    var want = 0
    fun start(app: String, text: String) { leave(); this.app = app; id = 0; full = ""; saved = ""; last = text; base = text }
    private var base = ""
    private fun fresh() { id = maxOf(clock() * 1000, next + 1); next = id }
    /** [mine]: our own keys emptied the box, so it was deleted and not sent. */
    fun see(t: String, mine: Boolean = false) {
        if (want == 0) return; if (t == last) return; val was = last; last = t
        if (t.isBlank()) { if (full.isNotBlank()) write(full, if (mine) 2 else 1); id = 0; full = ""; saved = ""; base = ""; return }
        if (id == 0L) fresh()
        // Most of it went away, and what is left is no beginning of something longer: the fuller text stays findable.
        if (full.length >= 12 && t.length < full.length * 0.6f && was.length > t.length) { write(full, 2); fresh(); full = t; saved = "" } else if (t.length >= full.length || !full.startsWith(t)) full = t
        if (kotlin.math.abs(full.length - saved.length) >= 160) write(full, 0)
    }
    /** The thumbs rest longer: what is there is safe now, whatever happens next. */
    fun pause() { if (want > 0 && full.isNotBlank() && full != base && full != saved) write(full, 0) }
    /** The box is left with this in it. [state] 0: nobody knows of a send. */
    fun leave(state: Int = 0) { if (want > 0 && full.isNotBlank() && full != base) write(full, state); id = 0; full = ""; saved = ""; last = ""; base = "" }
    /** It turned out that what was left there was sent after all. */
    /** Not [sure]: then someone who keeps only the unsent does not lose it over a guess. */
    fun sent(sure: Boolean = true) { val e = lastPut ?: return; if (!sure && want == 1) return; if (e.state == 0) emit(Entry(e.id, e.app, e.text, e.at, 1)) }
    private var lastPut: Entry? = null
    private fun write(t: String, state: Int) { if (t == saved && lastPut?.let { it.id == id && it.state == state } == true) return; if (t.trim().length < 3) return; saved = t; val c = Secrets.clean(t.take(20_000)) ?: return; emit(Entry(id, app, c, clock(), state)) }
    /** With only unsent wanted, a sent one is taken out again by an empty line of the same number. */
    private fun emit(e: Entry) { val had = lastPut?.id == e.id; lastPut = e; if (want == 2 || e.state != 1) put(e) else if (had) put(Entry(e.id, e.app, "", e.at, 1)) }
}
