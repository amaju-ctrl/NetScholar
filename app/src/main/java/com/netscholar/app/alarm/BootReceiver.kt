package com.netscholar.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Phones forget alarms when they restart; this puts them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) EventAlarms.rescheduleAll(ctx)
    }
}
