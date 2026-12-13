@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.AppUpdate
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch
import java.io.File

/**
 * Wraps the whole app. If this phone's build is older than the mandatory minimum, nothing else can be used
 * until the update is installed. A normal update only shows a dialog that can be dismissed.
 */
@Composable
fun UpdateGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<AppUpdate.Info?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { info = AppUpdate.check(ctx) }

    val i = info
    val installed = AppUpdate.installedCode(ctx)
    val mandatory = i != null && installed < i.minVersionCode
    val optional = i != null && !mandatory && installed < i.versionCode

    if (mandatory && i != null) {
        Column(
            Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NetScholarLogo(88.dp)
            Spacer(Modifier.height(16.dp))
            Text("Update required", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Please install the new version to keep using NetScholar.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            UpdatePanel(i, mandatory = true, onLater = null)
        }
    } else {
        content()
        if (optional && i != null && !dismissed) {
            AlertDialog(
                onDismissRequest = { dismissed = true },
                title = { Text("New update available") },
                text = { UpdatePanel(i, mandatory = false, onLater = { dismissed = true }) },
                confirmButton = {}
            )
        }
    }
}

/** Download, then install. Shows progress and tells the user when Android needs permission to install. */
@Composable
fun UpdatePanel(info: AppUpdate.Info, mandatory: Boolean, onLater: (() -> Unit)?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var stage by remember(info.versionCode) { mutableStateOf("idle") } // idle, downloading, ready
    var progress by remember(info.versionCode) { mutableFloatStateOf(0f) }
    var file by remember(info.versionCode) { mutableStateOf<File?>(null) }
    var message by remember(info.versionCode) { mutableStateOf<String?>(null) }

    fun install() {
        val f = file ?: return
        if (!AppUpdate.canInstall(ctx)) {
            message = "Allow NetScholar to install updates on the screen that opens, press back, then tap Install again."
            runCatching { AppUpdate.openInstallPermission(ctx) }
            return
        }
        runCatching { AppUpdate.install(ctx, f) }.onFailure { message = "Could not open the installer." }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Version ${info.versionName}", fontWeight = FontWeight.Bold)
        if (info.notes.isNotBlank()) Text(info.notes)
        if (mandatory) Text("This update is required.", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
        when (stage) {
            "idle" -> Button(modifier = Modifier.fillMaxWidth(), onClick = {
                stage = "downloading"; progress = 0f; message = null
                scope.launch {
                    try {
                        file = AppUpdate.download(ctx, info.apkUrl) { progress = it }
                        stage = "ready"
                        install()
                    } catch (e: Exception) { stage = "idle"; message = Repo.friendly(e) }
                }
            }) { Text("Download and install") }
            "downloading" -> {
                if (progress > 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("Downloading...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Button(modifier = Modifier.fillMaxWidth(), onClick = { install() }) { Text("Install now") }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!mandatory && onLater != null && stage != "downloading") TextButton(onClick = onLater) { Text("Not now") }
    }
}

/** Settings card: shows the installed build and lets people check for updates by hand. */
@Composable
fun UpdateSettingsCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<AppUpdate.Info?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    RoyalCard {
        Text("App updates", fontWeight = FontWeight.Bold)
        Text("Installed: version ${AppUpdate.installedName(ctx)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(enabled = !checking, onClick = {
            scope.launch {
                checking = true; status = null; found = null
                val i = AppUpdate.check(ctx)
                when {
                    i == null -> status = "Could not check right now (no connection, or no release published yet)."
                    AppUpdate.installedCode(ctx) < i.versionCode -> found = i
                    else -> status = "You have the latest version."
                }
                checking = false
            }
        }) { Text(if (checking) "Checking..." else "Check for updates") }
        status?.let { Spacer(Modifier.height(6.dp)); Text(it, color = MaterialTheme.colorScheme.tertiary) }
        found?.let { Spacer(Modifier.height(8.dp)); UpdatePanel(it, mandatory = false, onLater = { found = null }) }
    }
}
