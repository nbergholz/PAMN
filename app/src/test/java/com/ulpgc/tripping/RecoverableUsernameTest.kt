package com.ulpgc.tripping

import com.ulpgc.tripping.data.remote.recoverableUsername
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Unit tests for [recoverableUsername], the healing of a half-done sign-up. */
class RecoverableUsernameTest {

    @Test
    fun `prefers the username kept as the Auth display name`() {
        assertEquals("ana", recoverableUsername("ana", "ana@example.com"))
    }

    @Test
    fun `falls back to the e-mail when there is no display name`() {
        assertEquals("ana", recoverableUsername(null, "ana@example.com"))
        // Blank display names (e.g. an account created before this change)
        // are ignored instead of producing a document without a username.
        assertEquals("ana", recoverableUsername("   ", "ana@example.com"))
    }

    @Test
    fun `returns null when nothing usable is left`() {
        assertNull(recoverableUsername(null, null))
        assertNull(recoverableUsername(null, ""))
        assertNull(recoverableUsername(null, "@example.com"))
    }
}
