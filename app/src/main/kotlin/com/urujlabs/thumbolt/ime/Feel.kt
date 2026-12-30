package com.urujlabs.thumbolt.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import com.urujlabs.thumbolt.core.Settings
import java.io.File
import java.io.RandomAccessFile
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Vibration and sound, on a thread of their own so that a letter never waits for them. Sounds are worked out from formulas, so the app carries no audio files. */
class Feel(private val context: Context, private val settings: Settings) {
    @Suppress("DEPRECATION") private val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var pool: SoundPool? = null
    private var pack = ""; private var ids = IntArray(0); private var n = 0
    private val fine = vib?.hasAmplitudeControl() == true
    private var tick: VibrationEffect? = null; private var tickFor = -1f
    private var soft: VibrationEffect? = null

    private companion object { val hand: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY); r.run() }, "feel").apply { isDaemon = true } } }
    fun touch(big: Boolean = false) { if (settings.on("haptic")) hand.execute { buzz(big) } }
    /** Vibration was just switched on: a little rhythm to say so. */
    fun hello() = hand.execute { val f = settings.num("hapticForce"); try { if (fine) { val a = (60 + 195 * f).toInt().coerceIn(1, 255); vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 22, 46, 22, 46, 44), intArrayOf(0, a / 2, 0, a * 3 / 4, 0, a), -1)) } else vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 18, 60, 18, 60, 30), -1)) } catch (_: Exception) { } }
    fun sound(name: String, pan: Float, kind: Int) { if (settings.on("sound")) hand.execute { play(name, pan, kind) } }
    fun prepare(name: String) = hand.execute { load(name) }
    fun release() = hand.execute { pool?.release(); pool = null; pack = "" }

    private fun buzz(big: Boolean) {
        val f = settings.num("hapticForce")
        if (f != tickFor || tick == null) {
            tickFor = f
            tick = if (fine) VibrationEffect.createOneShot((6 + 14 * f).toLong(), (20 + 235 * f * f).toInt().coerceIn(1, 255)) else if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(if (f > 0.55f) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK) else VibrationEffect.createOneShot((8 + 14 * f).toLong(), VibrationEffect.DEFAULT_AMPLITUDE)
            soft = if (fine) VibrationEffect.createOneShot(16, (60 + 190 * f).toInt().coerceIn(1, 255)) else tick
        }
        try { vib?.vibrate(if (big) soft else tick) } catch (_: Exception) { }
    }

    private fun play(name: String, pan: Float, kind: Int) {
        if (audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        load(name)
        val p = pool ?: return; if (ids.isEmpty()) return
        val v = settings.num("volume"); val l = v * (1 - 0.35f * pan); val r = v * (0.65f + 0.35f * pan)
        val i = if (kind > 0) ids.size - 1 else n++ % (ids.size - 1)
        p.play(ids[i], l, r, 1, 0, 0.96f + (n * 7 % 9) * 0.01f)
    }
    private fun load(name: String) {
        if (name == pack && pool != null) return
        pool?.release(); pack = name
        val p = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        pool = p
        val dir = File(context.createDeviceProtectedStorageContext().cacheDir, "sounds2").apply { mkdirs() }
        ids = IntArray(4) { i -> val f = File(dir, "$name$i.wav"); if (!f.exists()) wav(f, Synth.make(name, i)); p.load(f.path, 1) }
    }

    private fun wav(f: File, s: ShortArray) {
        val t = File(f.path + ".tmp")
        RandomAccessFile(t, "rw").use { o ->
            fun i(v: Int) = o.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun h(v: Int) = o.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            o.setLength(0); o.writeBytes("RIFF"); i(36 + s.size * 2); o.writeBytes("WAVEfmt "); i(16); h(1); h(1); i(Synth.RATE); i(Synth.RATE * 2); h(2); h(16); o.writeBytes("data"); i(s.size * 2)
            val b = ByteArray(s.size * 2); for (k in s.indices) { b[k * 2] = s[k].toByte(); b[k * 2 + 1] = (s[k].toInt() shr 8).toByte() }; o.write(b)
        }
        t.renameTo(f)
    }
}

