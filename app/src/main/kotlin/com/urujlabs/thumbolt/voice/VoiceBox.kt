package com.urujlabs.thumbolt.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.urujlabs.thumbolt.core.Settings
import com.urujlabs.thumbolt.ime.Deck
import com.urujlabs.thumbolt.ime.Strip
import java.util.Locale

/**
 * Talk and type in the same message. Speech shows on the strip while it is still changing and goes into the text only
 * once it is settled, so thumbs and voice never fight over the same words.
 */
class VoiceBox(private val context: Context, private val settings: Settings, private val deck: () -> Deck?, private val ask: () -> Unit) {
    private var rec: SpeechRecognizer? = null; private val h = Handler(Looper.getMainLooper())
    var running = false; private set
    private var lastSound = 0L; private var onPhone = false; private var tried = false; private var note = ""
    private val pieces = ArrayDeque<String>(); private var partial = ""
    private var speech = Speech("", "")

    fun toggle() { if (running) stop() else start() }

    fun start() {
        val d = deck() ?: return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { ask(); return }
        if (d.editor.secret) { say("Voice is off in private fields"); h.postDelayed({ if (!running) d.strip.voice = null }, 1800); return }
        speech = Speech(settings.text("voiceFillerWords", Speech.FILLERS), settings.text("voiceCommandWords", Speech.COMMANDS))
        running = true; tried = false; note = ""; pieces.clear(); d.strip.fresh(); lastSound = SystemClock.uptimeMillis()
        onPhone = settings.pick("voicePlace") == "phone" && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onPhone && !SpeechRecognizer.isRecognitionAvailable(context)) { running = false; say("This phone has no speech service"); h.postDelayed({ if (!running) d.strip.voice = null }, 2500); return }
        listen()
    }
    fun stop() { if (!running && rec == null) return; running = false; h.removeCallbacksAndMessages(null); if (partial.isNotEmpty()) { val p = partial; partial = ""; take(p) }; try { rec?.cancel(); rec?.destroy() } catch (_: Exception) { }; rec = null; deck()?.strip?.hush() }
    private fun say(s: String, t: String = "") { deck()?.strip?.voice = Strip.Voice(s, t, 0f) }

    val language: String get() = settings.text("voiceLanguage").ifEmpty { Locale.getDefault().toLanguageTag() }

    private fun listen() {
        if (!running) return
        try {
            rec?.destroy()
            rec = (if (onPhone && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)).also { it.setRecognitionListener(ear) }
            rec!!.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, language); putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true); putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, settings.pick("voicePlace") == "phone")
                if (Build.VERSION.SDK_INT >= 33) { putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY); putExtra(RecognizerIntent.EXTRA_MASK_OFFENSIVE_WORDS, false) }
                val more = settings.text("voiceAlso").split(',').filter { it.isNotEmpty() }
                if (Build.VERSION.SDK_INT >= 34 && more.isNotEmpty()) { putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED); putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, ArrayList(listOf(language) + more)) }
            })
            say(note.ifEmpty { "Listening" })
        } catch (e: Exception) { fail("Voice could not start") }
    }
    private fun fail(s: String) { running = false; try { rec?.destroy() } catch (_: Exception) { }; rec = null; say(s); h.postDelayed({ if (!running) deck()?.strip?.voice = null }, 2600) }
    private fun again(wait: Long = 60) { if (!running) return; if (SystemClock.uptimeMillis() - lastSound > settings.num("voiceStop") * 1000) { stop(); return }; h.postDelayed({ listen() }, wait) }

    /** Puts settled speech into the text, or does what it asked for. */
    fun take(raw: String) {
        val d = deck() ?: return; val e = d.editor
        for (s in speech.read(raw, settings.on("voiceFillers"), settings.on("voiceCommands"))) when (s) {
            is Said.Words -> {
                var t = s.text; if (settings.on("voiceLatin") && d.lang.script == "LATIN" && !Spell.isLatin(t)) t = Spell.latin(t)
                // In German every noun has a capital, so there it is left as the service wrote it.
                val german = d.lang.code == "de" || language.startsWith("de"); t = Speech.join(t, e.tail, e.after, e.wantsCapital() && settings.on("autoCaps")) { w -> !german && !d.writer.fixer.isI(w) && (d.writer.fixer.ordinary(w)) }
                d.insert(t); pieces.addLast(t); if (pieces.size > 20) pieces.removeFirst()
            }
            // Only what was spoken goes, never letters typed after it.
            Said.TakeBack -> pieces.lastOrNull()?.let { x -> if (e.tail.endsWith(x)) { pieces.removeLast(); e.replace(x.length, "") } else say("You typed after that, so it stays") }
            Said.NewLine -> d.editor.enter(true); Said.NewParagraph -> { d.editor.enter(true); d.editor.enter(true) }
            Said.Send -> d.editor.enter(false); Said.Stop -> { partial = ""; h.post { stop() } }
        }
    }

    private val ear = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) { say(note.ifEmpty { if (onPhone) "Listening, on this phone" else "Listening" }) }
        override fun onBeginningOfSpeech() { lastSound = SystemClock.uptimeMillis() }
        override fun onRmsChanged(v: Float) { val x = ((v + 2) / 12f).coerceIn(0f, 1f); if (x > 0.35f) lastSound = SystemClock.uptimeMillis(); deck()?.strip?.level(x) }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(e: Int) {
            partial = ""; if (!running) return
            when (e) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> again()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { fail("Voice needs the microphone"); ask() }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> if (!tried) { tried = true; again(350) } else fail("Speech is busy, try again")
                12, 13, 14 -> if (onPhone) { onPhone = false; note = "Not on this phone yet, using its speech service"; listen() } else fail("${Locale.forLanguageTag(language).displayLanguage} speech is not set up here")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> fail("The speech service needs internet")
                else -> if (!tried) { tried = true; if (onPhone) onPhone = false; again(250) } else fail("Voice stopped, tap to try again")
            }
        }
        private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
        override fun onPartialResults(b: Bundle?) { val t = best(b); if (t.isNotEmpty()) { partial = t; lastSound = SystemClock.uptimeMillis(); tried = false; val d = deck(); say("Listening", if (settings.on("voiceLatin") && d?.lang?.script == "LATIN" && !Spell.isLatin(t)) Spell.latin(t) else t) } }
        override fun onResults(b: Bundle?) { val t = best(b); partial = ""; tried = false; if (t.isNotEmpty()) { lastSound = SystemClock.uptimeMillis(); take(t) }; if (running) again() }
        override fun onEvent(t: Int, b: Bundle?) {}
    }
}
