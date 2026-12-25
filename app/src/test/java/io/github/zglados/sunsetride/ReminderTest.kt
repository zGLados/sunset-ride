package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val standard = Reminder(on = true)
    private fun at(text: String) = LocalDateTime.parse("2025-$text").atZone(zone).toInstant()
    private fun time(open: String, end: String, now: String, reminder: Reminder = standard) =
        reminderTime(at(open), at(end), at(now), reminder, zone)

    @Test
    fun outsideQuietHours() {
        assertEquals(at("12-12T10:00"), time("12-10T22:00", "12-12T22:00", "12-10T12:00"))
        // Late start, for example after switching on the phone: at once
        assertEquals(at("12-12T15:00"), time("12-10T22:00", "12-12T22:00", "12-12T15:00"))
        assertNull(time("12-10T22:00", "12-12T22:00", "12-12T22:00"))
        // Never before the window opens
        assertEquals(at("12-11T10:00"), time("12-11T10:00", "12-12T10:00", "12-10T12:00", standard.copy(leadHours = 24)))
    }

    @Test
    fun quietHoursOverMidnight() {
        // 12 hours before the end is 03:00: the evening before
        assertEquals(at("12-11T20:30"), time("12-10T15:00", "12-12T15:00", "12-10T16:00"))
        // Evening is over: in the morning
        assertEquals(at("12-12T08:00"), time("12-10T15:00", "12-12T15:00", "12-11T23:00"))
        assertEquals(at("12-12T08:00"), time("12-10T15:00", "12-12T15:00", "12-11T20:45"))
        // Window closes before the quiet hours end
        assertNull(time("12-10T07:00", "12-12T07:00", "12-11T23:00"))
        // The end of the quiet hours is not quiet
        assertEquals(at("12-12T08:00"), time("12-10T20:00", "12-12T20:00", "12-10T21:00"))
    }

    @Test
    fun otherQuietHours() {
        val day = Reminder(true, 6, quietFrom = 9, quietTo = 17)
        assertEquals(at("12-12T08:30"), time("12-10T18:00", "12-12T18:00", "12-10T19:00", day))
        val none = Reminder(true, 12, quietFrom = 0, quietTo = 0)
        assertEquals(at("12-12T03:00"), time("12-10T15:00", "12-12T15:00", "12-10T16:00", none))
    }

    @Test
    fun clockChange() {
        // Summer time ends on 26 October: 12 real hours before 14:00 is 02:00 winter time or 03:00 summer time
        assertEquals(at("10-25T20:30"), time("10-24T15:00", "10-26T14:00", "10-24T16:00"))
        assertEquals(at("10-26T08:00"), time("10-24T15:00", "10-26T14:00", "10-25T22:00"))
        assertEquals(at("03-30T08:00"), time("03-28T15:00", "03-30T14:00", "03-29T22:00"))
    }
}
