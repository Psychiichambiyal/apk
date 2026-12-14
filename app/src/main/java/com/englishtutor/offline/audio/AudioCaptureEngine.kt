package com.englishtutor.offline.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Captures 16 kHz mono PCM audio with hardware Acoustic Echo Cancellation (AEC)
 * and runs a lightweight energy-based Voice Activity Detector (VAD) for barge-in.
 *
 * Keeps a 500 ms pre-roll ring buffer so the first syllable that triggers an
 * interruption is preserved and forwarded to the speech recognizer.
 */
class AudioCaptureEngine(
    private val scope: CoroutineScope,
    private val onPcmFrame: (ShortArray) -> Unit,
    private val onBargeIn: () -> Unit,
    private val onAmplitude: (Float) -> Unit
) {
    companion object {
        const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 320 // 20 ms at 16 kHz
        private const val PRE_ROLL_FRAMES = 25 // 500 ms
        private const val BASE_SPEECH_RMS = 950.0
        private const val BARGE_IN_FRAMES_REQUIRED = 6 // ~120 ms of sustained speech
    }

    private var audioRecord: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var captureJob: Job? = null

    @Volatile
    var isAiSpeaking: Boolean = false

    @Volatile
    var autoBargeInEnabled: Boolean = true

    @Volatile
    var isForwardingToStt: Boolean = false

    private val preRollBuffer = ArrayDeque<ShortArray>(PRE_ROLL_FRAMES + 1)
    private var adaptiveNoiseFloor = 300.0
    private var consecutiveSpeechFrames = 0

    @SuppressLint("MissingPermission")
    fun start() {
        if (captureJob?.isActive == true) return

        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 2 * 4)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBufBytes
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return
        }

        if (AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(record.audioSessionId)?.apply {
                enabled = true
            }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply {
                enabled = true
            }
        }

        audioRecord = record
        record.startRecording()

        captureJob = scope.launch(Dispatchers.IO) {
            val frame = ShortArray(FRAME_SAMPLES)
            while (isActive) {
                val read = record.read(frame, 0, frame.size)
                if (read <= 0) continue

                val copy = frame.copyOf(read)
                val rms = computeRms(copy)
                val normalizedAmp = (rms / 6000.0).toFloat().coerceIn(0f, 1f)
                onAmplitude(normalizedAmp)

                // Maintain 500 ms circular pre-roll
                if (preRollBuffer.size >= PRE_ROLL_FRAMES) {
                    preRollBuffer.removeFirst()
                }
                preRollBuffer.addLast(copy)

                if (isAiSpeaking) {
                    if (autoBargeInEnabled) {
                        val threshold = maxOf(BASE_SPEECH_RMS, adaptiveNoiseFloor * 2.8)
                        if (rms > threshold) {
                            consecutiveSpeechFrames++
                            if (consecutiveSpeechFrames >= BARGE_IN_FRAMES_REQUIRED) {
                                consecutiveSpeechFrames = 0
                                isAiSpeaking = false
                                isForwardingToStt = true
                                // Flush pre-roll so the interrupting word isn't clipped
                                preRollBuffer.forEach { onPcmFrame(it) }
                                preRollBuffer.clear()
                                onBargeIn()
                            }
                        } else {
                            consecutiveSpeechFrames = 0
                            // Slowly adapt noise floor during playback
                            adaptiveNoiseFloor = adaptiveNoiseFloor * 0.96 + rms * 0.04
                        }
                    }
                } else {
                    consecutiveSpeechFrames = 0
                    if (isForwardingToStt) {
                        onPcmFrame(copy)
                    } else {
                        adaptiveNoiseFloor = adaptiveNoiseFloor * 0.95 + rms * 0.05
                    }
                }
            }
        }
    }

    fun flushPreRollToStt() {
        isForwardingToStt = true
        preRollBuffer.forEach { onPcmFrame(it) }
        preRollBuffer.clear()
    }

    fun stop() {
        captureJob?.cancel()
        captureJob = null
        try {
            audioRecord?.stop()
        } catch (_: IllegalStateException) {
        }
        aec?.release()
        aec = null
        noiseSuppressor?.release()
        noiseSuppressor = null
        audioRecord?.release()
        audioRecord = null
        preRollBuffer.clear()
    }

    private fun computeRms(samples: ShortArray): Double {
        var sum = 0.0
        for (s in samples) {
            val d = s.toDouble()
            sum += d * d
        }
        return sqrt(sum / samples.size)
    }
}
