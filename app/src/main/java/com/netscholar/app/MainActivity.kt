package com.netscholar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.netscholar.app.alarm.EventAlarms
import com.netscholar.app.ui.NetScholarApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EventAlarms.ensureChannel(this)
        EventAlarms.rescheduleAll(this)
        setContent { NetScholarApp() }
    }
}
