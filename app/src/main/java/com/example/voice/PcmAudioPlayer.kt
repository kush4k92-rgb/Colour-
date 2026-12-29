package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sqrt

/**
 * Plays provider-API audio output:
 * - Low-latency streaming PCM16 (24 kHz mono) via AudioTrack for Gemini Live, OpenAI Realtime, and Gemini TTS
 * - Encoded MP3/WAV playback via MediaPlayer for OpenAI /audio/speech TTS
 */
class PcmAudioPlayer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var audioTrack: AudioTrack? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null
    private var currentSampleRate: Int = 24_000

    @Volatile
    private var stopped = false

    fun preparePcmStream(sampleRate: Int = 24_000) {
        if (audioTrack != null && currentSampleRate == sampleRate) return
        releasePcmTrack()
        stopped = false
        currentSampleRate = sampleRate
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufSize = maxOf(minBuf * 2, sampleRate / 2)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .apply { play() }
    }

    fun writePcmChunk(pcm: ByteArray, sampleRate: Int = 24_000, onAmplitude: (Float) -> Unit) {
        if (stopped || pcm.isEmpty()) return
        preparePcmStream(sampleRate)
        val track = audioTrack ?: return
        val rms = computeRms(pcm)
        onAmplitude((rms / 7500f).coerceIn(0f, 1f))
        runCatching { track.write(pcm, 0, pcm.size) }
    }

    fun playPcmBuffer(
        pcm: ByteArray,
        sampleRate: Int = 24_000,
        onAmplitude: (Float) -> Unit,
        onComplete: () -> Unit,
    ) {
        stop()
        stopped = false
        scope.launch {
            preparePcmStream(sampleRate)
            val chunkSize = 4800 // ~100ms at 24kHz PCM16
            var offset = 0
            while (offset < pcm.size && !stopped) {
                val end = minOf(offset + chunkSize, pcm.size)
                val slice = pcm.copyOfRange(offset, end)
                writePcmChunk(slice, sampleRate, onAmplitude)
                offset = end
            }
            onAmplitude(0f)
            releasePcmTrack()
            withContext(Dispatchers.Main) {
                if (!stopped) onComplete()
            }
        }
    }

    fun playEncodedAudio(
        audioBytes: ByteArray,
        extension: String,
        onAmplitude: (Float) -> Unit,
        onComplete: () -> Unit,
        onError: (String) -> Unit,
    ) {
        stop()
        stopped = false
        scope.launch {
            val file = runCatching {
                File.createTempFile("vesper_tts_", ".$extension", context.cacheDir).apply {
                    writeBytes(audioBytes)
                }
            }.getOrElse {
                withContext(Dispatchers.Main) { onError(it.message ?: "Could not buffer TTS audio.") }
                return@launch
            }
            activeTempFile = file
            withContext(Dispatchers.Main) {
                try {
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        setDataSource(file.absolutePath)
                        setOnCompletionListener {
                            onAmplitude(0f)
                            stop()
                            onComplete()
                        }
                        setOnErrorListener { _, what, _ ->
                            onAmplitude(0f)
                            stop()
                            onError("Audio playback error ($what).")
                            true
                        }
                        prepare()
                        onAmplitude(0.55f)
                        start()
                    }
                    mediaPlayer = mp
                } catch (e: Exception) {
                    onAmplitude(0f)
                    stop()
                    onError(e.message ?: "Failed to play synthesized audio.")
                }
            }
        }
    }

    fun stop() {
        stopped = true
        releasePcmTrack()
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        activeTempFile?.let { runCatching { it.delete() } }
        activeTempFile = null
    }

    fun release() {
        stop()
    }

    private fun releasePcmTrack() {
        audioTrack?.let { tr ->
            runCatching {
                tr.pause()
                tr.flush()
                tr.release()
            }
        }
        audioTrack = null
    }

    private fun computeRms(bytes: ByteArray): Float {
        val samples = bytes.size / 2
        if (samples <= 0) return 0f
        var sum = 0.0
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sum += (sample * sample).toDouble()
            i += 2
        }
        return sqrt(sum / samples).toFloat()
    }
}
