package app.pling

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_SEEN = 100

/** The app's saved state. Shared by the activity and the listener, which run in one process. */
object Store {
    private lateinit var prefs: SharedPreferences
    private val flow = MutableStateFlow(State())
    val state: StateFlow<State> get() = flow

    @Synchronized
    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("pling", Context.MODE_PRIVATE)
        prefs.getString("state", null)?.let { flow.value = parse(JSONObject(it)) }
    }

    @Synchronized
    fun update(change: (State) -> State) {
        val next = change(flow.value)
        if (next == flow.value) return
        flow.value = next
        prefs.edit { putString("state", next.toJson().toString()) }
    }

    fun saw(seen: Seen) = update { s ->
        val rest = s.seen.filterNot { it.pkg == seen.pkg && it.channelId == seen.channelId }
        s.copy(seen = (listOf(seen) + rest).take(MAX_SEEN)).observe(seen.pkg, seen.channelId, seen.name, seen.sound)
    }
}

private fun State.toJson() = JSONObject()
    .putOpt("chime", chime)
    .put("tunes", JSONArray(tunes.map { t ->
        JSONObject().put("id", t.id).put("pkg", t.pkg).put("title", t.title)
            .put("pitch", t.shape.pitch.toDouble()).put("speed", t.shape.speed.toDouble())
            .put("volume", t.shape.volume.toDouble()).put("rings", t.shape.rings)
            .putOpt("base", t.base).putOpt("uri", t.uri)
            .put("spots", JSONArray(t.spots.map {
                JSONObject().put("id", it.channelId).put("name", it.name)
                    .putOpt("original", it.original).put("changedBack", it.changedBack)
            }))
    }))
    .put("seen", JSONArray(seen.map {
        JSONObject().put("pkg", it.pkg).put("id", it.channelId).put("name", it.name).putOpt("sound", it.sound).put("at", it.at)
    }))

private fun parse(o: JSONObject) = State(
    chime = o.text("chime"),
    tunes = o.getJSONArray("tunes").objects().map { t ->
        Tune(
            id = t.getString("id"), pkg = t.getString("pkg"), title = t.getString("title"),
            shape = Shape(
                t.getDouble("pitch").toFloat(), t.getDouble("speed").toFloat(),
                t.getDouble("volume").toFloat(), t.getInt("rings"),
            ),
            base = t.text("base"), uri = t.text("uri"),
            spots = t.getJSONArray("spots").objects().map {
                Spot(it.getString("id"), it.getString("name"), it.text("original"), it.getBoolean("changedBack"))
            },
        )
    },
    seen = o.getJSONArray("seen").objects().map {
        Seen(it.getString("pkg"), it.getString("id"), it.getString("name"), it.text("sound"), it.getLong("at"))
    },
)

private fun JSONObject.text(key: String) = if (has(key)) getString(key) else null
private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
