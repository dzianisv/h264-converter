package com.example

import android.app.Notification
import android.content.Intent
import com.example.service.ConversionService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * v0.2.12: the foreground-service notification must carry a
 * real progress bar — determinate when a percent is supplied,
 * indeterminate while the encoder reports none. (Before this
 * the notification was text-only; the owner flagged the
 * missing bar on a real phone.)
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class NotificationProgressTest {

    private fun service(): ConversionService =
        Robolectric.buildService(ConversionService::class.java).create().get()

    @Test
    fun determinateProgressBarWhenPercentKnown() {
        val intent = Intent().putExtra("percent", 42)
        val n = service().buildNotification("Converting clip.mp4 · 42%", intent)
        assertEquals(100, n.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(42, n.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(false, n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }

    @Test
    fun indeterminateProgressBarWhenPercentUnknown() {
        val n = service().buildNotification("Converting clip.mp4", Intent())
        assertEquals(100, n.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertTrue(n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }
}
