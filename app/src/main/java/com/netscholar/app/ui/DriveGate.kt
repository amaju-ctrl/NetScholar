package com.netscholar.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.Identity
import com.netscholar.app.data.Drive
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch

/**
 * Returns a function that asks for Google Drive access (showing Google's consent screen only the first time)
 * and reports back through [onResult] as (accessToken, null) or (null, errorMessage).
 */
@Composable
fun rememberDriveAccess(onResult: (String?, String?) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onResult)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        scope.launch {
            try {
                if (res.resultCode != Activity.RESULT_OK) throw IllegalStateException("Google Drive access was not granted.")
                val r = Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data)
                val token = r.accessToken ?: throw IllegalStateException("No Drive access token received.")
                callback(token, null)
            } catch (e: Exception) {
                callback(null, Repo.friendly(e))
            }
        }
    }

    return remember {
        {
            scope.launch {
                try {
                    val auth = Drive.authorize(ctx)
                    if (auth.hasResolution()) {
                        launcher.launch(IntentSenderRequest.Builder(auth.pendingIntent!!.intentSender).build())
                    } else {
                        val token = auth.accessToken ?: throw IllegalStateException("No Drive access token received.")
                        callback(token, null)
                    }
                } catch (e: Exception) {
                    callback(null, Repo.friendly(e))
                }
            }
            Unit
        }
    }
}
