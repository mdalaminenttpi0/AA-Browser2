package com.example.browser

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID

data class TtsUiState(
    val isSpeaking: Boolean = false,
    val title: String = "",
    val speechRate: Float = 1.0f,
    val isReady: Boolean = false
)

class BrowserTtsManager(
    context: Context,
    private val onAudioSessionCreated: (Int) -> Unit = {}
) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private var pendingText: Pair<String, String>? = null
    private var ttsAudioSessionId: Int = AudioManager.ERROR

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _state.update { it.copy(isSpeaking = true) }
                }

                override fun onDone(utteranceId: String?) {
                    _state.update { it.copy(isSpeaking = false) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _state.update { it.copy(isSpeaking = false) }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _state.update { it.copy(isSpeaking = false) }
                }
            })
            _state.update { it.copy(isReady = true) }
            pendingText?.let { (title, text) ->
                pendingText = null
                speak(title, text)
            }
        }
    }

    fun speak(title: String, rawText: String) {
        val cleaned = rawText.replace(Regex("\\s+"), " ").trim().take(12000)
        if (cleaned.isBlank()) return

        val engine = tts ?: return
        if (!_state.value.isReady) {
            pendingText = title to cleaned
            return
        }

        if (ttsAudioSessionId <= 0) {
            val generated = runCatching { audioManager?.generateAudioSessionId() ?: AudioManager.ERROR }
                .getOrDefault(AudioManager.ERROR)
            if (generated > 0) {
                ttsAudioSessionId = generated
            }
        }
        if (ttsAudioSessionId > 0) {
            onAudioSessionCreated(ttsAudioSessionId)
        }
        val params = Bundle().apply {
            if (ttsAudioSessionId > 0) {
                putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, ttsAudioSessionId)
            }
        }

        engine.setSpeechRate(_state.value.speechRate)
        _state.update { it.copy(isSpeaking = true, title = title) }
        val chunkSize = 3500
        val chunks = cleaned.chunked(chunkSize)
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunk, mode, params, UUID.randomUUID().toString())
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 2.0f)
        _state.update { it.copy(speechRate = clamped) }
        tts?.setSpeechRate(clamped)
    }

    fun stop() {
        pendingText = null
        tts?.stop()
        _state.update { it.copy(isSpeaking = false) }
    }

    fun shutdown() {
        pendingText = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
