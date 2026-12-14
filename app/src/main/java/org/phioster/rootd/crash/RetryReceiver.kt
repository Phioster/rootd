package org.phioster.rootd.crash

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import org.phioster.rootd.MainActivity
import org.phioster.rootd.core.afterRetry

private const val CHANNEL = "crash"
private const val NOTIFICATION_ID = 1

class RetryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        retryRootd(context)
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/** Clears the crash state and the `:crashloop` flag, and removes the notification. */
fun retryRootd(context: Context) {
    runCatching { saveCrashState(context, afterRetry(readCrashState(context)), clearCrashNext = true) }
    runCatching { context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID) }
}

fun showCrashNotification(context: Context) = runCatching {
    val nm = context.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CHANNEL, "crash", NotificationManager.IMPORTANCE_DEFAULT))
    val retry = PendingIntent.getBroadcast(
        context, 0, Intent(context, RetryReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val icon = Icon.createWithResource(context, android.R.drawable.stat_notify_error)
    val n = Notification.Builder(context, CHANNEL)
        .setSmallIcon(icon)
        .setContentTitle("rootd crashed")
        .setContentIntent(retry)
        .addAction(Notification.Action.Builder(icon, "[retry rootd]", retry).build())
        .setAutoCancel(true)
        .build()
    nm.notify(NOTIFICATION_ID, n)
}
