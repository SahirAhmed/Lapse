package com.example

import com.example.data.ThemeMode
import com.example.notifications.ReminderScheduler
import com.example.ui.components.LapseFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ExampleUnitTest {

    @Test
    fun reminderTrigger_advancesByIntervalWhenTimePassed() {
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

    @Test
    fun reminderTrigger_staysTodayWhenTimeInFuture() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 29, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val next = ReminderScheduler.computeNextTriggerMillis(
            intervalDays = 1,
            hour = 9,
            minute = 30,
            nowMillis = now
        )
        val expected = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 29, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expected, next)
    }

    @Test
    fun formatters_renderScheduleAndTimeCorrectly() {
        assertEquals("09:00 AM", LapseFormatters.formatTime(9, 0))
        assertEquals("12:15 PM", LapseFormatters.formatTime(12, 15))
        assertEquals("06:45 PM", LapseFormatters.formatTime(18, 45))
        assertEquals("DAILY · 09:00 AM", LapseFormatters.formatScheduleBadge(true, 1, 9, 0))
        assertEquals("REMINDER OFF", LapseFormatters.formatScheduleBadge(false, 7, 9, 0))
    }

    @Test
    fun themeMode_cyclesAllThreeModes() {
        assertEquals(ThemeMode.DARK, ThemeMode.SYSTEM.next())
        assertEquals(ThemeMode.LIGHT, ThemeMode.DARK.next())
        assertEquals(ThemeMode.SYSTEM, ThemeMode.LIGHT.next())
    }

    @Test
    fun photoAligner_detectsShiftedSubjectOffset() {
        val w = 64
        val h = 64
        fun makeMap(centerX: Int, centerY: Int): com.example.media.PhotoAligner.FeatureMap {
            val arr = FloatArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val dx = x - centerX
                    val dy = y - centerY
                    val dist2 = dx * dx + dy * dy
                    if (dist2 in 49..144) {
                        arr[y * w + x] = 1.0f
                    }
                }
            }
            return com.example.media.PhotoAligner.FeatureMap(w, h, arr)
        }

        // Reference subject at (32, 32), target subject shifted left by 6px & up by 4px -> (26, 28)
        // To line target up onto reference, aligner should shift target right (+6/64) and down (+4/64)
        val ref = makeMap(32, 32)
        val tgt = makeMap(26, 28)
        val result = com.example.media.PhotoAligner.findBestTransform(ref, tgt)
        assertEquals(6f / w, result.offsetXFraction, 0.03f)
        assertEquals(4f / h, result.offsetYFraction, 0.03f)
        assertTrue(result.scale >= 1.0f)
    }

    @Test
    fun aiSubjectAligner_computesMedianReferenceSubjectSize() {
        val boxes = listOf(
            com.example.ai.DetectedSubjectBox(found = true, ymin = 200, xmin = 200, ymax = 500, xmax = 500), // span 0.30
            com.example.ai.DetectedSubjectBox(found = true, ymin = 100, xmin = 100, ymax = 700, xmax = 700), // span 0.60
            com.example.ai.DetectedSubjectBox(found = true, ymin = 250, xmin = 250, ymax = 700, xmax = 700), // span 0.45
            com.example.ai.DetectedSubjectBox(found = false, ymin = 0, xmin = 0, ymax = 1000, xmax = 1000)   // ignored
        )
        val refSize = com.example.ai.AiSubjectAligner.computeReferenceSubjectSize(boxes)
        assertEquals(0.45f, refSize, 0.001f)
    }

    @Test
    fun aiSubjectAligner_centersOffCenterSubjectAndNormalizesSize() {
        // Subject at top-left quadrant (center 0.30, 0.35), span = 0.25 vs reference 0.45
        val box = com.example.ai.DetectedSubjectBox(
            found = true,
            ymin = 225,
            xmin = 175,
            ymax = 475,
            xmax = 425
        )
        val alignment = com.example.ai.AiSubjectAligner.computeSubjectAlignment(
            box = box,
            referenceSubjectSize = 0.45f
        )
        // Should zoom in to match reference size (0.45 / 0.25 = 1.80) and shift right & down toward center
        assertEquals(1.80f, alignment.scale, 0.05f)
        assertTrue(alignment.offsetXFraction > 0.2f)
        assertTrue(alignment.offsetYFraction > 0.2f)
    }

    @Test
    fun supportPayload_includesAppNameAndOptionalContactInfo() {
        val req = com.example.data.SupportRequest(
            topic = "Bug Report",
            subject = "Timer issue",
            message = "The 5s timer worked great!",
            userName = "Alex",
            userContact = "alex@example.com"
        )
        val fields = com.example.data.SupportEmailSender.buildEmailFields(req, appName = "Lapse", appVersion = "1.0")
        assertEquals("[Lapse Support] Bug Report — Timer issue", fields["_subject"])
        assertEquals("Lapse (v1.0)", fields["App"])
        assertEquals("Alex", fields["User Name"])
        assertEquals("alex@example.com", fields["User Contact"])
        assertEquals("alex@example.com", fields["_replyto"])
    }

    @Test
    fun supportPayload_omitsReplyToWhenContactBlank() {
        val req = com.example.data.SupportRequest(
            topic = "Feedback",
            subject = "",
            message = "Love the monochrome look.",
            userName = "",
            userContact = ""
        )
        val fields = com.example.data.SupportEmailSender.buildEmailFields(req, appName = "Lapse", appVersion = "1.0")
        assertEquals("[Lapse Support] Feedback", fields["_subject"])
        assertEquals("Not provided", fields["User Name"])
        assertEquals("Not provided", fields["User Contact"])
        assertTrue(!fields.containsKey("_replyto"))
    }

    @Test
    fun cameraLensHelper_formatsZoomLabelsCleanly() {
        assertEquals("0.5x", com.example.media.CameraLensHelper.formatZoomLabel(0.5f))
        assertEquals("0.6x", com.example.media.CameraLensHelper.formatZoomLabel(0.6f))
        assertEquals("1x", com.example.media.CameraLensHelper.formatZoomLabel(1.0f))
        assertEquals("1.5x", com.example.media.CameraLensHelper.formatZoomLabel(1.5f))
        assertEquals("2x", com.example.media.CameraLensHelper.formatZoomLabel(2.0f))
        assertEquals("3x", com.example.media.CameraLensHelper.formatZoomLabel(3.02f))
    }

    @Test
    fun cameraLensHelper_computes35mmEquivalentFocalLength() {
        // Typical smartphone main sensor: ~5.5mm focal length on ~7.3mm x 5.5mm (9.14mm diag) -> ~26mm equiv
        val mainEq = com.example.media.CameraLensHelper.computeEquivalent35mmFocalLength(
            focalLengthMm = 5.5f,
            sensorWidthMm = 7.3f,
            sensorHeightMm = 5.5f
        )!!
        assertEquals(26.0f, mainEq, 0.5f)

        // Typical ultra-wide sensor: ~1.8mm focal length on ~4.8mm x 3.6mm (6.0mm diag) -> ~13mm equiv
        val uwEq = com.example.media.CameraLensHelper.computeEquivalent35mmFocalLength(
            focalLengthMm = 1.8f,
            sensorWidthMm = 4.8f,
            sensorHeightMm = 3.6f
        )!!
        assertEquals(13.0f, uwEq, 0.5f)
    }

    @Test
    fun cameraLensHelper_buildsDeviceNativePresetsFromPhysicalSubCameras() {
        // Dual camera (0.5x UW + 1x Main, no telephoto): should NOT invent 3x or 5x
        val dualCam = com.example.media.PhysicalCameraDescriptor(
            cameraId = "0",
            lensFacing = 1,
            equivalent35mmFocalLength = 26f,
            minZoomRatio = 0.5f,
            maxZoomRatio = 8.0f,
            isLogicalMultiCamera = true,
            hasFlashUnit = true,
            physicalSubCameraFocalLengths = listOf(13f, 26f)
        )
        assertEquals(
            listOf("0.5x", "1x", "2x"),
            com.example.media.CameraLensHelper.planLensesForFacing(listOf(dualCam)).map { it.label }
        )

        // Triple camera (0.6x UW + 1x Main + 3x Telephoto): native 0.6x, 1x, 3x
        val tripleCam = com.example.media.PhysicalCameraDescriptor(
            cameraId = "0",
            lensFacing = 1,
            equivalent35mmFocalLength = 24f,
            minZoomRatio = 0.6f,
            maxZoomRatio = 30.0f,
            isLogicalMultiCamera = true,
            hasFlashUnit = true,
            physicalSubCameraFocalLengths = listOf(13.5f, 24f, 70f)
        )
        assertEquals(
            listOf("0.6x", "1x", "3x"),
            com.example.media.CameraLensHelper.planLensesForFacing(listOf(tripleCam)).map { it.label }
        )

        // Periscope camera (0.5x UW + 1x Main + 5x Periscope): includes 2x bridge -> 0.5x, 1x, 2x, 5x
        val periscopeCam = com.example.media.PhysicalCameraDescriptor(
            cameraId = "0",
            lensFacing = 1,
            equivalent35mmFocalLength = 24f,
            minZoomRatio = 0.5f,
            maxZoomRatio = 30.0f,
            isLogicalMultiCamera = true,
            hasFlashUnit = true,
            physicalSubCameraFocalLengths = listOf(12f, 24f, 120f)
        )
        val periscopeLenses = com.example.media.CameraLensHelper.planLensesForFacing(listOf(periscopeCam))
        assertEquals(listOf("0.5x", "1x", "2x", "5x"), periscopeLenses.map { it.label })
        val defaultLens = periscopeLenses.single { it.isDefault }
        assertEquals("1x", defaultLens.label)
        assertEquals(1.0f, defaultLens.targetZoomRatio, 0.001f)
    }

    @Test
    fun cameraLensHelper_picksMainOverUltraWideAndExposesDiscretePhysicalLenses() {
        // Simulates an OEM phone listing ultra-wide FIRST ("2"), main SECOND ("0"), and telephoto THIRD ("3")
        val ultraWide = com.example.media.PhysicalCameraDescriptor(
            cameraId = "2",
            lensFacing = 1,
            equivalent35mmFocalLength = 13f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 2.0f,
            isLogicalMultiCamera = false
        )
        val mainWide = com.example.media.PhysicalCameraDescriptor(
            cameraId = "0",
            lensFacing = 1,
            equivalent35mmFocalLength = 26f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 4.0f,
            isLogicalMultiCamera = false
        )
        val telephoto = com.example.media.PhysicalCameraDescriptor(
            cameraId = "3",
            lensFacing = 1,
            equivalent35mmFocalLength = 52f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 6.0f,
            isLogicalMultiCamera = false
        )

        val lenses = com.example.media.CameraLensHelper.planLensesForFacing(
            listOf(ultraWide, mainWide, telephoto)
        )
        val defaultLens = lenses.single { it.isDefault }
        assertEquals("0", defaultLens.cameraId)
        assertEquals("1x", defaultLens.label)

        val uwLens = lenses.first { it.label == "0.5x" }
        assertEquals("2", uwLens.cameraId)

        val teleLens = lenses.first { it.label == "2x" }
        assertEquals("3", teleLens.cameraId)
        assertTrue(teleLens.isPhysicalLens)
    }

    @Test
    fun cameraLensHelper_computesWysiwygMirrorPreviewScaleX() {
        val back = androidx.camera.core.CameraSelector.LENS_FACING_BACK
        val front = androidx.camera.core.CameraSelector.LENS_FACING_FRONT

        // Rear camera: normal -> 1f, mirrored -> -1f
        assertEquals(1f, com.example.media.CameraLensHelper.computePreviewScaleX(back, mirrorEnabled = false), 0.001f)
        assertEquals(-1f, com.example.media.CameraLensHelper.computePreviewScaleX(back, mirrorEnabled = true), 0.001f)

        // Front camera (PreviewView already mirrors natively): mirrored -> 1f, un-mirrored -> -1f
        assertEquals(1f, com.example.media.CameraLensHelper.computePreviewScaleX(front, mirrorEnabled = true), 0.001f)
        assertEquals(-1f, com.example.media.CameraLensHelper.computePreviewScaleX(front, mirrorEnabled = false), 0.001f)
    }
}
