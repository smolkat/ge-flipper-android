package com.smolkat.geflipper.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.smolkat.geflipper.MainActivity
import com.smolkat.geflipper.R

class LimitResetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getIntExtra(EXTRA_ITEM_ID, -1)
        val itemName = intent.getStringExtra(EXTRA_ITEM_NAME) ?: "GE Item"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return
            }
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(nm)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingOpen = PendingIntent.getActivity(context, itemId, openIntent, piFlags)

        val notif = android.app.Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ge)
            .setContentTitle("4h Buy Limit Reset")
            .setContentText("$itemName is ready to flip again on the GE.")
            .setAutoCancel(true)
            .setContentIntent(pendingOpen)
            .build()

        nm.notify(NOTIF_BASE_ID + itemId.coerceAtLeast(0), notif)
    }

    companion object {
        const val CHANNEL_ID = "ge_limit_resets"
        const val EXTRA_ITEM_ID = "extra_item_id"
        const val EXTRA_ITEM_NAME = "extra_item_name"
        private const val NOTIF_BASE_ID = 4100

        fun ensureChannel(nm: NotificationManager) {
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "GE 4-Hour Limit Resets",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when an item's 4-hour Grand Exchange buy limit expires"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }
}
