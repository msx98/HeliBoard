// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionService
import android.util.Log
import android.view.inputmethod.InputConnection
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.keyboard.KeyboardSwitcher

/** Use the device's speech service when a separate voice IME is not enabled. */
class PersonalVoiceInput(private val ime: LatinIME) {
    private var recognizer: SpeechRecognizer? = null
    private var processing = false
    companion object { private const val TAG = "PersonalVoiceInput" }

    private fun findWhisperService(): ComponentName? {
        // Prefer the optional RMS-enabled offline service over the stock offline app.
        val packages = listOf("org.woheller69.whisper.personal", "org.woheller69.whisper")
        val available = ime.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        return packages.firstNotNullOfOrNull { pkg ->
            available.firstOrNull { it.serviceInfo.packageName == pkg &&
                it.serviceInfo.name == "com.whispertflite.WhisperRecognitionService" && it.serviceInfo.enabled }
                ?.let { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
        }
    }

    fun canRecognizeInPlace() = recognizer != null || findWhisperService() != null ||
        SpeechRecognizer.isRecognitionAvailable(ime) || SpeechRecognizer.isOnDeviceRecognitionAvailable(ime)

    private fun indicator(active: Boolean, processing: Boolean = false, level: Float = 0f) {
        KeyboardSwitcher.getInstance().setVoiceIndicator(active, processing, level)
    }

    fun toggle() {
        recognizer?.let {
            // Second tap finishes the utterance early.
            if (!processing) {
                showProcessing()
                it.stopListening()
            }
            return
        }
        val whisperService = findWhisperService()
        val hasDefault = SpeechRecognizer.isRecognitionAvailable(ime)
        val hasOnDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(ime)
        if (whisperService == null && !hasDefault && !hasOnDevice) {
            toast(R.string.personal_voice_no_service)
            return
        }
        if (ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                ime.startActivity(Intent(ime, VoicePermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                toast(R.string.personal_voice_permission)
            }
            return
        }
        val connection = ime.currentInputConnection ?: return
        val language = RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()
        val available = ime.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .joinToString { "${it.serviceInfo.packageName}/${it.serviceInfo.name}" }
        Log.i(TAG, "Speech service: default=$hasDefault, onDevice=$hasOnDevice, locale=$language, services=$available")
        // True on-device recognition is preferred. The standard provider handles its own
        // network/model policy; requesting offline mode from it can fail even for English.
        // If Whisper is installed, keep recognition offline and do not fall back to Google.
        startRecognition(connection, language, onDevice = whisperService == null && hasOnDevice,
            allowDefaultFallback = whisperService == null && hasOnDevice && hasDefault, component = whisperService)
    }

    private fun startRecognition(connection: InputConnection, language: String,
                                 onDevice: Boolean, allowDefaultFallback: Boolean,
                                 component: ComponentName? = null) {
        val mode = if (component != null) "Whisper offline" else if (onDevice) "on-device" else "system"
        try {
            val speech = if (component != null) SpeechRecognizer.createSpeechRecognizer(ime, component)
                else if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(ime)
                else SpeechRecognizer.createSpeechRecognizer(ime)
            recognizer = speech
            indicator(true)
            var speechStarted = false
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (recognizer === speech && !processing) indicator(true)
                }
                override fun onBeginningOfSpeech() { speechStarted = true }
                override fun onRmsChanged(rmsdB: Float) {
                    if (recognizer === speech && !processing && rmsdB.isFinite()) {
                        indicator(true, level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                    }
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { if (recognizer === speech) showProcessing() }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (recognizer !== speech || !isCurrentEditor(connection)) return
                    val draft = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!draft.isNullOrBlank()) KeyboardSwitcher.getInstance().setVoiceDraft(draft)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onError(error: Int) {
                    if (recognizer !== speech) return
                    Log.w(TAG, "Recognition error=$error mode=$mode locale=$language")
                    close()
                    // Retry only setup/model failures, before a spoken utterance has begun.
                    if (allowDefaultFallback && !speechStarted && canFallback(error)
                        && isCurrentEditor(connection)) {
                        startRecognition(connection, language, false, false)
                    } else {
                        showRecognitionError(error, mode, language)
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== speech) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    close()
                    if (!text.isNullOrBlank() && isCurrentEditor(connection)) {
                        ime.onTextInput(text)
                    } else if (text.isNullOrBlank()) {
                        showRecognitionError(SpeechRecognizer.ERROR_NO_MATCH, mode, language)
                    } else {
                        Log.i(TAG, "Recognition result discarded after editor changed: mode=$mode locale=$language")
                    }
                }
            })
            // Normalize language-only English tags for providers that expect a region.
            val recognitionLanguage = when (language) {
                "en" -> "en-US"
                "he", "iw" -> "he-IL"
                else -> language
            }
            speech.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLanguage)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (component != null) putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                if (onDevice || component != null) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            })
        } catch (e: Exception) {
            close()
            Log.w(TAG, "Recognition startup failed: mode=$mode locale=$language", e)
            if (allowDefaultFallback && isCurrentEditor(connection)) {
                startRecognition(connection, language, false, false)
            } else {
                val code = if (e is SecurityException) SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    else SpeechRecognizer.ERROR_CLIENT
                showRecognitionError(code, mode, language)
            }
        }
    }

    private fun isCurrentEditor(connection: InputConnection) =
        ime.currentInputConnection === connection && ime.isInputViewShown &&
            Settings.getValues().mShowsVoiceInputKey

    private fun canFallback(error: Int) = error in setOf(
        SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
    )

    private fun showRecognitionError(error: Int, mode: String, language: String) {
        val detail = when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
            SpeechRecognizer.ERROR_AUDIO -> "Could not record audio"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Language model not downloaded"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Language not supported by this service"
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error"
            SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service busy"
            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Speech service unavailable"
            SpeechRecognizer.ERROR_CLIENT -> "Speech service could not start"
            else -> "Speech recognition failed"
        }
        Toast.makeText(ime, "$detail (error $error, $mode, $language)", Toast.LENGTH_LONG).show()
    }

    fun close() {
        processing = false
        indicator(false)
        KeyboardSwitcher.getInstance().setVoiceDraft(null)
        val previous = recognizer ?: return
        recognizer = null
        previous.cancel()
        previous.destroy()
    }

    private fun showProcessing() {
        processing = true
        indicator(false, true)
    }

    private fun toast(id: Int) = Toast.makeText(ime, id, Toast.LENGTH_SHORT).show()

}

/** Only requested after a deliberate press of the microphone button. */
class VoicePermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val message = if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            R.string.personal_voice_tap_again else R.string.personal_voice_permission
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }
}
