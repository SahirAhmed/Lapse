package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.LapseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_COLLECTION_REMINDER) return
        val collectionId = intent.getLongExtra(ReminderScheduler.EXTRA_COLLECTION_ID, -1L)
        if (collectionId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = LapseDatabase.getInstance(context).lapseDao()
                val collection = dao.getCollectionById(collectionId)
                val scheduler = ReminderScheduler(context)
                if (collection != null && collection.reminderEnabled) {
                    scheduler.postReminderNotification(collection.id, collection.name)
                    scheduler.scheduleOrCancel(collection, forceFutureInterval = true)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
