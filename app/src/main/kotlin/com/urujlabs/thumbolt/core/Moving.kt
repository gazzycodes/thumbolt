package com.urujlabs.thumbolt.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * What goes along when this keyboard moves to a new name. For Android that is a new app, which starts out empty.
 * [typed]: holds whole texts, so it stays behind unless the person ticks it. [files]: what it is called in [Memory].
 */
enum class Load(val title: String, val info: String, val typed: Boolean, val files: List<String> = emptyList()) {
    SETUP("Settings and themes", "Every switch, your own themes, what differs per app, languages and shortcuts", false),
    LEARNED("What it learned", "Your thumbs, your words and what tends to follow them, fixes, recent emoji", false, listOf("touch", "next", "words", "follow", "never", "fixes", "emoji")),
    COPIES("Copies", "What you copied lately and what you pinned", true, listOf("copies")),
    DRAFTS("Drafts", "Text you left unsent", true, listOf("drafts", "keepers")),
    HISTORY("History", "What you typed, if you had it kept. Asks for your screen lock", true)
}

/** The parts on their way, in memory only. Nothing of it is ever written to a file on the way. */
object Moving {
    fun pack(m: Map<String, String>): ByteArray = JSONObject(m).toString().toByteArray()
    fun unpack(b: ByteArray): Map<String, String> = JSONObject(b.decodeToString()).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
    fun packHistory(l: List<Entry>): ByteArray = ByteArrayOutputStream().also { b -> DataOutputStream(b).apply { writeInt(l.size); for (e in l) { writeLong(e.id); writeUTF(e.app); val t = e.text.toByteArray(); writeInt(t.size); write(t); writeLong(e.at); writeByte(e.state) } } }.toByteArray()
    fun unpackHistory(b: ByteArray): List<Entry> = DataInputStream(ByteArrayInputStream(b)).run { List(readInt()) { val id = readLong(); val app = readUTF(); val t = ByteArray(readInt()).also { readFully(it) }.decodeToString(); Entry(id, app, t, readLong(), readByte().toInt()) } }
    /** Lists are put together, the newer half first, and nothing is there twice. */
    fun join(here: String, there: String): String {
        fun list(s: String) = try { JSONArray(s).let { a -> List(a.length()) { a.getJSONObject(it) } } } catch (_: Exception) { emptyList() }
        return JSONArray((list(here) + list(there)).distinctBy { (it.opt("i") ?: it.optString("t")).toString() + it.optString("t") }).toString()
    }
    /** The keyboard's own app had settings too, under its old id, and its results in the speed test carry its old name. */
    fun renamed(settings: String, old: String, new: String, oldName: String = "", newName: String = ""): String {
        val o = JSONObject(settings); val s = o.getJSONObject("settings")
        for (k in listOf("apps", "rows")) { val x = try { JSONObject(s.getString(k)) } catch (_: Exception) { continue }; if (x.has(old)) { x.put(new, x.get(old)); x.remove(old); s.put(k, x.toString()) } }
        if (oldName.isNotEmpty()) try { val a = JSONArray(s.getString("speed")); for (n in 0 until a.length()) a.getJSONObject(n).let { if (it.optString("k") == oldName) it.put("k", newName) }; s.put("speed", a.toString()) } catch (_: Exception) { }
        return o.toString()
    }
}
