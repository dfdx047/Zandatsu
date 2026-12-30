// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Efeito sonoro sintetizado para desbloqueio de conquistas (v1.5).
 * Timbre cristalino de duas notas ascendentes (estilo console) gerado em PCM 16-bit 48 kHz em memoria,
 * reproduzido via AudioTrack (USAGE_GAME / CONTENT_TYPE_SONIFICATION) em thread dedicada para nunca
 * interferir, travar ou estourar o audio Wwise do jogo.
 */
object AchievementChime {
    private const val SAMPLE_RATE = 48_000
    private const val DURATION_MS = 920

    @Volatile
    private var cachedPcm: ShortArray? = null

    private fun pcm(): ShortArray {
        cachedPcm?.let { return it }
        val total = (SAMPLE_RATE * DURATION_MS) / 1000
        val out = ShortArray(total)

        // Arpejo curto e limpo: B4 (493.88 Hz) -> E5 (659.25 Hz) -> B5 (987.77 Hz) + brilho harmonico E6
        data class Note(val startSec: Double, val freq: Double, val amp: Double, val decay: Double)
        val notes = listOf(
            Note(0.000, 493.88, 0.30, 5.2),
            Note(0.000, 987.77, 0.10, 8.0),
            Note(0.095, 659.25, 0.34, 4.6),
            Note(0.095, 1318.51, 0.12, 7.5),
            Note(0.185, 987.77, 0.38, 3.6),
            Note(0.185, 1975.53, 0.14, 6.2),
            Note(0.245, 1318.51, 0.24, 3.2),
        )

        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            var s = 0.0
            for (n in notes) {
                val dt = t - n.startSec
                if (dt < 0.0) continue
                // Attack rapido (6 ms) + decay exponencial suave
                val attack = (dt / 0.006).coerceAtMost(1.0)
                val env = attack * exp(-n.decay * dt)
                val phase = 2.0 * PI * n.freq * dt
                // Fundamental senoidal + toque suave de 2o/3o harmonico metalico
                val wave = sin(phase) + 0.18 * sin(phase * 2.0) * exp(-4.0 * dt) + 0.06 * sin(phase * 3.0) * exp(-7.0 * dt)
                s += n.amp * env * wave
            }
            // Fade-out nos ultimos 40 ms para zero click
            val rem = (total - 1 - i).toDouble() / (SAMPLE_RATE * 0.04)
            if (rem < 1.0) s *= rem.coerceAtLeast(0.0)
            // Ganho moderado (0.58) para destacar sem estourar sobre a musica do jogo
            val scaled = (s * 0.58).coerceIn(-0.95, 0.95)
            out[i] = (scaled * Short.MAX_VALUE).toInt().toShort()
        }
        cachedPcm = out
        return out
    }

    /** Toca o som de conquista de forma assincrona e segura (nunca lanca excecao nem bloqueia UI/render). */
    fun play(volumeScale: Float = 1.0f) {
        val gain = volumeScale.coerceIn(0f, 1f)
        if (gain <= 0.01f) return
        Thread({
            var track: AudioTrack? = null
            try {
                val samples = pcm()
                val bufBytes = samples.size * 2
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.setVolume(gain)
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((DURATION_MS + 120).toLong())
            } catch (_: Throwable) {
            } finally {
                runCatching {
                    track?.stop()
                    track?.release()
                }
            }
        }, "ZandatsuAchChime").apply { isDaemon = true }.start()
    }
}
