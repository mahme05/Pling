package app.pling

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

enum class PlaceResult { Done, Silent, NeedsLink, Failed }

/**
 * Sees which channel an app just rang on, and edits channel sounds when the user asks.
 * It never reads notification content.
 */
class ChimeListener : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }

    override fun onListenerConnected() {
        instance = this
        val ranking = currentRanking ?: return
        activeNotifications?.sortedBy { it.postTime }?.forEach { note(it, ranking) }
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) = note(sbn, rankingMap)

    private fun note(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val isSummary = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        if (sbn.isOngoing || isSummary || sbn.packageName == packageName || sbn.user != Process.myUserHandle()) return
        val ranking = Ranking()
        if (!rankingMap.getRanking(sbn.key, ranking)) return
        val channel = ranking.channel ?: return
        if (channel.importance < NotificationManager.IMPORTANCE_DEFAULT) return
        Store.saw(Seen(sbn.packageName, channel.id, channel.label(), channel.sound?.toString(), sbn.postTime))
    }

    /** All channels of [pkg]. Throws SecurityException until the user has linked a companion device. */
    fun channelsOf(pkg: String): List<NotificationChannel> =
        getNotificationChannels(pkg, Process.myUserHandle()).orEmpty()

    /** Sets a channel's sound ([sound] null = none) and confirms Android kept it. */
    fun setSound(pkg: String, channelId: String, sound: Uri?): PlaceResult {
        try {
            val channel = channelsOf(pkg).find { it.id == channelId } ?: return PlaceResult.Failed
            if (channel.importance < NotificationManager.IMPORTANCE_DEFAULT) return PlaceResult.Silent
            channel.setSound(sound, channel.audioAttributes ?: defaultAttributes)
            updateNotificationChannel(pkg, Process.myUserHandle(), channel)
            repeat(4) {
                val now = channelsOf(pkg).find { it.id == channelId }?.sound
                if (now == sound || sameSound(now?.toString(), sound?.toString())) return PlaceResult.Done
                Thread.sleep(150)
            }
            return PlaceResult.Failed
        } catch (e: SecurityException) {
            Log.i("Pling", "Not allowed to edit channels: ${e.message}")
            return PlaceResult.NeedsLink
        } catch (e: RuntimeException) {
            Log.w("Pling", "Could not set the sound of $pkg / $channelId", e)
            return PlaceResult.Failed
        }
    }

    companion object {
        /** The bound service, or null while notification access is off. */
        @Volatile
        var instance: ChimeListener? = null
            private set

        private val defaultAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}

fun NotificationChannel.label(): String = name?.toString()?.takeIf(String::isNotBlank) ?: id
