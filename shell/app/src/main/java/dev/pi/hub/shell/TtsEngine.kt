package dev.pi.hub.shell

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * L3 系统 TTS 薄封装（来源 pi-hub-android/Tts.kt，语义不降级：分句入队、打断、读完回调）。
 * 朗读文本归一由 web（唯一业务实现）负责；这里只做平台语音调用与音频焦点。
 */
class TtsEngine(context: Context) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var tts: TextToSpeech? = null
    private var focus: AudioFocusRequest? = null
    private var ready = false
    private var remaining = 0
    private var onDone: (() -> Unit)? = null
    private var pending: (() -> Unit)? = null

    var onError: ((String) -> Unit)? = null

    init {
        tts = TextToSpeech(appContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                configureLanguage()
                tts?.setSpeechRate(1.02f)
                Log.i(TAG, "tts_ready")
                val run = pending
                pending = null
                run?.invoke()
            } else {
                Log.w(TAG, "tts_init_failed")
                onError?.invoke("tts_init_failed")
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = tick()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = tick()
            override fun onError(utteranceId: String?, errorCode: Int) = tick()
        })
    }

    private fun configureLanguage() {
        val engine = tts ?: return
        val res = engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallback = engine.setLanguage(Locale.getDefault())
            if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "tts_no_voice_pack")
                onError?.invoke("tts_no_voice_pack")
            }
        }
    }

    fun speak(text: String, done: () -> Unit) {
        stop()
        val chunks = chunkTtsText(text)
        if (chunks.isEmpty()) {
            done()
            return
        }
        onDone = done
        val start = { speakChunks(chunks) }
        if (ready) start() else pending = start
    }

    private fun speakChunks(chunks: List<String>) {
        val engine = tts ?: return
        remaining = chunks.size
        requestFocus()
        chunks.forEachIndexed { index, chunk ->
            val id = "pi-hub-$index-${System.nanoTime()}"
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id)
            }
            val r = engine.speak(
                chunk,
                if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                params,
                id,
            )
            if (r != TextToSpeech.SUCCESS) tick()
        }
    }

    fun stop() {
        pending = null
        onDone = null
        remaining = 0
        tts?.stop()
        abandonFocus()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }

    private fun tick() {
        if (remaining <= 0) return
        remaining -= 1
        if (remaining > 0) return
        val done = onDone
        onDone = null
        abandonFocus()
        done?.invoke()
    }

    private fun requestFocus() {
        if (focus != null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()
        runCatching { audio.requestAudioFocus(request) }
        focus = request
    }

    private fun abandonFocus() {
        val f = focus ?: return
        focus = null
        runCatching { audio.abandonAudioFocusRequest(f) }
    }

    companion object {
        private const val TAG = "PiHubShell"
    }
}
