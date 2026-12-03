package com.example

import android.app.Application
import com.example.data.LapseDatabase
import com.example.data.LapseRepository
import com.example.data.LocalPhotoStorage
import com.example.data.SupportEmailSender
import com.example.data.ThemePreferences
import com.example.ai.AiSubjectAligner
import com.example.media.Mp4TimelapseExporter
import com.example.media.PhotoAligner
import com.example.notifications.ReminderScheduler

class LapseApplication : Application() {

    lateinit var database: LapseDatabase
        private set

    lateinit var localPhotoStorage: LocalPhotoStorage
        private set

    lateinit var reminderScheduler: ReminderScheduler
        private set

    lateinit var photoAligner: PhotoAligner
        private set

    lateinit var aiSubjectAligner: AiSubjectAligner
        private set

    lateinit var repository: LapseRepository
        private set

    lateinit var themePreferences: ThemePreferences
        private set

    lateinit var mp4Exporter: Mp4TimelapseExporter
        private set

    lateinit var supportEmailSender: SupportEmailSender
        private set

    override fun onCreate() {
        super.onCreate()
        database = LapseDatabase.getInstance(this)
        localPhotoStorage = LocalPhotoStorage(this)
        reminderScheduler = ReminderScheduler(this).apply {
            ensureNotificationChannel()
        }
        photoAligner = PhotoAligner(this)
        aiSubjectAligner = AiSubjectAligner(this)
        repository = LapseRepository(
            dao = database.lapseDao(),
            storage = localPhotoStorage,
            reminderScheduler = reminderScheduler,
            photoAligner = photoAligner,
            aiSubjectAligner = aiSubjectAligner
        )
        themePreferences = ThemePreferences(this)
        mp4Exporter = Mp4TimelapseExporter(this)
        supportEmailSender = SupportEmailSender()
    }
}
