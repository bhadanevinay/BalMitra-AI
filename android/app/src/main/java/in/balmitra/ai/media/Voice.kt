package `in`.balmitra.ai.media

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes as PlatformAudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.BreakIterator
import java.util.Locale

data class NarrationState(
    val playing: Boolean = false,
    val available: Boolean = false,
    val sentence: Int = 0,
    val speed: Float = 1f,
    val source: String = "native",
    val error: Boolean = false,
)

interface NarrationEngine {
    fun play(text: String, language: String)
    fun pause()
    fun close()
}

class DeviceNarration(context: Context) : NarrationEngine {
    private val mutable = MutableStateFlow(NarrationState())
    val state = mutable.asStateFlow()
    private var ready = false
    private var pendingPlay = false
    private var sentences = listOf<String>()
    private var language = "en"
    private var text = ""
    private val handler = Handler(Looper.getMainLooper())
    private var pending: (() -> Unit)? = null

    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        handler.post {
            pending?.invoke()
            pending = null
            if (ready && pendingPlay && mutable.value.available) {
                pendingPlay = false
                mutable.value = mutable.value.copy(playing = true, source = "native")
                speakCurrent()
            }
        }
    }

    init {
        tts.setAudioAttributes(
            PlatformAudioAttributes.Builder()
                .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                .setContentType(PlatformAudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                handler.post {
                    if (mutable.value.playing) {
                        if (mutable.value.sentence < sentences.lastIndex) {
                            mutable.value = mutable.value.copy(sentence = mutable.value.sentence + 1)
                            speakCurrent()
                        } else {
                            mutable.value = mutable.value.copy(playing = false, sentence = 0)
                        }
                    }
                }
            }

            @Deprecated("Platform callback")
            override fun onError(id: String?) {
                handler.post { mutable.value = mutable.value.copy(playing = false, error = true) }
            }
        })
    }

    fun configure(text: String, language: String) {
        if (this.text == text && this.language == language && ready) return
        pause()
        this.text = text
        this.language = language
        val iterator = BreakIterator.getSentenceInstance(Locale.forLanguageTag(language))
        iterator.setText(text)
        val list = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            text.substring(start, end).trim().takeIf { it.isNotBlank() }?.let { list += it }
            start = end
            end = iterator.next()
        }
        sentences = list.ifEmpty { listOf(text) }
        val setup = {
            val locale = Locale.forLanguageTag(language)
            val voice = tts.voices?.firstOrNull { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
                ?: tts.voices?.firstOrNull { it.locale.language == locale.language }
            val supported = tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
            if (voice != null && supported) {
                tts.language = locale
                tts.voice = voice
                mutable.value = mutable.value.copy(available = true, error = false, sentence = 0)
            } else if (supported || tts.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE) {
                mutable.value = mutable.value.copy(available = true, error = false, sentence = 0)
            } else {
                mutable.value = mutable.value.copy(available = false, error = true)
            }
        }
        if (ready) setup() else pending = setup
    }

    override fun play(text: String, language: String) {
        configure(text, language)
        if (!ready) {
            pendingPlay = true
            return
        }
        if (!mutable.value.available) return
        pendingPlay = false
        mutable.value = mutable.value.copy(playing = true, source = "native")
        speakCurrent()
    }

    private fun speakCurrent() {
        if (sentences.isEmpty()) return
        tts.setSpeechRate(mutable.value.speed)
        tts.speak(sentences[mutable.value.sentence.coerceIn(sentences.indices)], TextToSpeech.QUEUE_FLUSH, null, "sentence-${mutable.value.sentence}")
    }

    override fun pause() {
        pendingPlay = false
        mutable.value = mutable.value.copy(playing = false)
        tts.stop()
    }

    fun replay() {
        pause()
        mutable.value = mutable.value.copy(sentence = 0)
        play(text, language)
    }

    fun move(delta: Int) {
        pause()
        mutable.value = mutable.value.copy(sentence = (mutable.value.sentence + delta).coerceIn(0, maxOf(0, sentences.lastIndex)))
    }

    fun speed() {
        val next = when (mutable.value.speed) {
            .8f -> 1f
            1f -> 1.2f
            else -> .8f
        }
        mutable.value = mutable.value.copy(speed = next)
        tts.setSpeechRate(next)
    }

    override fun close() {
        pending = null
        pendingPlay = false
        pause()
        tts.shutdown()
    }
}

class RecordedNarration(context: Context) {
    val player = ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
    private var loadedUrl: String? = null

    fun playSignedUrl(url: String, speed: Float = 1f) {
        require(url.startsWith("https://"))
        if (loadedUrl != url) {
            loadedUrl = url
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
        }
        player.setPlaybackSpeed(speed)
        player.playWhenReady = true
        player.play()
    }

    fun resume(speed: Float = 1f) {
        player.setPlaybackSpeed(speed)
        player.playWhenReady = true
        player.play()
    }

    fun hasLoaded(): Boolean = loadedUrl != null

    fun pause() {
        player.playWhenReady = false
        player.pause()
    }

    fun replay(speed: Float = 1f) {
        player.seekTo(0)
        player.setPlaybackSpeed(speed)
        player.playWhenReady = true
        player.play()
    }

    fun seekBy(deltaMs: Long) {
        val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0, duration))
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
    }

    fun close() {
        loadedUrl = null
        player.release()
    }
}

