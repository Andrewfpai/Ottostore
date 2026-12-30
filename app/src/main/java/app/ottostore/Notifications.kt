package app.ottostore

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object Notifications {
    private const val CHANNEL = "updates"
    private const val ID_UPDATES = 1
    private const val ID_CONFIRM = 2
    private const val ID_UPDATED = 3

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When new versions of your apps are ready"
            }
        )
    }

    /** [ready] holds "Name version" for each update that is waiting for the user. */
    fun updatesReady(context: Context, ready: List<String>) {
        if (ready.isEmpty()) return
        val title = if (ready.size == 1) "${ready[0]} is ready" else "${ready.size} updates ready"
        val text = if (ready.size == 1) "Open Ottostore to install." else ready.joinToString(", ")
        post(context, ID_UPDATES, title, text)
    }

    /** [updated] holds "Name version" for each app that was updated quietly. */
    fun updated(context: Context, updated: List<String>) {
        if (updated.isEmpty()) return
        val title = if (updated.size == 1) "Updated ${updated[0]}" else "Updated ${updated.size} apps"
        val text = if (updated.size == 1) "It's ready to use." else updated.joinToString(", ")
        post(context, ID_UPDATED, title, text)
    }

    fun confirmNeeded(context: Context, appName: String) {
        post(context, ID_CONFIRM, "$appName is ready to install", "Tap to finish installing.")
    }

    fun cancelConfirm(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_CONFIRM)
    }

    fun cancelAll(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }

    private fun post(context: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ottostore)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (e: SecurityException) {
            // Notifications were turned off; nothing else to do.
        }
    }
}
