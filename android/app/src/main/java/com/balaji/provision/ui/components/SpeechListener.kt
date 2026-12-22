package com.balaji.provision.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * Listens inside the app, without opening Google's own screen, and keeps listening through pauses
 * until it is told to stop. The phone's speech service (Google's on most phones) turns the sound
 * into words; this app never keeps or sends the recording.
 *
 * A speech service ends a session at each pause. Every ended session hands over what it heard and
 * a new one starts, so a customer can think between two items. Use it on the main thread, and
 * [release] it when the screen goes away.
 */
@Stable
class SpeechListener(
    private val context: Context,
    private val language: String,
    /** Words to expect. Without them "rusk" is easily heard as "risk". */
    private val hints: List<String>,
    /** The guesses for one stretch of speech, best first. */
    private val onHeard: (List<String>) -> Unit
) {
    enum class Problem { NoConnection, NoPermission, Unavailable }

    var listening by mutableStateOf(false)
        private set

    /** The words so far of the stretch being spoken now. */
    var partial by mutableStateOf("")
        private set

    /** How loud it is, 0 to 1, so the customer can see that they are heard. */
    var level by mutableFloatStateOf(0f)
        private set
    var problem by mutableStateOf<Problem?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var quietSessions = 0
    private var failures = 0
    private var useLanguage = true

    fun start() {
        if (listening) return
        problem = null
        quietSessions = 0
        failures = 0
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            problem = Problem.Unavailable
            return
        }
        listening = true
        listen()
    }

    /** Stops, and hands over anything half said. */
    fun stop() {
        if (!listening && partial.isEmpty()) return
        end()
        handOverPartial()
    }

    fun release() {
        end()
        partial = ""
    }

    private fun end() {
        listening = false
        level = 0f
        main.removeCallbacksAndMessages(null)
        recognizer?.apply {
            setRecognitionListener(null)
            cancel()
            destroy()
        }
        recognizer = null
    }

    private fun handOverPartial() {
        val said = partial
        partial = ""
        if (said.isNotBlank()) onHeard(listOf(said))
    }

    private fun listen() {
        if (!listening) return
        try {
            val active = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
                it.setRecognitionListener(events)
                recognizer = it
            }
            active.startListening(request())
        } catch (_: SecurityException) {
            fail(Problem.NoPermission)
        }
    }

    private fun listenAgain(afterMillis: Long = 60) {
        main.postDelayed(::listen, afterMillis)
    }

    private fun fail(reason: Problem) {
        end()
        handOverPartial()
        problem = reason
    }

    private fun request() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        if (useLanguage) putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        // Time to think of the next item. Some speech services ignore this; restarting covers them.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
        if (Build.VERSION.SDK_INT >= 33 && hints.isNotEmpty()) {
            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(hints))
        }
    }

    private val events = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            val guesses = results.guesses()
            if (guesses.isEmpty()) handOverPartial() else onHeard(guesses)
            partial = ""
            quietSessions = 0
            failures = 0
            listenAgain()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults.guesses().firstOrNull()?.let { partial = it }
        }

        override fun onRmsChanged(rmsdB: Float) {
            level = (rmsdB / 10f).coerceIn(0f, 1f)
        }

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    // Some services show the words and then report "no match" for them.
                    if (partial.isBlank()) quietSessions++ else quietSessions = 0
                    handOverPartial()
                    // Nobody is speaking: stop using the microphone and wait for a tap.
                    if (quietSessions >= MAX_QUIET_SESSIONS) end() else listenAgain()
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    // It can also be the speech service that lacks the microphone. Asking the
                    // customer to allow this app again would send them the wrong way.
                    val ours = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    fail(
                        if (ours == PackageManager.PERMISSION_GRANTED) Problem.Unavailable
                        else Problem.NoPermission
                    )
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    fail(Problem.NoConnection)
                LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE -> {
                    if (useLanguage) {
                        // Better the phone's own language than nothing.
                        useLanguage = false
                        listenAgain()
                    } else {
                        fail(Problem.Unavailable)
                    }
                }
                else -> {
                    // Busy or restarted: a fresh connection nearly always clears it.
                    if (++failures > MAX_FAILURES) {
                        fail(Problem.Unavailable)
                    } else {
                        recognizer?.destroy()
                        recognizer = null
                        listenAgain(afterMillis = 300)
                    }
                }
            }
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() { level = 0f }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun Bundle?.guesses(): List<String> =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            .filterNotNull().filter { it.isNotBlank() }

    private companion object {
        const val MAX_QUIET_SESSIONS = 3
        const val MAX_FAILURES = 3

        /** SpeechRecognizer names these only from Android 12. */
        const val LANGUAGE_NOT_SUPPORTED = 12
        const val LANGUAGE_UNAVAILABLE = 13
    }
}
