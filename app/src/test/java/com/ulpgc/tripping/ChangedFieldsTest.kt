package com.ulpgc.tripping

import com.ulpgc.tripping.data.remote.changedFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The security rules check which fields a write changes, so updates must
 * only send the fields whose value really changed.
 */
class ChangedFieldsTest {

    private val before = mapOf(
        "username" to "anna",
        "avatar_url" to null,
        "follower_ids" to listOf("bob"),
        "is_private" to false
    )

    @Test
    fun `nothing changed gives an empty map`() {
        assertTrue(changedFields(before, before.toMap()).isEmpty())
    }

    @Test
    fun `only the changed field is returned`() {
        val after = before + ("follower_ids" to listOf("bob", "carla"))

        assertEquals(mapOf("follower_ids" to listOf("bob", "carla")), changedFields(before, after))
    }

    @Test
    fun `a null value that stays null is not written`() {
        // A profile without avatar_url maps to null on both sides, so a like
        // or a follow never adds the field to somebody else's document.
        val after = before + ("is_private" to true)

        assertEquals(mapOf("is_private" to true), changedFields(before, after))
    }

    @Test
    fun `a value changed to null and a new key are both returned`() {
        val start = mapOf("avatar_url" to "https://example.com/a.jpg")
        val after = mapOf("avatar_url" to null, "realname" to "Anna")

        assertEquals(mapOf("avatar_url" to null, "realname" to "Anna"), changedFields(start, after))
    }
}
