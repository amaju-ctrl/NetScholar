@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.netscholar.app.data.Drive
import com.netscholar.app.data.Repo
import com.netscholar.app.data.VoiceClip
import com.netscholar.app.data.VoiceTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun formatSeconds(total: Int): String = "%d:%02d".format(total / 60, total % 60)

/** Only one voice note plays at a time. */
private object VoiceHub {
    var stopActive: (() -> Unit)? = null
    fun claim(stop: () -> Unit) {
        stopActive?.invoke()
        stopActive = stop
    }
}

private class PlayerHolder { var mp: MediaPlayer? = null }

/** Plays a voice note: streams from the sender's Drive link, or plays a local file (preview before sending). */
@Composable
fun VoicePlayer(url: String, fallbackUrl: String?, durationSec: Int) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val holder = remember(url) { PlayerHolder() }
    var state by remember(url) { mutableStateOf("idle") } // idle, loading, playing, paused, error
    var progress by remember(url) { mutableFloatStateOf(0f) }

    fun reset() {
        runCatching { holder.mp?.release() }
        holder.mp = null
        state = "idle"
        progress = 0f
    }

    DisposableEffect(url) { onDispose { runCatching { holder.mp?.release() }; holder.mp = null } }

    LaunchedEffect(state) {
        while (state == "playing") {
            val pos = runCatching { holder.mp?.let { it.currentPosition to it.duration } }.getOrNull()
            if (pos != null && pos.second > 0) progress = (pos.first.toFloat() / pos.second).coerceIn(0f, 1f)
            delay(200)
        }
    }

    fun toggle() {
        when (state) {
            "playing" -> { runCatching { holder.mp?.pause() }; state = "paused" }
            "paused" -> { runCatching { holder.mp?.start() }; state = "playing" }
            "loading" -> {}
            else -> {
                VoiceHub.claim { reset() }
                state = "loading"
                try {
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    if (url.startsWith("http")) mp.setDataSource(url) else mp.setDataSource(ctx, Uri.parse(url))
                    mp.setOnPreparedListener { it.start(); state = "playing" }
                    mp.setOnCompletionListener { reset() }
                    mp.setOnErrorListener { _, _, _ -> runCatching { mp.release() }; holder.mp = null; state = "error"; true }
                    holder.mp = mp
                    mp.prepareAsync()
                } catch (e: Exception) {
                    state = "error"
                }
            }
        }
    }

    Column(Modifier.widthIn(min = 200.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { toggle() }, enabled = state != "loading") {
                if (state == "loading") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (state == "playing") "Pause" else "Play")
            }
            Spacer(Modifier.size(10.dp))
            Column {
                Text("Voice note", fontWeight = FontWeight.SemiBold)
                Text(formatSeconds(durationSec), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state == "playing" || state == "paused") {
            Spacer(Modifier.size(6.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        if (state == "error") {
            Text("Could not play it here.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            if (fallbackUrl != null) TextButton(onClick = { runCatching { uri.openUri(fallbackUrl) } }) { Text("Open in Google Drive") }
        }
    }
}

/**
 * Voice note composer: record live (up to 2 minutes) or choose an audio file (up to 5 minutes).
 * The audio is uploaded to the SENDER'S OWN Google Drive, then [onPublish] stores only the link.
 */
@Composable
fun VoiceComposer(onPublish: suspend (Drive.Uploaded, Int) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf("idle") } // idle, recording, ready, sending
    var clip by remember { mutableStateOf<VoiceClip?>(null) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsedSec by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) { onDispose { if (mode == "recording") VoiceTools.cancel() } }

    fun stopRecording() {
        val f: File? = VoiceTools.stop()
        if (f == null) { mode = "idle"; error = "That was too short. Hold on a little longer and try again."; return }
        val uri = Uri.fromFile(f)
        val measured = VoiceTools.durationSec(ctx, uri)
        val secs = if (measured > 0) measured else maxOf(1, elapsedSec)
        clip = VoiceClip(uri, "audio/mp4", secs, f.name, f.length())
        mode = "ready"
    }

    fun startRecording() {
        error = null
        try {
            VoiceTools.start(ctx)
            startedAt = System.currentTimeMillis()
            elapsedSec = 0
            mode = "recording"
        } catch (e: Exception) {
            VoiceTools.cancel()
            error = "Could not start recording. Is another app using the microphone?"
        }
    }

    LaunchedEffect(mode) {
        while (mode == "recording") {
            elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
            if (elapsedSec >= VoiceTools.MAX_RECORD_SEC) { stopRecording(); break }
            delay(250)
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else error = "Allow the microphone to record voice notes (Phone Settings > Apps > NetScholar > Permissions)."
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            error = null
            val mime = ctx.contentResolver.getType(uri).orEmpty()
            if (!mime.startsWith("audio/")) { error = "Please choose an audio file."; return@launch }
            var name = "audio"
            var size = 0L
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) name = c.getString(n).orEmpty().ifBlank { "audio" }
                    if (s >= 0) size = c.getLong(s)
                }
            }
            if (size > VoiceTools.MAX_FILE_BYTES) { error = "That audio file is larger than 10 MB."; return@launch }
            val secs = withContext(Dispatchers.IO) { VoiceTools.durationSec(ctx, uri) }
            when {
                secs < 1 -> error = "Could not read that audio file."
                secs > VoiceTools.MAX_FILE_SEC -> error = "Audio can be at most 5 minutes."
                else -> { clip = VoiceClip(uri, mime, secs, name, size); mode = "ready" }
            }
        }
    }

    suspend fun publish(token: String) {
        val c = clip ?: return
        var uploaded: Drive.Uploaded? = null
        try {
            status = "Uploading to your Google Drive..."
            val bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(c.uri)!!.use { it.readBytes() } }
            uploaded = Drive.upload(token, c.displayName, c.mime, bytes)
            status = "Sending..."
            onPublish(uploaded, c.durationSec)
            if (c.uri.scheme == "file") runCatching { File(c.uri.path!!).delete() }
            onClose()
        } catch (e: Exception) {
            uploaded?.let { runCatching { Drive.delete(token, it.id) } }
            error = Repo.friendly(e)
            mode = "ready"
        }
        status = null
    }

    val requestDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { publish(token) } else { error = err; mode = "ready"; status = null }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (mode) {
            "idle" -> {
                Text("Send a voice note", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }) { Text("Record") }
                    OutlinedButton(onClick = { filePicker.launch(arrayOf("audio/*")) }) { Text("Choose audio file") }
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
            "recording" -> {
                Text("Recording...  ${formatSeconds(elapsedSec)} / ${formatSeconds(VoiceTools.MAX_RECORD_SEC)}", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { stopRecording() }) { Text("Stop") }
                    OutlinedButton(onClick = { VoiceTools.cancel(); mode = "idle" }) { Text("Cancel") }
                }
            }
            "ready", "sending" -> {
                val c = clip
                if (c != null) {
                    VoicePlayer(c.uri.toString(), null, c.durationSec)
                    Text("${c.displayName} • ${formatSeconds(c.durationSec)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = mode == "ready", onClick = {
                        error = null; mode = "sending"; status = "Asking for Google Drive access..."; requestDrive()
                    }) { Text("Send") }
                    OutlinedButton(enabled = mode == "ready", onClick = {
                        clip?.let { if (it.uri.scheme == "file") runCatching { File(it.uri.path!!).delete() } }
                        clip = null; mode = "idle"; error = null
                    }) { Text("Discard") }
                    if (mode == "sending") CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