class HybridNarration(context: Context) : NarrationEngine {
    val device = DeviceNarration(context)
    private val recorded = RecordedNarration(context)
    private val mutable = MutableStateFlow(NarrationState())
    val state = mutable.asStateFlow()
    private var currentText = ""
    private var currentLanguage = "en"
    private var remoteFailed = false

    init {
        recorded.player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (mutable.value.source == "remote") {
                    mutable.value = mutable.value.copy(playing = isPlaying)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (mutable.value.source == "remote" && playbackState == Player.STATE_ENDED) {
                    recorded.pause()
                    recorded.player.seekTo(0)
                    mutable.value = mutable.value.copy(playing = false)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                remoteFailed = true
                recorded.pause()
                mutable.value = mutable.value.copy(source = "native", playing = false)
                if (currentText.isNotBlank()) {
                    device.play(currentText, currentLanguage)
                    syncFromDevice()
                }
            }
        })
    }

    fun configure(text: String, language: String) {
        currentText = text
        currentLanguage = language
        device.configure(text, language)
        if (mutable.value.source == "native") {
            syncFromDevice()
        }
    }

    fun syncFromDevice() {
        val d = device.state.value
        mutable.value = d.copy(source = "native")
    }

    fun playRemote(url: String, text: String, language: String) {
        currentText = text
        currentLanguage = language
        device.pause()
        remoteFailed = false
        mutable.value = mutable.value.copy(source = "remote", available = true, error = false, playing = true)
        recorded.playSignedUrl(url, mutable.value.speed)
    }

    fun resumeRemote() {
        if (hasRemoteReady()) {
            recorded.resume(mutable.value.speed)
            mutable.value = mutable.value.copy(playing = true)
        }
    }

    fun hasRemoteReady(): Boolean = !remoteFailed && recorded.hasLoaded()

    override fun play(text: String, language: String) {
        currentText = text
        currentLanguage = language
        recorded.pause()
        mutable.value = mutable.value.copy(source = "native")
        device.play(text, language)
        syncFromDevice()
    }

    override fun pause() {
        if (mutable.value.source == "remote") {
            recorded.pause()
            mutable.value = mutable.value.copy(playing = false)
        } else {
            device.pause()
            syncFromDevice()
        }
    }

    fun replay() {
        if (mutable.value.source == "remote" && hasRemoteReady()) {
            recorded.replay(mutable.value.speed)
            mutable.value = mutable.value.copy(playing = true)
        } else {
            device.replay()
            syncFromDevice()
        }
    }

    fun move(delta: Int) {
        if (mutable.value.source == "remote" && hasRemoteReady()) {
            recorded.seekBy(delta * 10_000L)
        } else {
            device.move(delta)
            syncFromDevice()
        }
    }

    fun speed() {
        if (mutable.value.source == "remote") {
            val next = when (mutable.value.speed) {
                .8f -> 1f
                1f -> 1.2f
                else -> .8f
            }
            mutable.value = mutable.value.copy(speed = next)
            recorded.setSpeed(next)
        } else {
            device.speed()
            syncFromDevice()
        }
    }

    override fun close() {
        recorded.close()
        device.close()
    }
}

class OfflineSpeech(
    context: Context,
    private val onText: (String) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onError: (Int) -> Unit,
    private val onFallbackIntent: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stop = Runnable { stop() }
    private var isActive = false

    private fun networkAvailable() = SpeechRecognizer.isRecognitionAvailable(appContext)
    private fun onDeviceAvailable() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)

    fun available() = networkAvailable() || onDeviceAvailable()

    fun recognitionIntent(language: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag(language))
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    private fun localeTag(language: String) = when (language) {
        "hi" -> "hi-IN"
        "mr" -> "mr-IN"
        else -> "en-IN"
    }

    fun start(language: String) {
        if (!available()) {
            onFallbackIntent()
            return
        }
        cancel()
        val useNetwork = networkAvailable()
        recognizer = if (useNetwork) {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        } else if (Build.VERSION.SDK_INT >= 31) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            null
        }
        if (recognizer == null) {
            onFallbackIntent()
            return
        }
        recognizer!!.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isActive = true
                onListening(true)
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isActive = false
                onListening(false)
                handler.removeCallbacks(stop)
            }

            override fun onError(error: Int) {
                isActive = false
                onListening(false)
                handler.removeCallbacks(stop)
                val needsSystemDialog = error in listOf(
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    11, // ERROR_SERVER_DISCONNECTED
                )
                if (needsSystemDialog) {
                    cancel()
                    onFallbackIntent()
                } else {
                    onError(error)
                }
            }

            override fun onResults(results: Bundle?) {
                isActive = false
                onListening(false)
                handler.removeCallbacks(stop)
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onText(it.take(500)) }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                    onText(it.take(500))
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = recognitionIntent(language).apply {
            if (!useNetwork) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try {
            recognizer!!.startListening(intent)
            isActive = true
            onListening(true)
            handler.postDelayed(stop, 30000)
        } catch (_: Exception) {
            cancel()
            onFallbackIntent()
        }
    }

    fun stop() {
        handler.removeCallbacks(stop)
        if (isActive) {
            runCatching { recognizer?.stopListening() }
            isActive = false
        }
        onListening(false)
    }

    fun cancel() {
        handler.removeCallbacks(stop)
        isActive = false
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        onListening(false)
    }
}
