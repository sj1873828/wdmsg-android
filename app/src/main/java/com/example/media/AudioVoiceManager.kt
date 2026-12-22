package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.data.WebDavClient
import com.example.model.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import java.io.File
import java.io.IOException

data class AudioPlaybackState(
    val currentMsgId: String? = null,
    val currentMsgUsername: String? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0,
    val speed: Float = 1.0f
) {
    val progressPct: Float
        get() = if (durationMs > 0) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val currentTimeStr: String
        get() {
            val sec = (currentPositionMs / 1000) % 60
            val min = (currentPositionMs / 1000) / 60
            return String.format("%02d:%02d", min, sec)
        }

    val durationTimeStr: String
        get() {
            val sec = (durationMs / 1000) % 60
            val min = (durationMs / 1000) / 60
            return String.format("%02d:%02d", min, sec)
        }
}

class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var amplitudeJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    private val _isRecordingFlow = MutableStateFlow(false)
    val isRecordingFlow: StateFlow<Boolean> = _isRecordingFlow.asStateFlow()

    private val _amplitudesFlow = MutableStateFlow<List<Float>>(emptyList())
    val amplitudesFlow: StateFlow<List<Float>> = _amplitudesFlow.asStateFlow()

    private val _recordingDurationSecFlow = MutableStateFlow(0)
    val recordingDurationSecFlow: StateFlow<Int> = _recordingDurationSecFlow.asStateFlow()

    fun start(): Boolean {
        try {
            cancel()

            // Try Opus at 16 kbps inside OGG container on Android 10+ (API 29+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val opusFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.ogg")
                val sampleRates = intArrayOf(48000, 16000)
                for (rate in sampleRates) {
                    if (tryPrepareRecorder(
                            file = opusFile,
                            outputFormat = MediaRecorder.OutputFormat.OGG,
                            audioEncoder = MediaRecorder.AudioEncoder.OPUS,
                            sampleRate = rate,
                            bitRate = 16000,
                            channels = 1
                        )
                    ) {
                        outputFile = opusFile
                        startAmplitudeTracker()
                        return true
                    }
                }
                opusFile.delete()
            }

            // Fallback for Android 7-9 (API 24-28) or devices without OGG/Opus MediaRecorder:
            // AAC at 16 kbps mono in MPEG_4 (.m4a)
            val aacFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            if (tryPrepareRecorder(
                    file = aacFile,
                    outputFormat = MediaRecorder.OutputFormat.MPEG_4,
                    audioEncoder = MediaRecorder.AudioEncoder.AAC,
                    sampleRate = 16000,
                    bitRate = 16000,
                    channels = 1
                )
            ) {
                outputFile = aacFile
                startAmplitudeTracker()
                return true
            }
            aacFile.delete()
            cancel()
            return false
        } catch (e: Exception) {
            Log.e("VoiceRecorder", "Failed to start recording", e)
            cancel()
            return false
        }
    }

    private fun tryPrepareRecorder(
        file: File,
        outputFormat: Int,
        audioEncoder: Int,
        sampleRate: Int,
        bitRate: Int,
        channels: Int
    ): Boolean {
        var rec: MediaRecorder? = null
        return try {
            rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(outputFormat)
            rec.setAudioEncoder(audioEncoder)
            rec.setAudioChannels(channels)
            rec.setAudioSamplingRate(sampleRate)
            rec.setAudioEncodingBitRate(bitRate)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            true
        } catch (e: Exception) {
            Log.w("VoiceRecorder", "Recorder config failed (fmt=$outputFormat enc=$audioEncoder rate=$sampleRate): ${e.message}")
            try {
                rec?.reset()
            } catch (_: Exception) {}
            try {
                rec?.release()
            } catch (_: Exception) {}
            false
        }
    }

    private fun startAmplitudeTracker() {
        _isRecordingFlow.value = true
        _amplitudesFlow.value = emptyList()
        _recordingDurationSecFlow.value = 0

        var ticks = 0
        amplitudeJob = scope.launch {
            while (isActive) {
                delay(100)
                ticks++
                if (ticks % 10 == 0) {
                    _recordingDurationSecFlow.value = ticks / 10
                }
                val amp = try {
                    recorder?.maxAmplitude ?: 0
                } catch (_: Exception) { 0 }
                val norm = (amp / 32767f).coerceIn(0.05f, 1f)
                val list = _amplitudesFlow.value.toMutableList()
                if (list.size > 40) list.removeAt(0)
                list.add(norm)
                _amplitudesFlow.value = list
            }
        }
    }

    fun stop(): File? {
        amplitudeJob?.cancel()
        amplitudeJob = null
        _isRecordingFlow.value = false

        return try {
            recorder?.stop()
            recorder?.release()
            recorder = null
            outputFile
        } catch (e: Exception) {
            Log.e("VoiceRecorder", "Error stopping recorder", e)
            recorder?.release()
            recorder = null
            null
        }
    }

    fun cancel() {
        amplitudeJob?.cancel()
        amplitudeJob = null
        _isRecordingFlow.value = false
        try {
            recorder?.stop()
        } catch (_: Exception) {}
        try {
            recorder?.release()
        } catch (_: Exception) {}
        recorder = null
        outputFile?.delete()
        outputFile = null
        _amplitudesFlow.value = emptyList()
        _recordingDurationSecFlow.value = 0
    }
}

