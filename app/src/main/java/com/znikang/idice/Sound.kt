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

    fun playRoll() {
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
