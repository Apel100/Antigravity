package id.vern.antigravity.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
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
enum class VoiceInputLanguage(val code: String, val label: String) {
    AUTO_BN_EN("auto_bn_en", "Auto (বাংলা + English)"),
    BANGLA("bn-BD", "বাংলা (Bangladesh)"),
    ENGLISH("en-US", "English (US)"),
    SYSTEM("system", "System Default");

    companion object {
        fun fromCode(code: String?): VoiceInputLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: AUTO_BN_EN
    }
}

object VoiceAssistantManager {
    private const val PREFS_NAME = "antigravity_voice_prefs"
    private const val KEY_VOICE_INPUT_LANGUAGE = "voice_input_language"
    private const val EXTRA_ADDITIONAL_LANGUAGES = "android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES"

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

    private val mutableVoiceInputLanguage = MutableStateFlow(VoiceInputLanguage.AUTO_BN_EN)
    val voiceInputLanguage: StateFlow<VoiceInputLanguage> = mutableVoiceInputLanguage.asStateFlow()

    @Volatile
    private var voiceLangLoaded = false

    fun getVoiceInputLanguage(context: Context): VoiceInputLanguage {
        if (!voiceLangLoaded) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val saved = VoiceInputLanguage.fromCode(prefs.getString(KEY_VOICE_INPUT_LANGUAGE, null))
            mutableVoiceInputLanguage.value = saved
            voiceLangLoaded = true
        }
        return mutableVoiceInputLanguage.value
    }

    fun setVoiceInputLanguage(context: Context, language: VoiceInputLanguage) {
        mutableVoiceInputLanguage.value = language
        voiceLangLoaded = true
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VOICE_INPUT_LANGUAGE, language.code)
            .apply()
    }

    fun buildSpeechRecognizerIntent(context: Context, prompt: String): Intent {
        val lang = getVoiceInputLanguage(context)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            when (lang) {
                VoiceInputLanguage.AUTO_BN_EN -> {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
                    putExtra(EXTRA_ADDITIONAL_LANGUAGES, arrayOf("en-US"))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                            arrayListOf("bn-BD", "en-US")
                        )
                    }
                }
                VoiceInputLanguage.BANGLA -> {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "bn-BD")
                }
                VoiceInputLanguage.ENGLISH -> {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                }
                VoiceInputLanguage.SYSTEM -> {
                    // Use the device's default locale without overriding EXTRA_LANGUAGE.
                }
            }
        }
    }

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

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mutableIsSpeaking.value = false
                            onCompleteCallback = null
                        }
                    })
                    isReady = true
                    val p = pendingUtterance
                    pendingUtterance = null
                    if (p != null) mainHandler.post { p() }
                } else {
                    isReady = false
                    pendingUtterance = null
                    runCatching { tts?.shutdown() }
                    tts = null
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
            val targetLocale = if (speech.any { it in '\u0980'..'\u09FF' }) {
                Locale.forLanguageTag("bn-BD")
            } else {
                Locale.getDefault()
            }
            val langResult = runCatching { tts?.setLanguage(targetLocale) }.getOrNull()
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                runCatching { tts?.language = Locale.getDefault() }
            }
            onCompleteCallback = onFinished
            mutableIsSpeaking.value = true
            val id = UUID.randomUUID().toString()
            tts?.speak(speech, TextToSpeech.QUEUE_FLUSH, null, id)
        }
    }

    fun stop() {
        pendingUtterance = null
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
