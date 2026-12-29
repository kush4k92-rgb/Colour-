package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Captures 16 kHz mono PCM16 microphone audio for provider voice APIs
 * (Gemini Live WS, OpenAI Realtime WS, Whisper STT, Gemini audio STT).
 * Computes real-time RMS amplitude and supports automatic silence end-of-speech detection.
 */
class AudioRecorder {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var isRecording = false

    @Volatile
    private var manualStopRequested = false

    @SuppressLint("MissingPermission")
    fun startRecording(
        enableVadAutoStop: Boolean,
        onPcmChunk: ((ByteArray) -> Unit)? = null,
        onAmplitude: (Float) -> Unit,
        onCompleteWav: (ByteArray) -> Unit,
        onError: (String) -> Unit,
    ) {
        stop()
        manualStopRequested = false

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            onError("Microphone buffer initialization failed on this device.")
            return
        }

        val bufferSize = maxOf(minBuf * 2, CHUNK_BYTES * 2)
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        }.getOrElse {
            onError(it.message ?: "Unable to open microphone.")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("Microphone could not initialize. Check RECORD_AUDIO permission.")
            return
        }

        audioRecord = recorder
        isRecording = true

        recordJob = scope.launch {
            val pcmStream = ByteArrayOutputStream()
            val buffer = ByteArray(CHUNK_BYTES)
            var heardSpeech = false
            var silenceMs = 0L
            var elapsedMs = 0L
            val chunkDurationMs = ((CHUNK_BYTES / 2) * 1000L) / SAMPLE_RATE

            try {
                recorder.startRecording()
                while (isActive && isRecording && !manualStopRequested) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val chunk = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                        val rms = computeRms(chunk, read)
                        val normalized = (rms / 6500f).coerceIn(0f, 1f)
                        onAmplitude(normalized)

                        if (onPcmChunk != null) {
                            onPcmChunk(chunk)
                        }
                        pcmStream.write(chunk)
                        elapsedMs += chunkDurationMs

                        if (enableVadAutoStop) {
                            if (rms > SPEECH_RMS_THRESHOLD) {
                                heardSpeech = true
                                silenceMs = 0L
                            } else if (heardSpeech) {
                                silenceMs += chunkDurationMs
                                if (silenceMs >= END_SILENCE_MS) {
                                    break
                                }
                            } else if (elapsedMs >= INITIAL_NO_SPEECH_TIMEOUT_MS) {
                                break
                            }
                        }

                        if (elapsedMs >= MAX_RECORDING_MS) {
                            break
                        }
                    } else if (read < 0) {
                        onError("Audio read failed ($read).")
                        return@launch
                    }
                }
            } catch (e: Exception) {
                if (isRecording) {
                    onError(e.message ?: "Microphone capture error.")
                    return@launch
                }
            } finally {
                isRecording = false
                onAmplitude(0f)
                runCatching {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                    recorder.release()
                }
                if (audioRecord === recorder) audioRecord = null
            }

            val rawPcm = pcmStream.toByteArray()
            if (rawPcm.size < SAMPLE_RATE / 2) {
                // Less than ~0.25s of 16kHz PCM16 audio
                onError("No speech detected — tap mic and speak.")
            } else {
                onCompleteWav(encodeWav(rawPcm, SAMPLE_RATE, CHANNELS = 1, bitsPerSample = 16))
            }
        }
    }

    fun stopAndFinish() {
        manualStopRequested = true
        isRecording = false
    }

    fun stop() {
        isRecording = false
        manualStopRequested = false
        recordJob?.cancel()
        recordJob = null
        audioRecord?.let { rec ->
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        }
        audioRecord = null
    }

    private fun computeRms(bytes: ByteArray, length: Int): Float {
        var sum = 0.0
        val samples = length / 2
        if (samples <= 0) return 0f
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sum += (sample * sample).toDouble()
            i += 2
        }
        return sqrt(sum / samples).toFloat()
    }

    private fun encodeWav(
        pcmData: ByteArray,
        sampleRate: Int,
        CHANNELS: Int,
        bitsPerSample: Int,
    ): ByteArray {
        val byteRate = sampleRate * CHANNELS * bitsPerSample / 8
        val blockAlign = CHANNELS * bitsPerSample / 8
        val totalDataLen = pcmData.size + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(CHANNELS.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmData.size)
        }.array()
        return header + pcmData
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_BYTES = 3_200 // 100ms of 16kHz PCM16 mono
        private const val SPEECH_RMS_THRESHOLD = 950f
        private const val END_SILENCE_MS = 1_450L
        private const val INITIAL_NO_SPEECH_TIMEOUT_MS = 7_500L
        private const val MAX_RECORDING_MS = 45_000L
    }
}
