package app.pling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class PlingTest {
    private val rate = 44100
    private val tone = Pcm(rate, 1, ShortArray(rate) { (sin(2 * PI * 440 * it / rate) * 12000).toInt().toShort() })

    /** Frequency by zero crossings, ignoring the edges. */
    private fun Pcm.hz(): Double {
        val mid = data.slice(data.size / 5 until data.size * 4 / 5)
        return mid.zipWithNext().count { (a, b) -> a < 0 && b >= 0 } * rate.toDouble() / mid.size
    }

    @Test fun pitchChangesFrequencyButNotLength() {
        val up = tone.shaped(Shape(pitch = 12f))
        assertEquals(880.0, up.hz(), 15.0)
        assertEquals(rate.toDouble(), up.data.size.toDouble(), rate * 0.05)
        assertEquals(220.0, tone.shaped(Shape(pitch = -12f)).hz(), 8.0)
    }

    @Test fun speedChangesLengthButNotFrequency() {
        val quick = tone.shaped(Shape(speed = 2f))
        assertEquals(440.0, quick.hz(), 10.0)
        assertEquals(rate / 2.0, quick.data.size.toDouble(), rate * 0.05)
    }

    @Test fun ringsAndVolume() {
        assertEquals(6000.0, tone.shaped(Shape(volume = 0.5f)).data.max().toDouble(), 5.0)
        assertEquals(rate + 2 * (rate * 0.32f).toInt(), tone.shaped(Shape(rings = 3)).data.size)
    }

    @Test fun hostileHeadersAreRejected() {
        assertTrue(playable(44100, 2))
        for (rate in listOf(-1, 0, 200_000, Int.MAX_VALUE)) assertFalse(playable(rate, 1))
        for (channels in listOf(0, 3, Int.MAX_VALUE)) assertFalse(playable(44100, channels))
    }

    @Test fun wavHeader() {
        val wav = tone.toWav()
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(44 + rate * 2, wav.size)
    }

    @Test fun suggestionsStandApart() {
        val used = mutableListOf(Shape())
        repeat(3) { used += suggest(used).first() }
        for (i in used.indices) for (j in 0 until i) assertTrue(used[i].distance(used[j]) >= 3f)
        val five = suggest(used)
        assertEquals(5, five.toSet().size)
        assertFalse(Shape() in five)
    }

    @Test fun placementKeepsTheAppsOwnSoundAcrossTunes() {
        val a = Tune("a", "p", "A", Shape(), uri = "content://media/external_primary/audio/media/1")
        val b = a.copy(id = "b", uri = "content://media/external_primary/audio/media/2")
        var s = State(listOf(a, b)).placed("a", "c", "Chats", "content://own")
        s = s.placed("b", "c", "Chats", a.uri)
        assertTrue(s.tunes[0].spots.isEmpty())
        assertEquals(Spot("c", "Chats", "content://own"), s.tunes[1].spots.single())

        s = s.observe("p", "c", "Chats", "content://other")
        assertTrue(s.tunes[1].spots.single().changedBack)
        s = s.observe("p", "c", "Chats", "content://media/external/audio/media/2?title=B")
        assertFalse(s.tunes[1].spots.single().changedBack)
        assertEquals("content://own", s.tunes[1].spots.single().original)
    }
}
