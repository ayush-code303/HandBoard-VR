package com.handboardvr.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 100% procedural open-source sound synthesizer — zero copyrighted audio assets!
 * Generates:
 * - Calming riverside ambient stream + gentle breeze + occasional morning birdsong
 * - Crisp resonant katana block slice sound effects
 * - Tactile mechanical Air Keyboard key clicks
 */
class SpatialAudioEngine {
    private val sampleRate = 22050
    @Volatile private var ambientRunning = false
    @Volatile var enabled: Boolean = true
    private var ambientThread: Thread? = null

    fun startAmbientNature() {
        if (ambientRunning || !enabled) return
        ambientRunning = true
        ambientThread = thread(isDaemon = true, name = "HandBoardAmbientAudio") {
            val bufSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufSize)
                    .build()
            } catch (_: Exception) {
                ambientRunning = false
                return@thread
            }

            val samples = ShortArray(bufSize / 2)
            var t = 0L
            var smoothNoise = 0f
            var birdPhase = 0f
            var birdTimer = 0f

            try {
                track.play()
                while (ambientRunning && enabled) {
                    val timeSec = t.toFloat() / sampleRate
                    val windEnvelope = 0.35f + 0.25f * sin(2f * PI.toFloat() * timeSec * 0.11f)
                    for (i in samples.indices) {
                        val white = (Random.nextFloat() * 2f - 1f)
                        smoothNoise = smoothNoise * 0.94f + white * 0.06f
                        var mix = smoothNoise * 0.12f * windEnvelope

                        // Occasional soft morning bird chirp harmonic
                        if (birdTimer <= 0f && Random.nextFloat() < 0.000018f) {
                            birdTimer = 0.18f
                            birdPhase = 0f
                        }
                        if (birdTimer > 0f) {
                            val freq = 2350f + 900f * sin(birdTimer * 42f)
                            birdPhase += (2f * PI.toFloat() * freq) / sampleRate
                            mix += sin(birdPhase) * 0.045f * (birdTimer / 0.18f)
                            birdTimer -= 1f / sampleRate
                        }
                        samples[i] = (mix.coerceIn(-0.9f, 0.9f) * Short.MAX_VALUE).toInt().toShort()
                        t++
                    }
                    track.write(samples, 0, samples.size)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun stopAmbientNature() {
        ambientRunning = false
        ambientThread?.interrupt()
        ambientThread = null
    }

    fun playSliceSound(combo: Int = 1) {
        if (!enabled) return
        val baseFreq = (420f + combo.coerceAtMost(12) * 35f)
        playToneBurst(durationMs = 115, startFreq = baseFreq * 1.8f, endFreq = baseFreq * 0.55f, gain = 0.28f)
    }

    fun playKeyClick() {
        if (!enabled) return
        playToneBurst(durationMs = 24, startFreq = 1180f, endFreq = 420f, gain = 0.16f)
    }

    private fun playToneBurst(durationMs: Int, startFreq: Float, endFreq: Float, gain: Float) {
        thread(isDaemon = true) {
            val count = (sampleRate * durationMs) / 1000
            val pcm = ShortArray(count)
            var phase = 0f
            for (i in 0 until count) {
                val p = i.toFloat() / count
                val freq = startFreq + (endFreq - startFreq) * p
                phase += (2f * PI.toFloat() * freq) / sampleRate
                val env = exp(-4.5f * p)
                val v = sin(phase) * env * gain
                pcm[i] = (v.coerceIn(-0.95f, 0.95f) * Short.MAX_VALUE).toInt().toShort()
            }
            val track = try {
                AudioTrack.Builder()
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes((pcm.size * 2).coerceAtLeast(1024))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            } catch (_: Exception) {
                return@thread
            }
            try {
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 30L)
            } catch (_: Exception) {
            } finally {
                try {
                    track.release()
                } catch (_: Exception) {
                }
            }
        }
    }
}