object Synth {
    const val RATE = 32000
    /** Four short sounds per pack: three letters that differ a little, and one deeper for space, enter and delete. */
    fun make(pack: String, i: Int): ShortArray {
        val r = Random(pack.hashCode() * 31L + i); val low = i == 3; val k = if (low) 0.66f else 1f + (i - 1) * 0.06f
        val ms = when (pack) { "synth" -> 180; "drop", "marble", "bubble" -> 120; "thock" -> 90; "typewriter" -> 90; "laser" -> 110; "paper" -> 90; else -> 60 } * (if (low) 5 else 4) / 4
        val n = RATE * ms / 1000; val out = FloatArray(n); var lp = 0f; var lp2 = 0f; var ph = 0.0; var ph2 = 0.0
        for (j in 0 until n) {
            val t = j.toFloat() / RATE; val noise = r.nextFloat() * 2 - 1
            fun env(d: Float) = exp(-t / d)
            fun tone(f: Float) = sin(2 * PI * f * t).toFloat()
            fun low(c: Float): Float { lp += (noise - lp) * c; return lp }
            out[j] = when (pack) {
                "soft" -> low(0.18f) * env(0.008f) * 1.6f + tone(190f * k) * env(0.012f) * 0.35f
                "clack" -> noise * env(0.0025f) * 0.7f + tone(2100f * k) * env(0.006f) * 0.35f + tone(640f * k) * env(0.012f) * 0.3f + (if (t > 0.022f) noise * exp(-(t - 0.022f) / 0.002f) * 0.25f else 0f)
                "thock" -> low(0.10f) * env(0.014f) * 2.2f + tone(145f * k) * env(0.028f) * 0.8f + tone(310f * k) * env(0.012f) * 0.3f
                "typewriter" -> noise * env(0.003f) * 0.8f + tone(1750f * k) * env(0.010f) * 0.35f + (if (t > 0.035f) (noise * 0.5f + tone(2600f)) * exp(-(t - 0.035f) / 0.006f) * 0.22f else 0f)
                "bubble" -> { ph += 2 * PI * (260 * k + 900 * k * (1 - env(0.03f))) / RATE; sin(ph).toFloat() * env(0.028f) * 0.75f }
                "marble" -> tone(1480f * k) * env(0.022f) * 0.5f + tone(3270f * k) * env(0.012f) * 0.25f + noise * env(0.0012f) * 0.3f
                "wood" -> tone(520f * k) * env(0.016f) * 0.7f + tone(1130f * k) * env(0.008f) * 0.3f + low(0.4f) * env(0.003f) * 0.5f
                "synth" -> { val f = floatArrayOf(523.25f, 659.25f, 783.99f, 261.63f)[i]; val a = minOf(1f, t / 0.004f); (tone(f) * 0.5f + tone(f * 2.003f) * 0.18f + tone(f * 3f) * 0.07f) * a * env(0.055f) }
                "laser" -> { ph += 2 * PI * (380 * k + 2100 * k * env(0.018f)) / RATE; ph2 += 2 * PI * (190 * k + 1050 * k * env(0.018f)) / RATE; (sin(ph) * 0.4 + (if (sin(ph2) > 0) 0.12 else -0.12)).toFloat() * env(0.032f) }
                "drop" -> { ph += 2 * PI * (720 * k + 620 * k * t * 14) / RATE; sin(ph).toFloat() * env(0.020f) * 0.7f * minOf(1f, t / 0.002f) }
                "paper" -> { lp += (noise - lp) * 0.55f; lp2 += (lp - lp2) * 0.08f; (lp - lp2) * env(0.020f) * (0.5f + 0.5f * r.nextFloat()) * 1.1f }
                "pixel" -> { val f = if (t < 0.018f) 660f * k else 990f * k; (if ((t * f) % 1f < 0.5f) 0.32f else -0.32f) * env(0.030f) }
                else -> 0f
            }
        }
        val fade = RATE / 400; for (j in 0 until minOf(fade, n)) out[n - 1 - j] *= j.toFloat() / fade
        val mx = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(0.01f)
        return ShortArray(n) { (out[it] / mx * 0.8f * 32767).toInt().toShort() }
    }
}
