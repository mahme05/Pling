package app.pling

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.RingtoneManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val TAG = "Pling"
private const val MAX_SECONDS = 10

/** Reads, renders, saves and previews notification sounds. All functions block; call them off the main thread. */
class Sounds(private val ctx: Context) {
    private val resolver = ctx.contentResolver

    /** Last decoded base sound, so moving a slider does not decode the file again. */
    private var cached: Pair<String, Pcm>? = null
    private var track: AudioTrack? = null

    fun currentChime(): String? =
        RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_NOTIFICATION)?.toString()

    fun canRead(uri: String) = decode(Uri.parse(uri)) != null

    @Synchronized
    private fun base(uri: String?): Pcm {
        val key = uri ?: "chime:${currentChime()}"
        cached?.let { (k, pcm) -> if (k == key) return pcm }
        val pcm = uri?.let { decode(Uri.parse(it)) }
            ?: decode(Settings.System.DEFAULT_NOTIFICATION_URI)
            ?: currentChime()?.let { decode(Uri.parse(it)) }
            ?: builtInChime()
        cached = key to pcm
        return pcm
    }

    fun render(shape: Shape, base: String?): Pcm = base(base).shaped(shape)

    /** Writes the tune into Notifications/, reusing its existing file, and returns the file's URI. */
    fun save(tune: Tune): String {
        val wav = render(tune.shape, tune.base).toWav()
        tune.uri?.let { existing ->
            try {
                write(Uri.parse(existing), wav)
                return existing
            } catch (e: Exception) { // file deleted, or owned by a previous install
                Log.i(TAG, "Making a new file for ${tune.title}: $e")
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${tune.title}.wav")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_NOTIFICATIONS + "/")
            put(MediaStore.Audio.AudioColumns.IS_NOTIFICATION, 1)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("MediaStore refused the file")
        try {
            write(uri, wav)
        } catch (e: Exception) {
            delete(uri.toString())
            throw e
        }
        return uri.toString()
    }

    private fun write(uri: Uri, wav: ByteArray) {
        (resolver.openOutputStream(uri, "wt") ?: throw IOException("No stream for $uri")).use { it.write(wav) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    fun delete(uri: String) {
        try {
            resolver.delete(Uri.parse(uri), null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete $uri", e)
        }
    }

    /** Plays at notification loudness, or as media when the phone is muted so a preview is still heard. */
    @Synchronized
    fun play(shape: Shape, base: String?) {
        val pcm = render(shape, base)
        stop()
        if (pcm.data.isEmpty()) return
        val normal = ctx.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (normal) AudioAttributes.USAGE_NOTIFICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(pcm.rate)
                    .setChannelMask(if (pcm.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.data.size * 2)
            .build()
            .apply {
                write(pcm.data, 0, pcm.data.size)
                play()
            }
    }

    @Synchronized
    fun stop() {
        track?.release()
        track = null
    }

    private fun decode(uri: Uri): Pcm? = try {
        resolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
            val extractor = MediaExtractor()
            try {
                if (fd.declaredLength < 0) extractor.setDataSource(fd.fileDescriptor)
                else extractor.setDataSource(fd.fileDescriptor, fd.startOffset, fd.declaredLength)
                val index = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
                }
                index?.let {
                    extractor.selectTrack(it)
                    decode(extractor, extractor.getTrackFormat(it))
                }
            } finally {
                extractor.release()
            }
        }
    } catch (e: Exception) {
        Log.i(TAG, "Cannot read $uri: $e")
        null
    }

    private fun decode(extractor: MediaExtractor, format: MediaFormat): Pcm? {
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (!playable(rate, channels)) return null
            val out = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (idle < 200 && out.size() < rate * channels * 2 * MAX_SECONDS) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                        inputDone = n < 0
                        if (inputDone) codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        else codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    val encoding = codec.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    if (encoding != AudioFormat.ENCODING_PCM_16BIT || !playable(rate, channels)) return null
                } else if (o >= 0) {
                    idle = 0
                    val chunk = ByteArray(info.size)
                    codec.getOutputBuffer(o)!!.apply { position(info.offset) }.get(chunk)
                    out.write(chunk)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else {
                    idle++
                }
            }
            if (out.size() == 0) return null
            val shorts = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
            return Pcm(rate, channels, ShortArray(shorts.remaining()).also(shorts::get))
        } finally {
            codec.release()
        }
    }
}
