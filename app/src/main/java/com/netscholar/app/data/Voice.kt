package com.netscholar.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import java.io.File

data class VoiceClip(
    val uri: Uri,
    val mime: String,
    val durationSec: Int,
    val displayName: String,
    val sizeBytes: Long
)

/** Records short voice notes (AAC in .m4a, mono, small files) and reads audio lengths. */
object VoiceTools {
    const val MAX_RECORD_SEC = 120
    const val MAX_FILE_SEC = 300
    const val MAX_FILE_BYTES = 10L * 1024 * 1024

    private var recorder: MediaRecorder? = null
    private var file: File? = null

    fun start(ctx: Context): File {
        cancel()
        val f = File(ctx.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(22050)
            r.setAudioEncodingBitRate(48_000)
            r.setMaxDuration(MAX_RECORD_SEC * 1000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            runCatching { r.release() }
            f.delete()
            throw e
        }
        recorder = r
        file = f
        return f
    }

    /** Returns the recorded file, or null if it was too short to save. */
    fun stop(): File? {
        val r = recorder ?: return null
        val f = file
        recorder = null
        file = null
        return try {
            r.stop()
            r.release()
            f
        } catch (e: RuntimeException) {
            runCatching { r.release() }
            f?.delete()
            null
        }
    }

    fun cancel() {
        val r = recorder
        val f = file
        recorder = null
        file = null
        if (r != null) {
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        f?.delete()
    }

    fun durationSec(ctx: Context, uri: Uri): Int {
        val m = MediaMetadataRetriever()
        return try {
            m.setDataSource(ctx, uri)
            val ms = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            ((ms + 500) / 1000).toInt()
        } catch (e: Exception) {
            0
        } finally {
            runCatching { m.release() }
        }
    }
}
