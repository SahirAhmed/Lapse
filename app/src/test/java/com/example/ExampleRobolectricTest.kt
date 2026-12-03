package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPhotoStorage
import com.example.notifications.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Lapse", appName)
    }

    @Test
    fun `sanitize collection folder names cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = LocalPhotoStorage(context)
        assertEquals("Monstera_Growth", storage.sanitizeFolderName("Monstera Growth!"))
        assertEquals("Daily_Sky_2026", storage.sanitizeFolderName("  Daily   Sky / 2026 "))
        assertEquals("Collection", storage.sanitizeFolderName("   ???  "))
    }

    @Test
    fun `reminder trigger advances by interval when time has passed`() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 29, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val next = ReminderScheduler.computeNextTriggerMillis(
            intervalDays = 3,
            hour = 9,
            minute = 0,
            nowMillis = now
        )
        assertTrue(next > now)

        val expected = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 2, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expected, next)
    }
}
