package app.pling

import kotlin.math.abs
import kotlin.math.log2

/** How a sound differs from the base chime. */
data class Shape(
    val pitch: Float = 0f, // semitones
    val speed: Float = 1f,
    val volume: Float = 1f,
    val rings: Int = 1,
) {
    fun describe(): String {
        val parts = buildList {
            when {
                pitch <= -5 -> add("much deeper")
                pitch < 0 -> add("deeper")
                pitch >= 5 -> add("much higher")
                pitch > 0 -> add("higher")
            }
            when {
                speed < 0.97f -> add("slower")
                speed > 1.03f -> add("quicker")
            }
            if (volume < 0.75f) add("softer")
            if (rings == 2) add("rings twice")
            if (rings == 3) add("rings three times")
        }
        return parts.joinToString(", ").ifEmpty { "same as the original" }.replaceFirstChar(Char::uppercase)
    }

    /** Rough audible distance, in semitone-equivalents. */
    fun distance(o: Shape) =
        abs(pitch - o.pitch) + 10 * abs(log2(speed / o.speed)) + 3 * abs(volume - o.volume) + 3 * abs(rings - o.rings)
}

/** A notification channel that uses a tune. [original]: sound to hand back; null = unknown, "" = none. */
data class Spot(val channelId: String, val name: String, val original: String?, val changedBack: Boolean = false)

data class Tune(
    val id: String,
    val pkg: String,
    val title: String, // the name shown in Android's sound picker
    val shape: Shape,
    val base: String? = null, // null = the phone's default notification sound
    val uri: String? = null,
    val spots: List<Spot> = emptyList(),
)

/** A channel that has posted a notification while we were listening. */
data class Seen(val pkg: String, val channelId: String, val name: String, val sound: String?, val at: Long)

data class State(val tunes: List<Tune> = emptyList(), val seen: List<Seen> = emptyList(), val chime: String? = null)

private val candidates = buildList {
    for (p in listOf(-7f, -5f, -3f, 0f, 3f, 5f, 7f)) for (s in listOf(0.8f, 1f, 1.25f)) add(Shape(p, s))
    for (p in listOf(-4f, 0f, 4f)) add(Shape(p, rings = 2))
}

/** Picks shapes that stand apart from the plain chime, from [used], and from each other. */
fun suggest(used: List<Shape>, count: Int = 5): List<Shape> {
    val taken = (used + Shape()).toMutableList()
    val left = candidates.toMutableList()
    return List(count) {
        // Small penalty on extremes, so gentle variations win when they are distinct enough.
        left.maxBy { c -> minOf(taken.minOf(c::distance), 6f) - 0.2f * c.distance(Shape()) }
            .also { taken += it; left -= it }
    }
}

/**
 * True when two sound URIs name the same file. Android's own picker returns
 * `content://media/external/audio/media/7?title=…` for what we inserted as `content://media/external_primary/audio/media/7`.
 */
fun sameSound(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    fun key(u: String) = u.substringBefore('?').replace("//media/external_primary/", "//media/external/")
    return key(a) == key(b)
}

/** Updates the tunes of [pkg] after observing which sound one of its channels really has. */
fun State.observe(pkg: String, channelId: String, name: String, sound: String?): State = copy(
    tunes = tunes.map { t ->
        if (t.pkg != pkg) return@map t
        val spot = t.spots.find { it.channelId == channelId }
        val ours = sameSound(sound, t.uri)
        when {
            ours && spot == null -> t.copy(spots = t.spots + Spot(channelId, name, original = null))
            spot != null && spot.changedBack == ours ->
                t.copy(spots = t.spots.map { if (it === spot) it.copy(changedBack = !ours) else it })
            else -> t
        }
    },
)

/** Records that tune [id] now rings on a channel, moving the channel away from any other tune. */
fun State.placed(id: String, channelId: String, name: String, previousSound: String?): State {
    val pkg = tunes.first { it.id == id }.pkg
    val siblings = tunes.filter { it.pkg == pkg }
    val wasOurs = siblings.any { sameSound(it.uri, previousSound) }
    val original =
        if (wasOurs) siblings.flatMap { it.spots }.find { it.channelId == channelId }?.original else previousSound.orEmpty()
    return copy(
        tunes = tunes.map { t ->
            if (t.pkg != pkg) return@map t
            val others = t.spots.filter { it.channelId != channelId }
            t.copy(spots = if (t.id == id) others + Spot(channelId, name, original) else others)
        },
    )
}
