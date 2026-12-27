package com.makay.wallpaper.domain

import com.makay.wallpaper.core.WallpaperScheduler
import com.makay.wallpaper.domain.model.IntervalUnit
import com.makay.wallpaper.domain.model.QuietHoursSettings
import com.makay.wallpaper.domain.model.Schedule
import com.makay.wallpaper.domain.model.TimerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TimerModelTest {

    @Test
    fun intervalMillis_convertsUnits() {
        assertEquals(1_000L, TimerSettings(intervalValue = 1, unit = IntervalUnit.SECONDS).intervalMillis())
        assertEquals(120_000L, TimerSettings(intervalValue = 2, unit = IntervalUnit.MINUTES).intervalMillis())
        assertEquals(7_200_000L, TimerSettings(intervalValue = 2, unit = IntervalUnit.HOURS).intervalMillis())
        assertEquals(86_400_000L, TimerSettings(intervalValue = 1, unit = IntervalUnit.DAYS).intervalMillis())
    }

    @Test
    fun quietHours_handlesWindowAcrossMidnight() {
        val quiet = QuietHoursSettings(enabled = true, startMinute = 22 * 60, endMinute = 7 * 60)
        assertTrue(quiet.contains(23 * 60))
        assertTrue(quiet.contains(6 * 60))
        assertFalse(quiet.contains(12 * 60))
        assertEquals(60, quiet.minutesUntilEnd(6 * 60))
        assertEquals(480, quiet.minutesUntilEnd(23 * 60))
    }

    @Test
    fun quietHours_disabledNeverContains() {
        val quiet = QuietHoursSettings(enabled = false, startMinute = 0, endMinute = 23 * 60)
        assertFalse(quiet.contains(12 * 60))
    }

    @Test
    fun nextTrigger_isInFutureAndMatchesClock() {
        val schedule = Schedule(id = "test", hour = 8, minute = 15)
        val now = System.currentTimeMillis()
        val trigger = WallpaperScheduler.nextTriggerMillis(schedule)
        assertNotNull(trigger)
        assertTrue(trigger!! > now)
        assertTrue(trigger - now <= 24 * 60 * 60 * 1000L + 60_000L)
        val calendar = Calendar.getInstance().apply { timeInMillis = trigger }
        assertEquals(8, calendar.get(Calendar.HOUR_OF_DAY))
        assertEquals(15, calendar.get(Calendar.MINUTE))
        assertEquals(0, calendar.get(Calendar.SECOND))
    }
}
