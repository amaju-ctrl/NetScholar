package com.netscholar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.netscholar.app.alarm.EventAlarms
import com.netscholar.app.ui.NetScholarApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check proves requests come from the real app. It only works for apps installed from Google Play,
        // so it stays in "monitor" mode until you switch enforcement on in the Firebase console after the Play release.
        runCatching {
            com.google.firebase.FirebaseApp.initializeApp(this)
            com.google.firebase.appcheck.FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
            )
        }
        EventAlarms.ensureChannel(this)
        EventAlarms.rescheduleAll(this)
        setContent { NetScholarApp() }
    }
}
