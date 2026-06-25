package com.example.service

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

class BatterySoundPlayer {
    private var audioTrack: AudioTrack? = null
    private var playJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    fun playSound(soundType: String, onComplete: () -> Unit = {}) {
        stopSound()
        playJob = scope.launch {
            try {
                Log.d("BatterySoundPlayer", "Playing sound: $soundType")
                when (soundType) {
                    "classic_beep" -> playClassicBeep()
                    "soft_melody" -> playSoftMelody()
                    "cosmic_alarm" -> playCosmicAlarm()
                    "siren" -> playSiren()
                    else -> playClassicBeep()
                }
                onComplete()
            } catch (e: Exception) {
                Log.e("BatterySoundPlayer", "Error playing sound: ${e.message}", e)
            }
        }
    }

    fun stopSound() {
        playJob?.cancel()
        playJob = null
        try {
            audioTrack?.apply {
                if (state == AudioTrack.STATE_INITIALIZED) {
                    try {
                        stop()
                    } catch (e: Exception) {}
                    release()
                }
            }
        } catch (e: Exception) {
            Log.e("BatterySoundPlayer", "Error stopping track: ${e.message}")
        }
        audioTrack = null
    }

    private suspend fun playClassicBeep() {
        val sampleRate = 22050
        val durationMs = 800
        val numSamples = (durationMs * sampleRate) / 1000
        val generatedSnd = ShortArray(numSamples)
        val freqOfTone = 1200.0 

        for (i in 0 until numSamples) {
            val angle = 2 * Math.PI * i / (sampleRate / freqOfTone)
            generatedSnd[i] = (sin(angle) * Short.MAX_VALUE * 0.8).toInt().toShort()
        }

        createAndPlayTrack(sampleRate, generatedSnd, durationMs.toLong())
    }

    private suspend fun playSoftMelody() {
        val sampleRate = 22050
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50) // C5, E5, G5, C6
        val noteDuration = 250 // ms per note
        val totalMs = notes.size * noteDuration
        val numSamples = (totalMs * sampleRate) / 1000
        val generatedSnd = ShortArray(numSamples)

        var sampleOffset = 0
        for (freq in notes) {
            val samplesForNote = (noteDuration * sampleRate) / 1000
            for (i in 0 until samplesForNote) {
                val angle = 2 * Math.PI * i / (sampleRate / freq)
                // Fade out at the end of each note to sound pleasant
                val fade = if (i > samplesForNote - 1000) (samplesForNote - i) / 1000.0 else 1.0
                generatedSnd[sampleOffset + i] = (sin(angle) * Short.MAX_VALUE * 0.5 * fade).toInt().toShort()
            }
            sampleOffset += samplesForNote
        }

        createAndPlayTrack(sampleRate, generatedSnd, totalMs.toLong())
    }

    private suspend fun playCosmicAlarm() {
        val sampleRate = 22050
        val durationMs = 1200
        val numSamples = (durationMs * sampleRate) / 1000
        val generatedSnd = ShortArray(numSamples)

        for (i in 0 until numSamples) {
            val progress = i.toDouble() / numSamples
            val freq = 400.0 + (progress * 1000.0) // sweep from 400 to 1400Hz
            val angle = 2 * Math.PI * i / (sampleRate / freq)
            generatedSnd[i] = (sin(angle) * Short.MAX_VALUE * 0.6).toInt().toShort()
        }

        createAndPlayTrack(sampleRate, generatedSnd, durationMs.toLong())
    }

    private suspend fun playSiren() {
        val sampleRate = 22050
        val durationMs = 1600
        val numSamples = (durationMs * sampleRate) / 1000
        val generatedSnd = ShortArray(numSamples)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            val freq = 800.0 + (300.0 * sin(2 * Math.PI * 2.0 * t)) // 2Hz frequency oscillation
            val angle = 2 * Math.PI * i / (sampleRate / freq)
            generatedSnd[i] = (sin(angle) * Short.MAX_VALUE * 0.7).toInt().toShort()
        }

        createAndPlayTrack(sampleRate, generatedSnd, durationMs.toLong())
    }

    private suspend fun createAndPlayTrack(sampleRate: Int, soundData: ShortArray, playDurationMs: Long) {
        val bufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(soundData.size * 2)

        try {
            audioTrack = AudioTrack(
                AudioManager.STREAM_ALARM,
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
                AudioTrack.MODE_STATIC
            ).apply {
                write(soundData, 0, soundData.size)
                play()
            }
            delay(playDurationMs + 100) // Wait for playback to complete before releasing
        } catch (e: Exception) {
            Log.e("BatterySoundPlayer", "Failed to construct/play AudioTrack: ${e.message}")
        } finally {
            stopSound()
        }
    }
}
