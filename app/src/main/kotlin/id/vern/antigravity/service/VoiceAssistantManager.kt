package id.vern.antigravity.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Zero-cost hands-free voice output helper built on Android's native TextToSpeech,
 * automatically stripping code blocks and markdown punctuation for natural speech.
 */
object VoiceAssistantManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady: Boolean = false
    private var pendingUtterance: (() -> Unit)? = null
    private var onCompleteCallback: (() -> Unit)? = null

    private val mutableIsVoiceLoopEnabled = MutableStateFlow(false)
    val isVoiceLoopEnabled: StateFlow<Boolean> = mutableIsVoiceLoopEnabled.asStateFlow()

    private val mutableIsSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = mutableIsSpeaking.asStateFlow()

    @Volatile
    var lastSpokenMessageId: String? = null

    fun setVoiceLoopEnabled(enabled: Boolean) {
        mutableIsVoiceLoopEnabled.value = enabled
        if (!enabled) {
            stop()
        }
    }

    fun toggleVoiceLoop(): Boolean {
        val next = !mutableIsVoiceLoopEnabled.value
        setVoiceLoopEnabled(next)
        return next
    }

    fun stripMarkdownForSpeech(raw: String): String {
        val noCode = raw
            .replace(Regex("```[\\s\\S]*?```"), " Code block included in chat. ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("^[-*>+]\\s+", RegexOption.MULTILINE), "")
            .replace(Regex("[*_~]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (noCode.length > 1500) noCode.take(1500) + "..." else noCode
    }

    private fun ensureTts(context: Context, onInitialized: () -> Unit) {
        val existing = tts
        if (existing != null && isReady) {
            onInitialized()
            return
        }
        pendingUtterance = onInitialized
        if (existing == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mutableIsSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            mutableIsSpeaking.value = false
                            val cb = onCompleteCallback
                            onCompleteCallback = null
                            if (cb != null) {
                                mainHandler.post { cb() }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mutableIsSpeaking.value = false
                            onCompleteCallback = null
                        }
                    })
                    isReady = true
                    val p = pendingUtterance
                    pendingUtterance = null
                    p?.invoke()
                } else {
                    isReady = false
                }
            }
        }
    }

    fun speakResponse(context: Context, rawText: String, onFinished: (() -> Unit)? = null) {
        val speech = stripMarkdownForSpeech(rawText)
        if (speech.isBlank()) {
            onFinished?.invoke()
            return
        }
        ensureTts(context) {
            onCompleteCallback = onFinished
            mutableIsSpeaking.value = true
            val id = UUID.randomUUID().toString()
            tts?.speak(speech, TextToSpeech.QUEUE_FLUSH, null, id)
        }
    }

    fun stop() {
        onCompleteCallback = null
        mutableIsSpeaking.value = false
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
    }
}
