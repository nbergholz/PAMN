package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.ActivityEntry
import com.ulpgc.tripping.data.model.ActivityType
import com.ulpgc.tripping.data.model.groupActivity
import com.ulpgc.tripping.data.model.shortAge
import com.ulpgc.tripping.data.model.summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the grouping and the texts of the activity list. */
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

        assertEquals("anna liked \"Iceland\"", summaryOf(entry("l1", ActivityType.LIKE, "anna")))
        assertEquals(
            "anna and 1 other liked \"Iceland\"",
            summaryOf(entry("l1", ActivityType.LIKE, "anna"), entry("l2", ActivityType.LIKE, "bob"))
        )
        assertEquals(
            "anna and 2 others liked \"Iceland\"",
            summaryOf(
                entry("l1", ActivityType.LIKE, "anna"),
                entry("l2", ActivityType.LIKE, "bob"),
                entry("l3", ActivityType.LIKE, "carl")
            )
        )
        assertEquals("bob wants to follow you", summaryOf(entry("r1", ActivityType.FOLLOW_REQUEST, "bob")))
        assertEquals("anna posted a new trip \"Iceland\"", summaryOf(entry("t1", ActivityType.NEW_TRIP, "anna")))
        assertEquals(
            "anna added \"Vik\" to \"Iceland\"",
            summaryOf(entry("s1", ActivityType.NEW_STOP, "anna", placeName = "Vik"))
        )
        assertEquals(
            "anna added 2 stops to \"Iceland\"",
            summaryOf(entry("s1", ActivityType.NEW_STOP, "anna"), entry("s2", ActivityType.NEW_STOP, "anna"))
        )
    }

    @Test
    fun `entries stored before names were saved still read well`() {
        val old = ActivityEntry("l1", ActivityType.LIKE, "u_anna", "", "t1", createdAt = 0, read = true)
        assertEquals("Someone liked \"a trip\"", groupActivity(listOf(old)).single().summary())
    }

    @Test
    fun `the age is shown in minutes, hours or days`() {
        val minute = 60_000L
        assertEquals("now", shortAge(0, 30_000))
        assertEquals("5 min", shortAge(0, 5 * minute))
        assertEquals("3 h", shortAge(0, 3 * 60 * minute))
        assertEquals("2 d", shortAge(0, 2 * 24 * 60 * minute))
    }
}
