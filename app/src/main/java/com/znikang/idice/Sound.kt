package com.znikang.idice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.random.Random

/** Plays a short dice-rattle, synthesized in memory (no bundled audio file). */
object SoundKit {
    private const val SR = 22050
    private val pcm: ShortArray by lazy { makeRattle() }
    private val fanfare: ShortArray by lazy { makeFanfare() }

    fun playRoll() = play(pcm)

    private val snap: ShortArray by lazy { makeSnap() }

    /** A card slapped on the table. */
    fun playCard() = play(snap)

    private fun makeSnap(): ShortArray {
        val total = (SR * 0.09).toInt()
        var last = 0f
        return ShortArray(total) { i ->
            val t = i.toFloat() / SR
            last = last * 0.35f + (Random.nextFloat() * 2 - 1) * 0.65f
            (last * Math.exp((-t * 70).toDouble()).toFloat() * 0.8f * 32767f).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    /** A short bright fanfare for the round winner / champion. */
    fun playWin() = play(fanfare)

    private fun makeFanfare(): ShortArray {
        // quick rising arpeggio, then a held major chord
        val notes = listOf(
            Triple(listOf(392.00), 0.00, 0.16), Triple(listOf(523.25), 0.09, 0.16),
            Triple(listOf(659.25), 0.18, 0.16), Triple(listOf(783.99), 0.27, 0.18),
            Triple(listOf(1046.50, 783.99, 659.25), 0.38, 0.95),
        )
        val total = (SR * 1.4).toInt()
        val buf = FloatArray(total)
        for ((freqs, start, len) in notes) {
            val s0 = (start * SR).toInt(); val n = (len * SR).toInt()
            for (f in freqs) for (i in 0 until n) {
                if (s0 + i >= total) break
                val t = i.toDouble() / SR
                val env = minOf(1.0, t / 0.006) * Math.exp(-t * (if (len > 0.5) 2.6 else 9.0))
                val w = Math.sin(2 * Math.PI * f * t) + 0.35 * Math.sin(4 * Math.PI * f * t) + 0.12 * Math.sin(6 * Math.PI * f * t)
                buf[s0 + i] += (w * env / freqs.size).toFloat()
            }
        }
        var peak = 0.0001f
        for (v in buf) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
        val scale = 0.85f / peak
        return ShortArray(total) { (buf[it] * scale * 32767f).toInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun play(pcm: ShortArray) {
        runCatching {
            val bytes = pcm.size * 2
            val track = AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                bytes, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            track.write(pcm, 0, pcm.size)
            track.setNotificationMarkerPosition(pcm.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack?) { runCatching { t?.stop(); t?.release() } }
                override fun onPeriodicNotification(t: AudioTrack?) {}
            })
            track.play()
        }
    }

    private fun makeRattle(): ShortArray {
        val total = (SR * 0.5).toInt()
        val buf = FloatArray(total)
        val clacks = 7
        for (c in 0 until clacks) {
            val start = (c.toFloat() / clacks * SR * 0.42f + Random.nextFloat() * 0.02f * SR).toInt()
            val len = (SR * (0.018f + Random.nextFloat() * 0.022f)).toInt()
            val amp = 0.5f + Random.nextFloat() * 0.5f
            val decay = 120f + Random.nextFloat() * 100f
            var last = 0f
            for (n in 0 until len) {
                val i = start + n
                if (i >= total) break
                val t = n.toFloat() / SR
                val white = Random.nextFloat() * 2f - 1f
                last = last * 0.55f + white * 0.45f
                buf[i] += (last * Math.exp((-decay * t).toDouble()).toFloat()) * amp
            }
        }
        var peak = 0.0001f
        for (v in buf) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
        val scale = 0.9f / peak
        return ShortArray(total) { (buf[it] * scale * 32767f).toInt().coerceIn(-32767, 32767).toShort() }
    }
}
