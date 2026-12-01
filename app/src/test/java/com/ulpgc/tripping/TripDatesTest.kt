package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.ui.screens.todayLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Guards the date and time rules of trips and stops:
 *
 * - the hour of a trip is rendered in UTC, so it never depends on the
 *   timezone of the phone that opens the feed, and a trip without a
 *   creation date shows no hour at all instead of a bogus "00:00" /
 *   "01:00" from the epoch;
 * - the default date of a new stop is the local day of the user, so
 *   around midnight or in UTC-x zones it can never be "yesterday" or
 *   "tomorrow" because of a UTC calculation.
 *
 * The tests flip the default timezone of the JVM on purpose and put it
 * back in a `finally`, because that is exactly what must not matter.
 */
class TripDatesTest {

    /** 12/03/2026 at [hour]:[minute] UTC, independent of the device. */
    private fun utc(hour: Int, minute: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 12, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun trip(createdAt: Long) = Trip(
        id = "t_test",
        name = "Test trip",
        places = emptyList(),
        authorId = "u_daniela",
        createdAt = createdAt
    )

    @Test
    fun `timeLabel shows the same hour on every device`() {
        val trip = trip(utc(13, 37))
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati")) // UTC+14
            val east = trip.timeLabel
            TimeZone.setDefault(TimeZone.getTimeZone("America/Anchorage")) // UTC-9
            val west = trip.timeLabel

            assertEquals("13:37", east)
            assertEquals(east, west)
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `timeLabel is empty when the creation date is missing`() {
        // Old documents arrive with createdAt = 0 (the epoch): rendered
        // in the timezone of the phone they used to paint "00:00" or
        // "01:00" for a trip that has no recorded creation date.
        assertEquals("", trip(createdAt = 0L).timeLabel)
    }

    @Test
    fun `todayLabel is the local day of the device, not the UTC day`() {
        // 23:30 UTC on the 12th is already the 13th in Madrid...
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"))
            assertEquals("13/03/2026", todayLabel(Date(utc(23, 30))))

            // ...and still the 12th in New York (UTC-4 / UTC-5).
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertEquals("12/03/2026", todayLabel(Date(utc(23, 30))))
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
