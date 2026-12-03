package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.AccountDeletionError
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.remote.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In-memory [AuthRepository] for the unit tests: answers with [error] and
 * records the calls. [currentEmail] is the address the fake account can
 * sign in with, so the tests can tell whether a profile edit really
 * reaches Firebase Auth.
 */
class FakeAuthRepository(
    var error: AuthError? = null,
    override var currentEmail: String? = null
) : AuthRepository {

    /**
     * Single source of truth of the session: the property below reads and
     * writes it, so a test that flips [isSignedIn] reaches the collector
     * of [observeSignedIn] exactly like a Firebase auth-state callback.
     */
    private val signedIn = MutableStateFlow(false)

    override var isSignedIn: Boolean
        get() = signedIn.value
        set(value) {
            signedIn.value = value
        }

    override fun observeSignedIn(): Flow<Boolean> = signedIn

    var signInCalls = 0
    var lastRegister: List<String>? = null

    /**
     * Runs inside a successful [register], right after Firebase Auth has
     * signed in and *before* the profile would be written — the exact
     * moment of the race of issue #40, when the auth-state listener fires
     * while register() is still running.
     */
    var duringRegister: (() -> Unit)? = null

    override suspend fun signIn(identifier: String, password: String): AuthError? {
        signInCalls++
        if (error == null) isSignedIn = true
        return error
    }

    override suspend fun register(
        fullName: String,
        username: String,
        email: String,
        password: String
    ): AuthError? {
        lastRegister = listOf(fullName, username, email, password)
        if (error == null) {
            // Firebase Auth signs in as soon as the account exists...
            isSignedIn = true
            duringRegister?.invoke()
        }
        return error
    }

    override fun signOut() {
        isSignedIn = false
    }

    var resetCalls = 0

    override suspend fun sendPasswordResetEmail(identifier: String): AuthError? {
        resetCalls++
        return error
    }

    var passwordError: PasswordChangeError? = null
    var lastPasswordChange: List<String>? = null

    override suspend fun updatePassword(
        currentPassword: String,
        newPassword: String
    ): PasswordChangeError? {
        lastPasswordChange = listOf(currentPassword, newPassword)
        return passwordError
    }

    var emailError: ProfileEditError? = null

    /** Every e-mail the fake was asked to store, in order (new to old). */
    val emailChanges = mutableListOf<Pair<String, String>>()

    override suspend fun updateEmail(newEmail: String, currentPassword: String): ProfileEditError? {
        emailChanges += newEmail to currentPassword
        emailError?.let { return it }
        // A real update replaces the address Auth signs in with.
        currentEmail = newEmail
        return null
    }

    var verifyPasswordError: AccountDeletionError? = null
    var verifiedPasswords = mutableListOf<String>()
    var deleteAccountFails = false
    var accountDeleted = false

    override suspend fun verifyPassword(password: String): AccountDeletionError? {
        verifiedPasswords += password
        return verifyPasswordError
    }

    override suspend fun deleteAccount(): Boolean {
        if (deleteAccountFails) return false
        accountDeleted = true
        // Deleting the Firebase account ends its session.
        isSignedIn = false
        return true
    }
}
