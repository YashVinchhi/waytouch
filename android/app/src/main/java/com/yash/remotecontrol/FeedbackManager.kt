package com.yash.remotecontrol

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Synthesizes crisp, low-latency UI sound effects (SFX) and coordinates haptic feedback
 * without requiring external audio asset files.
 */
class FeedbackManager(context: Context) {

    private val audioExecutor = Executors.newSingleThreadExecutor()
    private val isPlaying = AtomicBoolean(false)
    private val sampleRate = 44100
    var sfxEnabled: Boolean = true
    var hapticsEnabled: Boolean = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    // Pre-synthesized PCM buffers for instant, zero-allocation playback
    private val clickBuffer = synthesizeClick(freq = 1200.0, durationMs = 18, decay = 220.0)
    private val rightClickBuffer = synthesizeClick(freq = 880.0, durationMs = 24, decay = 180.0)
    private val tabSwitchBuffer = synthesizeTone(startFreq = 520.0, endFreq = 780.0, durationMs = 45, volume = 0.25)
    private val successBuffer = synthesizeChime(doubleArrayOf(587.33, 880.0), durationMs = 95, volume = 0.3)
    private val errorBuffer = synthesizeTone(startFreq = 260.0, endFreq = 160.0, durationMs = 130, volume = 0.3)
    private val unlockBuffer = synthesizeChime(doubleArrayOf(523.25, 659.25, 783.99, 1046.5), durationMs = 75, volume = 0.28)
    private val tickBuffer = synthesizeClick(freq = 1800.0, durationMs = 8, decay = 400.0, volume = 0.12)

    fun playTap(view: View? = null) {
        triggerHaptic(view, HapticFeedbackConstants.KEYBOARD_TAP, 10)
        playBuffer(clickBuffer)
    }

    fun playRightClick(view: View? = null) {
        triggerHaptic(view, HapticFeedbackConstants.LONG_PRESS, 18)
        playBuffer(rightClickBuffer)
    }

    fun playTabSwitch(view: View? = null) {
        triggerHaptic(view, HapticFeedbackConstants.CLOCK_TICK, 8)
        playBuffer(tabSwitchBuffer)
    }

    fun playSuccess(view: View? = null) {
        triggerHaptic(view, HapticFeedbackConstants.CONFIRM, 22)
        playBuffer(successBuffer)
    }

    fun playError(view: View? = null) {
        triggerHaptic(view, HapticFeedbackConstants.REJECT, 35)
        playBuffer(errorBuffer)
    }

    fun playUnlock(view: View? = null) {
        triggerHaptic(view, HapticFeedbackConstants.CONFIRM, 28)
        playBuffer(unlockBuffer)
    }

    fun playTick() {
        if (isPlaying.get()) return
        playBuffer(tickBuffer)
    }

    private fun triggerHaptic(view: View?, constant: Int, fallbackMs: Long) {
        if (!hapticsEnabled) return
        if (view != null && view.performHapticFeedback(constant)) return
        vibrator?.let {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(fallbackMs)
                }
            } catch (_: SecurityException) {
            }
        }
    }

    private fun playBuffer(pcm: ShortArray) {
        if (!sfxEnabled) return
        audioExecutor.execute {
            isPlaying.set(true)
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((pcm.size * 1000L / sampleRate) + 12)
            } catch (_: Exception) {
            } finally {
                try { track?.release() } catch (_: Exception) {}
                isPlaying.set(false)
            }
        }
    }

    private fun synthesizeClick(
        freq: Double,
        durationMs: Int,
        decay: Double,
        volume: Double = 0.35
    ): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        return ShortArray(count) { i ->
            val t = i.toDouble() / sampleRate
            val env = exp(-t * decay)
            val sample = sin(2.0 * PI * freq * t) * env * volume
            (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthesizeTone(
        startFreq: Double,
        endFreq: Double,
        durationMs: Int,
        volume: Double = 0.3
    ): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        var phase = 0.0
        return ShortArray(count) { i ->
            val progress = i.toDouble() / count
            val freq = startFreq + (endFreq - startFreq) * progress
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(PI * progress)
            val sample = sin(phase) * env * volume
            (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthesizeChime(
        notes: DoubleArray,
        durationMs: Int,
        volume: Double = 0.3
    ): ShortArray {
        val noteSamples = (sampleRate * durationMs) / 1000
        val total = noteSamples * notes.size
        return ShortArray(total) { i ->
            val noteIdx = (i / noteSamples).coerceAtMost(notes.lastIndex)
            val localI = i % noteSamples
            val t = localI.toDouble() / sampleRate
            val progress = localI.toDouble() / noteSamples
            val env = sin(PI * progress) * exp(-t * 10.0)
            val sample = sin(2.0 * PI * notes[noteIdx] * t) * env * volume
            (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    fun release() {
        audioExecutor.shutdownNow()
    }
}
