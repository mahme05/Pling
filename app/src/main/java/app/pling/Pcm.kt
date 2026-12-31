package app.pling

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Sound files can come from other apps, so their headers are not trusted: a huge rate would exhaust memory. */
fun playable(rate: Int, channels: Int) = rate in 4_000..192_000 && channels in 1..2

/** Interleaved 16-bit audio. */
class Pcm(val rate: Int, val channels: Int, val data: ShortArray)

fun Pcm.shaped(s: Shape): Pcm = stretched(s.pitch, s.speed).repeated(s.rings, s.volume)

@OptIn(UnstableApi::class)
private fun Pcm.stretched(semitones: Float, speed: Float): Pcm {
    if (semitones == 0f && speed == 1f) return this
    val sonic = SonicAudioProcessor()
    sonic.setPitch(2f.pow(semitones / 12f))
    sonic.setSpeed(speed)
    sonic.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
    sonic.flush()

    val out = ByteArrayOutputStream()
    fun drain() {
        while (true) {
            val b = sonic.output
            if (!b.hasRemaining()) return
            out.write(ByteArray(b.remaining()).also(b::get))
        }
    }

    val input = ByteBuffer.allocateDirect(data.size * 2).order(ByteOrder.nativeOrder())
    input.asShortBuffer().put(data)
    while (input.hasRemaining()) {
        sonic.queueInput(input)
        drain()
    }
    sonic.queueEndOfStream()
    drain()
    sonic.reset()

    val shorts = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
    return Pcm(rate, channels, ShortArray(shorts.remaining()).also(shorts::get))
}

/** Strikes the sound [rings] times, letting each tail ring under the next strike. */
private fun Pcm.repeated(rings: Int, volume: Float): Pcm {
    val gap = (rate * 0.32f).toInt() * channels
    val mix = FloatArray(data.size + gap * (rings - 1))
    for (r in 0 until rings) for (i in data.indices) mix[r * gap + i] += data[i] * volume
    val peak = mix.maxOfOrNull { abs(it) } ?: 0f
    val scale = if (peak > Short.MAX_VALUE) Short.MAX_VALUE / peak else 1f
    return Pcm(rate, channels, ShortArray(mix.size) { (mix[it] * scale).toInt().toShort() })
}

fun Pcm.toWav(): ByteArray {
    val bytes = data.size * 2
    val b = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
    b.putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
    b.putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
    b.put("data".toByteArray()).putInt(bytes)
    b.asShortBuffer().put(data)
    return b.array()
}

/** Two soft bell notes, for phones whose notification sound is None or unreadable. */
fun builtInChime(): Pcm {
    val rate = 44100
    fun bell(t: Float, hz: Float) =
        if (t < 0) 0f else (sin(2 * PI * hz * t) + 0.4 * sin(4 * PI * hz * t)).toFloat() * exp(-6 * t) * minOf(1f, t * 400)
    return Pcm(rate, 1, ShortArray(rate) {
        val t = it / rate.toFloat()
        ((bell(t, 880f) + bell(t - 0.14f, 1318.5f)) * 10000).toInt().toShort()
    })
}
