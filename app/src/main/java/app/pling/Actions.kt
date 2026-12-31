package app.pling

import android.app.NotificationChannel
import android.net.Uri
import android.provider.Settings
import android.util.Log

/** What the user can do to a tune. All functions block; call them off the main thread. */
class Actions(private val sounds: Sounds) {

    /** Saves the sound file and the tune. Channels already using the tune pick up the new sound. */
    fun save(tune: Tune): Tune {
        val saved = tune.copy(uri = sounds.save(tune))
        Store.update { s ->
            if (s.tunes.any { it.id == tune.id }) s.copy(tunes = s.tunes.map { if (it.id == tune.id) saved.copy(spots = it.spots) else it })
            else s.copy(tunes = s.tunes + saved)
        }
        // The old file was gone, so channels point at a dead URI until they get the new one.
        if (tune.uri != null && saved.uri != tune.uri) for (spot in saved.spots) {
            if (ChimeListener.instance?.setSound(saved.pkg, spot.channelId, Uri.parse(saved.uri)) != PlaceResult.Done) {
                Store.update { it.observe(saved.pkg, spot.channelId, spot.name, null) }
            }
        }
        return saved
    }

    fun place(tune: Tune, channel: NotificationChannel): PlaceResult {
        val listener = ChimeListener.instance ?: return PlaceResult.Failed
        val before = channel.sound?.toString()
        val result = listener.setSound(tune.pkg, channel.id, Uri.parse(tune.uri))
        if (result == PlaceResult.Done) Store.update { it.placed(tune.id, channel.id, channel.label(), before) }
        return result
    }

    /** Gives a channel its previous sound back. */
    fun handBack(tune: Tune, spot: Spot): Boolean {
        if (!spot.changedBack) {
            val original = when (spot.original) {
                null -> Settings.System.DEFAULT_NOTIFICATION_URI
                "" -> null
                else -> Uri.parse(spot.original)
            }
            val listener = ChimeListener.instance ?: return false
            if (listener.setSound(tune.pkg, spot.channelId, original) != PlaceResult.Done) return false
        }
        Store.update { s ->
            s.copy(tunes = s.tunes.map { t ->
                if (t.id == tune.id) t.copy(spots = t.spots.filter { it.channelId != spot.channelId }) else t
            })
        }
        return true
    }

    /** Removes the tune, or returns false and keeps its file if a channel still depends on it. */
    fun remove(tune: Tune): Boolean {
        if (!tune.spots.map { handBack(tune, it) }.all { it }) return false
        forget(tune)
        tune.uri?.let(sounds::delete)
        return true
    }

    /** Drops the tune but leaves its file, because Android may still be playing it. */
    fun forget(tune: Tune) = Store.update { s -> s.copy(tunes = s.tunes.filter { it.id != tune.id }) }

    /** Re-renders tunes made from the phone's chime after the user has changed that chime. */
    fun followChime() {
        val now = sounds.currentChime()
        val before = Store.state.value
        if (now == before.chime) return
        for (tune in before.tunes) if (tune.base == null) {
            try {
                save(tune)
            } catch (e: Exception) {
                Log.w("Pling", "Could not update ${tune.title}", e)
                return // chime stays unrecorded, so the next launch tries again
            }
        }
        Store.update { it.copy(chime = now) }
    }
}
