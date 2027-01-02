package com.secondmind.app.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Makes an AI answer fit for reading aloud, and tells which voice it needs. Plain code, so it can be tested. */
object SpeechText {
    private val link = Regex("""https?://\S+""")
    private val marks = Regex("""[*_#`>~|]+""")
    private val spaces = Regex("""\s+""")

    /** No links or markdown marks: a voice would read them out letter by letter. */
    fun clean(text: String): String = text.replace(link, " ").replace(marks, " ").replace(spaces, " ").trim()

    /** True when a third or more of the letters are Devanagari, so a Hindi voice is needed. */
    fun isHindi(text: String): Boolean {
        var letters = 0
        var devanagari = 0
        for (ch in text) {
            if (!ch.isLetter()) continue
            letters++
            if (ch in '\u0900'..'\u097F') devanagari++
        }
        return letters > 0 && devanagari * 3 >= letters
    }
}

/**
 * Reads an answer out loud with the phone's own text-to-speech (free, nothing is sent anywhere).
 * Hindi in Devanagari uses a Hindi voice; everything else an English one. If the voice is not installed the person
 * is told so, rather than hearing a wrong voice spell out Hindi letters.
 */
class AnswerSpeaker(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null

    /** True from the moment the voice starts until it finishes or is stopped. */
    var speaking by mutableStateOf(false)
        private set

    fun toggle(text: String) {
        if (speaking) stop() else speak(text)
    }

    fun speak(text: String) {
        val clean = SpeechText.clean(text)
        if (clean.isEmpty()) return
        val current = engine
        if (current == null) {
            waiting = clean
            speaking = true
            engine = TextToSpeech(app) { status ->
                main.post {
                    if (status == TextToSpeech.SUCCESS) {
                        ready = true
                        engine?.setOnUtteranceProgressListener(listener)
                        val pending = waiting
                        waiting = null
                        if (pending != null) say(pending)
                    } else {
                        waiting = null
                        speaking = false
                        tell("Text-to-speech is not working on this phone.")
                    }
                }
            }
        } else if (ready) {
            say(clean)
        } else {
            waiting = clean
            speaking = true
        }
    }

    fun stop() {
        waiting = null
        speaking = false
        try {
            engine?.stop()
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        stop()
        try {
            engine?.shutdown()
        } catch (_: Exception) {
        }
        engine = null
        ready = false
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}

        override fun onDone(utteranceId: String?) {
            main.post { speaking = false }
        }

        @Deprecated("Required by the API")
        override fun onError(utteranceId: String?) {
            main.post { speaking = false }
        }
    }

    private fun say(text: String) {
        val voice = engine ?: return
        val hindi = SpeechText.isHindi(text)
        val wanted = Locale.forLanguageTag(if (hindi) "hi-IN" else "en-IN")
        var result = voice.setLanguage(wanted)
        if (missing(result)) {
            if (hindi) {
                speaking = false
                tell("A Hindi voice is not installed. Add one in your phone's Text-to-speech settings.")
                return
            }
            result = voice.setLanguage(Locale.US)
            if (missing(result)) {
                speaking = false
                tell("No English voice is installed. Check your phone's Text-to-speech settings.")
                return
            }
        }
        voice.setSpeechRate(0.95f)
        speaking = true
        val started = voice.speak(text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "snag-answer")
        if (started != TextToSpeech.SUCCESS) {
            speaking = false
            tell("Could not read this aloud.")
        }
    }

    private fun missing(result: Int) = result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED

    private fun tell(message: String) {
        try {
            Toast.makeText(app, message, Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
        }
    }
}

@Composable
fun rememberAnswerSpeaker(): AnswerSpeaker {
    val context = LocalContext.current
    val speaker = remember { AnswerSpeaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    return speaker
}
