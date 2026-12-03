package com.ulpgc.tripping

import com.ulpgc.tripping.data.remote.recoverableUsername
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for [recoverableUsername], the healing of a half-done sign-up.
 * The function takes the display name only: the e-mail is deliberately not
 * a source of usernames anymore (issue #40, a second claim from the e-mail
 * local part), so no test can ask it for one.
 */
class RecoverableUsernameTest {

    @Test
    fun `keeps the username kept as the Auth display name`() {
        assertEquals("lucia.travels", recoverableUsername("lucia.travels"))
        assertEquals("ana", recoverableUsername("ana"))
    }

    @Test
    fun `blank display names are ignored`() {
        // A blank display name (e.g. an account created before the
        // display name was stored) must not produce a document without a
        // username: the Profile screen keeps its not-found state instead.
        assertNull(recoverableUsername(null))
        assertNull(recoverableUsername(""))
        assertNull(recoverableUsername("   "))
    }
}