class GlobalAudioPlayer(
    private val context: Context,
    private val webDavClient: WebDavClient
) {
    private var mediaPlayer: MediaPlayer? = null
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var progressJob: Job? = null

    private val _playbackState = MutableStateFlow(AudioPlaybackState())
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    private var playlist: List<ChatMessage> = emptyList()
    private var onAudioListenedCallback: ((String) -> Unit)? = null

    fun setOnAudioListenedListener(listener: (String) -> Unit) {
        onAudioListenedCallback = listener
    }

    fun setPlaylist(messages: List<ChatMessage>) {
        playlist = messages.filter { it.media?.type == "voice" }
    }

    fun playMessage(msg: ChatMessage) {
        val audioUrl = msg.media?.url ?: return
        val current = _playbackState.value

        if (current.currentMsgId == msg.id) {
            togglePlay()
            return
        }

        stop()

        _playbackState.value = _playbackState.value.copy(
            currentMsgId = msg.id,
            currentMsgUsername = msg.username,
            isPlaying = false,
            currentPositionMs = 0
        )

        scope.launch(Dispatchers.IO) {
            try {
                val cacheDir = File(context.cacheDir, "audio_cache").apply { mkdirs() }
                val rawName = msg.media.name?.ifBlank { null }
                    ?: (if (audioUrl.isNotBlank()) audioUrl.substringAfterLast('/') else msg.id)
                val safeFileName = rawName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").let {
                    if (it.endsWith(".m4a") || it.endsWith(".mp3") || it.endsWith(".aac") ||
                        it.endsWith(".ogg") || it.endsWith(".opus") || it.endsWith(".webm")
                    ) it else "$it.ogg"
                }
                val localFile = File(cacheDir, safeFileName)

                if (!localFile.exists() || localFile.length() == 0L) {
                    val bytes = webDavClient.downloadBytes(audioUrl)
                    if (bytes != null && bytes.isNotEmpty()) {
                        localFile.writeBytes(bytes)
                    }
                }

                withContext(Dispatchers.Main) {
                    try {
                        val player = MediaPlayer()
                        mediaPlayer = player

                        if (localFile.exists() && localFile.length() > 0L) {
                            player.setDataSource(localFile.absolutePath)
                        } else {
                            val headers = mutableMapOf<String, String>()
                            val config = webDavClient.config
                            if (config.webDavUsername.isNotBlank()) {
                                headers["Authorization"] = Credentials.basic(config.webDavUsername.trim(), config.webDavPassword)
                            }
                            player.setDataSource(context, Uri.parse(audioUrl), headers)
                        }

                        player.setOnPreparedListener { mp ->
                            applySpeed(_playbackState.value.speed)
                            mp.start()
                            _playbackState.value = _playbackState.value.copy(
                                currentMsgId = msg.id,
                                currentMsgUsername = msg.username,
                                isPlaying = true,
                                durationMs = mp.duration,
                                currentPositionMs = 0
                            )
                            startProgressTracker()
                            onAudioListenedCallback?.invoke(msg.id)
                        }
                        player.setOnCompletionListener {
                            handleAudioEnded()
                        }
                        player.setOnErrorListener { _, what, extra ->
                            Log.e("GlobalAudioPlayer", "MediaPlayer error for $audioUrl: what=$what, extra=$extra")
                            stop()
                            true
                        }
                        player.prepareAsync()
                    } catch (e: Exception) {
                        Log.e("GlobalAudioPlayer", "Error preparing player for: $audioUrl", e)
                        stop()
                    }
                }
            } catch (e: Exception) {
                Log.e("GlobalAudioPlayer", "Error loading audio: $audioUrl", e)
                withContext(Dispatchers.Main) { stop() }
            }
        }
    }

    fun togglePlay() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            _playbackState.value = _playbackState.value.copy(isPlaying = false)
        } else {
            player.start()
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            startProgressTracker()
        }
    }

    fun seekTo(progressFraction: Float) {
        val player = mediaPlayer ?: return
        val targetMs = (progressFraction * player.duration).toInt().coerceIn(0, player.duration)
        player.seekTo(targetMs)
        _playbackState.value = _playbackState.value.copy(currentPositionMs = targetMs)
    }

    fun cycleSpeed() {
        val currentSpeed = _playbackState.value.speed
        val newSpeed = when (currentSpeed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        applySpeed(newSpeed)
        _playbackState.value = _playbackState.value.copy(speed = newSpeed)
    }

    private fun applySpeed(speed: Float) {
        mediaPlayer?.let { player ->
            try {
                val params = player.playbackParams ?: PlaybackParams()
                params.speed = speed
                player.playbackParams = params
            } catch (e: Exception) {
                Log.w("GlobalAudioPlayer", "Error setting playback speed", e)
            }
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
        _playbackState.value = _playbackState.value.copy(
            currentMsgId = null,
            currentMsgUsername = null,
            isPlaying = false,
            currentPositionMs = 0,
            durationMs = 0
        )
    }

    fun playNext() {
        val currentId = _playbackState.value.currentMsgId ?: return
        val idx = playlist.indexOfFirst { it.id == currentId }
        if (idx != -1 && idx < playlist.size - 1) {
            playMessage(playlist[idx + 1])
        } else {
            stop()
        }
    }

    fun playPrevious() {
        val currentId = _playbackState.value.currentMsgId ?: return
        val idx = playlist.indexOfFirst { it.id == currentId }
        if (idx > 0) {
            playMessage(playlist[idx - 1])
        }
    }

    private fun handleAudioEnded() {
        val currentId = _playbackState.value.currentMsgId ?: return
        val idx = playlist.indexOfFirst { it.id == currentId }

        // Find next unlistened note
        if (idx != -1 && idx < playlist.size - 1) {
            var foundNext: ChatMessage? = null
            for (i in (idx + 1) until playlist.size) {
                val candidate = playlist[i]
                foundNext = candidate
                break
            }
            if (foundNext != null) {
                playMessage(foundNext)
                return
            }
        }
        stop()
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(100)
                mediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        _playbackState.value = _playbackState.value.copy(
                            currentPositionMs = player.currentPosition,
                            durationMs = player.duration
                        )
                    }
                }
            }
        }
    }
}
