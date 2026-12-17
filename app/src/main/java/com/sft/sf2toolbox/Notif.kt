package com.sft.sf2toolbox

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object Notif {
    private const val CHANNEL = "sft_channel"

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "SF2 Toolbox", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
    }

    fun build(
        ctx: Context,
        text: String,
        actions: List<Pair<String, PendingIntent>> = emptyList()
    ): Notification {
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("SF2 Toolbox")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
        for ((label, pi) in actions) {
            b.addAction(Notification.Action.Builder(null, label, pi).build())
        }
        return b.build()
    }

    fun serviceIntent(ctx: Context, cls: Class<*>, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            ctx, requestCode, Intent(ctx, cls).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
