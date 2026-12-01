package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.ActivityEntry
import com.ulpgc.tripping.data.model.ActivitySummary
import com.ulpgc.tripping.data.model.ActivityType
import com.ulpgc.tripping.data.model.AgeUnit
import com.ulpgc.tripping.data.model.ShortAge
import com.ulpgc.tripping.data.model.groupActivity
import com.ulpgc.tripping.data.model.shortAge
import com.ulpgc.tripping.data.model.summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the grouping of the activity list and the parts of its texts. */
class ActivityTest {

    private fun entry(
        id: String,
        type: ActivityType,
        actor: String,
        tripId: String? = "t1",
        placeName: String = "",
        read: Boolean = true
    ) = ActivityEntry(id, type, "u_$actor", actor, tripId, "Iceland", placeName, createdAt = 0, read = read)

    @Test
    fun `likes and stops of the same trip are grouped, other entries stay single`() {
        val groups = groupActivity(
            listOf(
                entry("l1", ActivityType.LIKE, "anna"),
                entry("r1", ActivityType.FOLLOW_REQUEST, "bob", tripId = null),
                entry("l2", ActivityType.LIKE, "bob", read = false),
                entry("l3", ActivityType.LIKE, "carl", tripId = "t2"),
                entry("s1", ActivityType.NEW_STOP, "anna", placeName = "Vik"),
                entry("s2", ActivityType.NEW_STOP, "anna", placeName = "Hofn")
            )
        )

        assertEquals(listOf("l1", "r1", "l3", "s1"), groups.map { it.latest.id })
        assertEquals(listOf("l1", "l2"), groups[0].entries.map { it.id })
        assertTrue(groups[0].unread)
        assertFalse(groups[1].unread)
    }

    @Test
    fun `the summary names the newest actor and counts the others`() {
        fun summaryOf(vararg entries: ActivityEntry) = groupActivity(entries.toList()).single().summary()

        val one = summaryOf(entry("l1", ActivityType.LIKE, "anna"))
        assertEquals(ActivitySummary(ActivityType.LIKE, "anna", 0, "Iceland", "", 1), one)

        val two = summaryOf(entry("l1", ActivityType.LIKE, "anna"), entry("l2", ActivityType.LIKE, "bob"))
        assertEquals("anna", two.firstActor)
        assertEquals(1, two.otherActors)

        val three = summaryOf(
            entry("l1", ActivityType.LIKE, "anna"),
            entry("l2", ActivityType.LIKE, "bob"),
            entry("l3", ActivityType.LIKE, "carl")
        )
        assertEquals(2, three.otherActors)

        // The same person liking twice counts once.
        val same = summaryOf(entry("l1", ActivityType.LIKE, "anna"), entry("l2", ActivityType.LIKE, "anna"))
        assertEquals(0, same.otherActors)

        val stop = summaryOf(entry("s1", ActivityType.NEW_STOP, "anna", placeName = "Vik"))
        assertEquals("Vik", stop.placeName)
        assertEquals(1, stop.stopCount)

        val stops = summaryOf(entry("s1", ActivityType.NEW_STOP, "anna"), entry("s2", ActivityType.NEW_STOP, "anna"))
        assertEquals(2, stops.stopCount)
        assertEquals(0, stops.otherActors)
    }

    @Test
    fun `entries stored before names were saved have empty names, filled in by the screen`() {
        val old = ActivityEntry("l1", ActivityType.LIKE, "u_anna", "", "t1", createdAt = 0, read = true)
        val summary = groupActivity(listOf(old)).single().summary()
        assertEquals("", summary.firstActor)
        assertEquals("", summary.tripName)
    }

    @Test
    fun `the age is shown in minutes, hours or days`() {
        val minute = 60_000L
        assertEquals(ShortAge(0, AgeUnit.NOW), shortAge(0, 30_000))
        assertEquals(ShortAge(5, AgeUnit.MINUTES), shortAge(0, 5 * minute))
        assertEquals(ShortAge(3, AgeUnit.HOURS), shortAge(0, 3 * 60 * minute))
        assertEquals(ShortAge(2, AgeUnit.DAYS), shortAge(0, 2 * 24 * 60 * minute))
    }
}
