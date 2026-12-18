package com.example.myapplication.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.util.Locale

/** Why listening could not happen, in words the user can act on. [packMissing] means a one-time offline language download would fix it. */
class SpeechFailure(val message: String, val packMissing: Boolean = false)

object Speech {
    /** Android 12+ with a speech service that offers on-device recognition. This app never uses an online recognizer. */
    fun onDeviceAvailable(ctx: Context) = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)

    fun micGranted(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The command parser reads English, so the recognizer is asked for English (the device's own English variant when it has one). */
    fun languageTag(): String = Locale.getDefault().let { if (it.language == "en") it.toLanguageTag() else "en-US" }

    fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag())
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    const val UNAVAILABLE = "On-device speech recognition isn't available on this phone. It needs Android 12 or newer and a speech service with offline support. You can type instead."
}

/**
 * One on-device recognition at a time. Main thread only. Audio goes to the phone's on-device recognizer and is not stored by the app;
 * if that recognizer (or its language pack) is missing, the user is told and can type instead.
 */
class SpeechSession(
    private val ctx: Context,
    private val onListening: () -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onFail: (SpeechFailure) -> Unit,
) {
    private var rec: SpeechRecognizer? = null

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = onListening()
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) { first(partialResults)?.let(onPartial) }
        override fun onResults(results: Bundle?) { first(results)?.let(onFinal) ?: onFail(SpeechFailure("I didn't catch that. Try again, or type it.")) }
        override fun onError(error: Int) = onFail(describe(error))
    }

    private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun describe(error: Int): SpeechFailure = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechFailure("I didn't hear anything. Tap the mic and try again, or type it.")
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechFailure("Microphone permission is off. Allow it in the app's settings, or type instead.")
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechFailure("The speech service is busy. Try again in a moment.")
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            SpeechFailure("The offline ${Speech.languageTag()} language pack isn't available on this phone yet.", packMissing = Build.VERSION.SDK_INT >= 33)
        SpeechRecognizer.ERROR_AUDIO -> SpeechFailure("The microphone isn't available right now. Type instead.")
        else -> SpeechFailure("Speech recognition stopped unexpectedly. Try again, or type it.")
    }

    private fun recognizer(): SpeechRecognizer? {
        rec?.let { return it }
        if (Build.VERSION.SDK_INT < 31 || !Speech.onDeviceAvailable(ctx)) return null // the first check is repeated here so lint sees the guard
        return runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull()?.also { it.setRecognitionListener(listener); rec = it }
    }

    fun start() {
        val r = recognizer() ?: return onFail(SpeechFailure(Speech.UNAVAILABLE))
        if (Build.VERSION.SDK_INT >= 33) {
            r.checkRecognitionSupport(Speech.intent(), ContextCompat.getMainExecutor(ctx), object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    val tag = Speech.languageTag()
                    fun has(l: List<String>) = l.any { it.equals(tag, true) || it.substringBefore('-').equals(tag.substringBefore('-'), true) }
                    when {
                        has(support.installedOnDeviceLanguages) -> r.startListening(Speech.intent())
                        has(support.supportedOnDeviceLanguages) || has(support.pendingOnDeviceLanguages) ->
                            onFail(SpeechFailure("English offline speech isn't downloaded on this phone yet. It's a one-time download.", packMissing = true))
                        else -> onFail(SpeechFailure("This phone's offline speech doesn't support English. You can type instead."))
                    }
                }
                override fun onError(error: Int) { r.startListening(Speech.intent()) } // cannot tell: just try
            })
        } else r.startListening(Speech.intent())
    }

    /** Asks the phone's speech service to download the offline pack (Android 13+). It shows its own progress; try again afterwards. */
    fun downloadPack() { if (Build.VERSION.SDK_INT >= 33) recognizer()?.triggerModelDownload(Speech.intent()) }

    fun stop() { rec?.stopListening() }

    fun destroy() { rec?.cancel(); rec?.destroy(); rec = null }
}
