package app.pling

import android.app.Activity
import android.app.NotificationManager
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.WifiDeviceFilter
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface Screen {
    data object Home : Screen
    data object Apps : Screen
    data class Edit(val tune: Tune, val isNew: Boolean) : Screen
    data class Place(val tuneId: String) : Screen
}

class MainActivity : ComponentActivity() {
    private lateinit var sounds: Sounds
    private lateinit var actions: Actions
    private var previewJob: Job? = null

    var screen by mutableStateOf<Screen>(Screen.Home)

    /** Grows whenever something outside the app may have changed: settings, access, the device link. */
    var refresh by mutableIntStateOf(0)
        private set

    private val linkDialog = registerForActivityResult(StartIntentSenderForResult()) { refresh++ }

    private val soundPicker = registerForActivityResult(StartActivityForResult()) { result ->
        val edit = screen as? Screen.Edit
        if (result.resultCode == Activity.RESULT_OK && edit != null) {
            val picked = result.data?.let {
                IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            }
            val base = picked?.takeIf { it != Settings.System.DEFAULT_NOTIFICATION_URI }?.toString()
            work {
                if (base == null || sounds.canRead(base)) onMain { screen = edit.copy(tune = edit.tune.copy(base = base)) }
                else say("Android doesn't let Pling read that sound. Pick another one.")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        sounds = Sounds(applicationContext)
        actions = Actions(sounds)
        setContent {
            val state by Store.state.collectAsState()
            PlingTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }
                    when (val s = screen) {
                        Screen.Home -> HomeScreen(this, state)
                        Screen.Apps -> AppsScreen(this, state)
                        is Screen.Edit -> EditScreen(this, state, s)
                        is Screen.Place -> state.tunes.find { it.id == s.tuneId }?.let { PlaceScreen(this, state, it) }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
        work { actions.followChime() }
    }

    override fun onStop() {
        sounds.stop()
        super.onStop()
    }

    private fun work(block: suspend () -> Unit) = lifecycleScope.launch(Dispatchers.IO) {
        try {
            block()
        } catch (e: java.io.IOException) {
            Log.w("Pling", "Work failed", e)
            say("Couldn't write the sound file. Check that the phone has free space, then try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w("Pling", "Work failed", e)
            say("That didn't work. Try again, or pick another sound.")
        }
    }

    private suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

    private suspend fun say(text: String) = onMain { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }

    fun hear(shape: Shape, base: String?) {
        previewJob?.cancel()
        previewJob = work { sounds.play(shape, base) }
    }

    /** The sound [pkg] ships for its notifications, if it has one that isn't the phone's default or ours. */
    fun ownSound(state: State, pkg: String): String? = state.seen.firstOrNull { seen ->
        seen.pkg == pkg && seen.sound != null &&
            seen.sound != Settings.System.DEFAULT_NOTIFICATION_URI.toString() &&
            state.tunes.none { sameSound(it.uri, seen.sound) }
    }?.sound

    fun startTune(pkg: String, label: String) {
        val existing = Store.state.value.tunes
        val nth = existing.count { it.pkg == pkg } + 1
        val shape = suggest(existing.map { it.shape }).first()
        val title = "Pling - ${label.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").take(40)}" + if (nth > 1) " $nth" else ""
        screen = Screen.Edit(Tune(UUID.randomUUID().toString(), pkg, title, shape), isNew = true)
    }

    fun save(edit: Screen.Edit) = work {
        val tune = actions.save(edit.tune)
        onMain { screen = if (edit.isNew || tune.spots.isEmpty()) Screen.Place(tune.id) else Screen.Home }
    }

    fun remove(tune: Tune, onStuck: () -> Unit) = work {
        if (actions.remove(tune)) onMain { screen = Screen.Home } else onMain(onStuck)
    }

    fun forget(tune: Tune) {
        actions.forget(tune)
        screen = Screen.Home
    }

    fun toggle(tune: Tune, row: ChannelRow) = work {
        val spot = tune.spots.find { it.channelId == row.channel.id }
        if (spot != null && !spot.changedBack) {
            if (!actions.handBack(tune, spot)) say("Android didn't let Pling change this one. Use Android's settings instead.")
        } else when (actions.place(tune, row.channel)) {
            PlaceResult.Done -> sounds.play(tune.shape, tune.base)
            PlaceResult.Silent -> say("This category is silent in Android. Let it make sound there first.")
            PlaceResult.NeedsLink, PlaceResult.Failed -> say("Android didn't let Pling change this one. Use Android's settings instead.")
        }
        onMain { refresh++ }
    }

    val hasAccess: Boolean
        get() = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, ChimeListener::class.java))

    fun askAccess() {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(this, ChimeListener::class.java).flattenToString(),
        )
        if (Build.VERSION.SDK_INT < 30 || !open(detail)) open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openChannelSettings(pkg: String, channelId: String?) {
        val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        val channel = channelId?.let {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg).putExtra(Settings.EXTRA_CHANNEL_ID, it)
        }
        if (channel == null || !open(channel)) open(app)
    }

    private fun open(intent: Intent) = try {
        startActivity(intent)
        true
    } catch (e: android.content.ActivityNotFoundException) {
        false
    }

    fun pickBase(current: String?) = soundPicker.launch(
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI)
            .putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                current?.let(Uri::parse) ?: Settings.System.DEFAULT_NOTIFICATION_URI,
            ),
    )

    /**
     * Android lets a notification listener edit other apps' channels only while the app holds a companion
     * device association, so any nearby device will do.
     */
    fun linkDevice() {
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().build())
            .addDeviceFilter(WifiDeviceFilter.Builder().build())
            .build()
        val callback = object : CompanionDeviceManager.Callback() {
            @Deprecated("Still what Android calls by default on every version")
            override fun onDeviceFound(sender: IntentSender) = linkDialog.launch(IntentSenderRequest.Builder(sender).build())

            override fun onFailure(error: CharSequence?) {
                Log.i("Pling", "No device link: $error")
                refresh++
                Toast.makeText(
                    this@MainActivity,
                    "No device linked. Turn on Bluetooth, Wi-Fi and Location, then try again.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        try {
            getSystemService(CompanionDeviceManager::class.java).associate(request, callback, null)
        } catch (e: RuntimeException) {
            Log.w("Pling", "Device link unavailable", e)
            Toast.makeText(this, "This phone doesn't support device links. Use Android's settings instead.", Toast.LENGTH_LONG).show()
        }
    }
}
