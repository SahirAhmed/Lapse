package com.example.notifications

import android.Manifest
import android.app.AlarmManager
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
import com.example.MainActivity
import com.example.R
import com.example.data.CollectionEntity
import java.util.Calendar

class ReminderScheduler(private val context: Context) {

    fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun scheduleOrCancel(collection: CollectionEntity, forceFutureInterval: Boolean = false) {
        if (!collection.reminderEnabled) {
            cancelReminder(collection.id)
            return
        }
        val triggerAtMillis = computeNextTriggerMillis(
            intervalDays = collection.intervalDays.coerceAtLeast(1),
            hour = collection.reminderHour.coerceIn(0, 23),
            minute = collection.reminderMinute.coerceIn(0, 59),
            forceFutureInterval = forceFutureInterval
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildAlarmPendingIntent(collection.id, collection.name)

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent
        )
    }

    fun cancelReminder(collectionId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_COLLECTION_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            collectionId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun postReminderNotification(collectionId: Long, collectionName: String) {
        ensureNotificationChannel()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openDetailIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_COLLECTION_ID, collectionId)
            putExtra(EXTRA_OPEN_CAMERA, false)
        }
        val detailPendingIntent = PendingIntent.getActivity(
            context,
            (collectionId * 10 + 1).toInt(),
            openDetailIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openCameraIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_COLLECTION_ID, collectionId)
            putExtra(EXTRA_OPEN_CAMERA, true)
        }
        val cameraPendingIntent = PendingIntent.getActivity(
            context,
            (collectionId * 10 + 2).toInt(),
            openCameraIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(context.getString(R.string.notif_title, collectionName))
            .setContentText(context.getString(R.string.notif_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(detailPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_camera,
                context.getString(R.string.notif_action_capture),
                cameraPendingIntent
            )
            .build()

        NotificationManagerCompat.from(context).notify(collectionId.toInt(), notification)
    }

    private fun buildAlarmPendingIntent(collectionId: Long, collectionName: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_COLLECTION_REMINDER
            putExtra(EXTRA_COLLECTION_ID, collectionId)
            putExtra(EXTRA_COLLECTION_NAME, collectionName)
        }
        return PendingIntent.getBroadcast(
            context,
            collectionId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "lapse_collection_reminders"
        const val ACTION_COLLECTION_REMINDER = "com.example.lapse.ACTION_COLLECTION_REMINDER"
        const val EXTRA_COLLECTION_ID = "extra_collection_id"
        const val EXTRA_COLLECTION_NAME = "extra_collection_name"
        const val EXTRA_OPEN_CAMERA = "extra_open_camera"

        fun computeNextTriggerMillis(
            intervalDays: Int,
            hour: Int,
            minute: Int,
            nowMillis: Long = System.currentTimeMillis(),
            forceFutureInterval: Boolean = false
        ): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (forceFutureInterval) {
                cal.add(Calendar.DAY_OF_YEAR, intervalDays.coerceAtLeast(1))
            } else if (cal.timeInMillis <= nowMillis + 5_000L) {
                cal.add(Calendar.DAY_OF_YEAR, intervalDays.coerceAtLeast(1))
            }
            return cal.timeInMillis
        }
    }
}
