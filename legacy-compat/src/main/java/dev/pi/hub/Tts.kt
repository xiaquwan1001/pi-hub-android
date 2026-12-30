package dev.pi.hub

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * 系统 TTS 的薄封装：分句入队、打断、读完回调。
 * 不做语音识别 —— 输入法已经覆盖。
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
                val run = pending
                pending = null
                run?.invoke()
            } else {
                onError?.invoke(Strings.t("tts.initFailed"))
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
                onError?.invoke(Strings.t("tts.noVoicePack"))
            }
        }
    }

    fun speak(text: String, done: () -> Unit) {
        stop()
        val chunks = chunk(text)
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

    /** 按句切块，避开 TTS 单条 4000 字符上限。 */
    private fun chunk(text: String, max: Int = 3200): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var rest = clean
        while (rest.length > max) {
            var cut = rest.lastIndexOfAny(charArrayOf('。', '！', '？', '\n', '；', '!', '?', ';', '.'), max)
            if (cut < max / 3) cut = rest.lastIndexOf(' ', max)
            if (cut < max / 3) cut = max
            out += rest.substring(0, cut + 1).trim()
            rest = rest.substring(cut + 1)
        }
        if (rest.isNotBlank()) out += rest.trim()
        return out.filter { it.isNotEmpty() }
    }
}

/**
 * 自动朗读偏好是否开启（dual-client-align-r2 B-13 / R2-03；U2=A：双端补，规范口径 R-2）。
 *
 * 解码持久化形态：`true` / `1` / `"1"` / `"true"` ⇒ 开；其余（`false` / `"0"` / 空 / 坏值）一律关。
 * 默认关（老用户不被打扰）。与网页 `pi-hub-web/model-speech.js#shouldAutoRead` 同口径
 * （跨端夹具 `auto-read-pref-*`）。
 */
internal fun shouldAutoRead(pref: Any?): Boolean = when (pref) {
    is Boolean -> pref
    is Int -> pref == 1
    is String -> pref.trim().lowercase().let { it == "1" || it == "true" }
    else -> false
}

/** markdown → 适合朗读的纯文本（保留代码内容，去掉标记/表格线/链接语法）。 */
fun ttsPlainText(markdown: String): String {
    var s = markdown
    s = s.replace(Regex("```[A-Za-z0-9_+-]*\\n?"), "")
    s = s.replace(Regex("`([^`]*)`"), "$1")
    s = s.replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "")
    s = s.replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
    s = s.replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
    s = s.replace(Regex("\\*\\*|__|~~|\\*"), "")
    s = s.replace(Regex("^\\s*[-*+]\\s+", RegexOption.MULTILINE), "")
    s = s.replace(Regex("^\\s*\\d+[.)]\\s+", RegexOption.MULTILINE), "")
    s = s.replace(Regex("^\\s*>\\s?", RegexOption.MULTILINE), "")
    s = s.replace(Regex("^\\s*\\|?[-:| ]{3,}\\|?\\s*$", RegexOption.MULTILINE), "")
    s = s.replace("|", "，")
    return s.replace(Regex("\n{3,}"), "\n\n").trim()
}
