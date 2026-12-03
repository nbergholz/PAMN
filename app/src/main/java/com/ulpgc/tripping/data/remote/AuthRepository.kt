package com.ulpgc.tripping.data.remote

import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.ulpgc.tripping.data.model.AccountDeletionError
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.ProfileEditError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await

/**
 * Sign in, sign up and sign out. Each request returns null on success or
 * the [AuthError] to show. An interface so tests can use a fake instead
 * of Firebase.
 */
interface AuthRepository {
    /**
     * Snapshot of the session at this moment; prefer [observeSignedIn]
     * to follow it, because Firebase restores a persisted session
     * asynchronously after process start.
     */
    val isSignedIn: Boolean

    /**
     * The current session state, emitted right away and again on every
     * change: a session restored a moment after startup, a
     * sign-in, a sign-out or a session revoked from another device.
     * Listening keeps the UI in step with Firebase Auth instead of
     * deciding the login state once at construction.
     */
    fun observeSignedIn(): Flow<Boolean>

    /** E-mail the signed-in account can sign in with; null without a session. */
    val currentEmail: String?

    /** [identifier] is either the e-mail or the username. */
    suspend fun signIn(identifier: String, password: String): AuthError?

    suspend fun register(fullName: String, username: String, email: String, password: String): AuthError?

    /** Sends the password reset e-mail of [identifier] (e-mail or username); null on success. */
    suspend fun sendPasswordResetEmail(identifier: String): AuthError?

    /**
     * Changes the password of the signed-in account. Firebase Auth only
     * allows it after re-authenticating with [currentPassword], so a
     * wrong current password is reported as
     * [PasswordChangeError.WRONG_CURRENT]. Null on success or the error
     * to show in Settings.
     */
    suspend fun updatePassword(currentPassword: String, newPassword: String): PasswordChangeError?

    /**
     * Changes the e-mail of the signed-in account: the same
     * re-authentication with [currentPassword] as the password change
     * (Firebase requires it for sensitive changes), then `updateEmail`.
     * Only after this succeeds the username claim in Firestore gets the
     * new address, so login, username login and the password reset e-mail
     * never disagree. Null on success or the error to show.
     */
    suspend fun updateEmail(newEmail: String, currentPassword: String): ProfileEditError?

    /**
     * Checks [password] by re-authenticating the signed-in account. Firebase
     * only deletes an account that signed in recently, so this runs right
     * before the deletion and doubles as its confirmation. Null when correct.
     */
    suspend fun verifyPassword(password: String): AccountDeletionError?

    /**
     * Deletes the signed-in Firebase Auth account; the session ends with it.
     * Call [verifyPassword] first. False when Firebase refused.
     */
    suspend fun deleteAccount(): Boolean

    fun signOut()
}

/**
 * [AuthRepository] backed by Firebase Auth (credentials and session) and
 * the Firestore `users` collection (profile, one document per user id).
 * Usernames are claimed atomically in the `usernames` collection (see
 * docs/data-model.md).
 *
 * The password is only stored by Firebase Auth, never in Firestore.
 *
 * Firebase is touched lazily, so the unit tests can construct this class
 * without a `FirebaseApp` as long as they never call it (they use fakes).
 */
class FirebaseAuthRepository(
    authInstance: FirebaseAuth? = null,
    dbInstance: FirebaseFirestore? = null
) : AuthRepository {

    private val auth: FirebaseAuth by lazy { authInstance ?: Firebase.auth }

    private val db: FirebaseFirestore by lazy { dbInstance ?: Firebase.firestore }

    private val users get() = db.collection(USERS)

    private val usernames get() = db.collection(USERNAMES)

    override val isSignedIn: Boolean get() = auth.currentUser != null

    override val currentEmail: String? get() = auth.currentUser?.email

    /**
     * Firebase Auth calls back on every session change. The
     * state is sent once before the listener is registered as well, so a
     * session restored between the first read and the registration is
     * never missed; both run on the main thread without suspending in
     * between, so nothing can slip through that window. Repeated equal
     * states are dropped, and the listener is removed when the collector
     * goes away.
     */
    override fun observeSignedIn(): Flow<Boolean> = callbackFlow {
        trySend(auth.currentUser != null)
        val listener = FirebaseAuth.AuthStateListener { firebase ->
            trySend(firebase.currentUser != null)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override suspend fun signIn(identifier: String, password: String): AuthError? = request {
        // Firebase Auth only knows e-mails, so a username is looked up first.
        val email = if ('@' in identifier) identifier else emailOfUsername(identifier)
        if (email == null) return@request AuthError.WRONG_CREDENTIALS
        auth.signInWithEmailAndPassword(email, password).await()
        null
    }

    override suspend fun register(
        fullName: String,
        username: String,
        email: String,
        password: String
    ): AuthError? = request {
        // Cheap pre-check: refuse the common case before an account exists.
        // The race itself is settled by the transaction below, not here.
        if (claimOf(username).exists()) return@request AuthError.USERNAME_TAKEN

        val account = auth.createUserWithEmailAndPassword(email, password).await().user!!

        // Keep the username in the Auth profile: if the app dies before the
        // profile document is written, the next load rebuilds the missing
        // document from here (see FirebaseAppDataRepository.healMissingProfile).
        try {
            account.updateProfile(
                UserProfileChangeRequest.Builder().setDisplayName(username).build()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Recovery aid only: never blocks the registration itself.
        }

        val nameTaken = try {
            // Claim usernames/{username} and write users/{uid} in ONE
            // transaction (docs/plan.md): two registrations of the same name
            // both write the claim document, so Firestore serializes them
            // and the loser re-runs the block against the winner's claim.
            db.runTransaction<Boolean> { txn ->
                // A rename releases the old claim (AppDataRepository.updateAccount),
                // so an existing claim always belongs to a current name. A claim
                // already held by THIS account is the repair of a sign-up that got
                // interrupted before this transaction (loadSessionUser →
                // healMissingProfile): not a conflict, just rewrite both documents.
                val owner = txn.get(usernames.document(username)).getString("uid")
                if (owner != null && owner != account.uid) {
                    true
                } else {
                    // The claim carries the e-mail for the login by
                    // username; the public profile does not.
                    txn.set(
                        usernames.document(username),
                        mapOf("uid" to account.uid, "email" to email)
                    )
                    txn.set(users.document(account.uid), profileOf(fullName, username))
                    false
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The profile never reached Firestore: undo the half-made
            // account, otherwise every retry would fail with "e-mail
            // already registered". Best effort; if this also fails, the
            // next load heals the missing document instead.
            runCatching { account.delete().await() }
            throw e
        }

        if (nameTaken) {
            // Lost the race for this name: remove this account so the
            // e-mail stays usable with another username.
            account.delete().await()
            return@request AuthError.USERNAME_TAKEN
        }
        null
    }

    override fun signOut() = auth.signOut()

    override suspend fun sendPasswordResetEmail(identifier: String): AuthError? = request {
        // Firebase Auth only knows e-mails, so a username is looked up first.
        val email = if ('@' in identifier) identifier else emailOfUsername(identifier)
        if (email == null) return@request AuthError.WRONG_CREDENTIALS
        auth.sendPasswordResetEmail(email).await()
        null
    }

    override suspend fun updatePassword(
        currentPassword: String,
        newPassword: String
    ): PasswordChangeError? {
        val account = auth.currentUser ?: return PasswordChangeError.FAILED
        val email = account.email ?: return PasswordChangeError.FAILED
        return try {
            // Security rule of Firebase Auth: proving the current
            // password again (reauthenticate) before the new one is
            // accepted (updatePassword). The password really changes in
            // Firebase; nothing is kept in memory by the app.
            val credential = EmailAuthProvider.getCredential(email, currentPassword)
            account.reauthenticate(credential).await()
            account.updatePassword(newPassword).await()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            when (e) {
                // Wrong current password during the re-authentication.
                is FirebaseAuthInvalidCredentialsException -> PasswordChangeError.WRONG_CURRENT
                // Firebase also enforces a minimum length of 6 characters.
                is FirebaseAuthWeakPasswordException -> PasswordChangeError.TOO_SHORT
                else -> PasswordChangeError.FAILED
            }
        }
    }

    override suspend fun verifyPassword(password: String): AccountDeletionError? {
        val account = auth.currentUser ?: return AccountDeletionError.FAILED
        val email = account.email ?: return AccountDeletionError.FAILED
        return try {
            account.reauthenticate(EmailAuthProvider.getCredential(email, password)).await()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            AccountDeletionError.WRONG_PASSWORD
        } catch (e: Exception) {
            AccountDeletionError.FAILED
        }
    }

    override suspend fun deleteAccount(): Boolean {
        val account = auth.currentUser ?: return false
        return try {
            account.delete().await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    // updateEmail is deprecated in favour of verifyBeforeUpdateEmail,
    // which only changes the address after the user clicks a link in the
    // new mailbox. That would leave Firebase Auth and the username claim
    // in Firestore disagreeing (and username login broken) until the link is
    // clicked, so this app applies the change in one step instead.
    @Suppress("DEPRECATION")
    override suspend fun updateEmail(
        newEmail: String,
        currentPassword: String
    ): ProfileEditError? {
        val account = auth.currentUser ?: return ProfileEditError.SAVE_FAILED
        // The credential always names the address the account has right
        // now: a rollback (see AppViewModel.updateProfile) re-authenticates
        // against the new address with the same, unchanged password.
        val currentEmail = account.email ?: return ProfileEditError.SAVE_FAILED
        if (newEmail == currentEmail) return null
        return try {
            // Same flow as the password change: prove the current password
            // again (Firebase requires it for sensitive changes) and only
            // then replace the address Auth signs in with.
            val credential = EmailAuthProvider.getCredential(currentEmail, currentPassword)
            account.reauthenticate(credential).await()
            account.updateEmail(newEmail).await()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            when (e) {
                // Wrong current password during the re-authentication.
                is FirebaseAuthInvalidCredentialsException -> ProfileEditError.WRONG_PASSWORD
                // Another Auth account already uses this address.
                is FirebaseAuthUserCollisionException -> ProfileEditError.EMAIL_TAKEN
                else -> ProfileEditError.SAVE_FAILED
            }
        }
    }

    // The claim usernames/{username} is the only document readable without
    // a session (one name at a time, never as a list). Source.SERVER:
    // offline, the cache would answer "no such user" instead of failing,
    // which would show a wrong message.
    private suspend fun claimOf(username: String) =
        usernames.document(username).get(Source.SERVER).await()

    private suspend fun emailOfUsername(username: String): String? =
        claimOf(username).getString("email")?.takeIf { it.isNotBlank() }

    /** Runs a Firebase request and turns its exceptions into an [AuthError]. */
    private suspend fun request(block: suspend () -> AuthError?): AuthError? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        when (e) {
            is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException ->
                AuthError.WRONG_CREDENTIALS
            is FirebaseAuthUserCollisionException -> AuthError.EMAIL_TAKEN
            is FirebaseNetworkException -> AuthError.NETWORK
            is FirebaseFirestoreException ->
                if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) AuthError.NETWORK
                else AuthError.UNKNOWN
            else -> AuthError.UNKNOWN
        }
    }

    /** Fields of a brand-new profile document (see docs/data-model.md). */
    private fun profileOf(fullName: String, username: String): Map<String, Any?> =
        mapOf(
            "realname" to fullName,
            "username" to username,
            "is_private" to false,
            "follower_ids" to emptyList<String>(),
            "following_ids" to emptyList<String>(),
            "pending_requests" to emptyList<String>(),
            "created_at" to FieldValue.serverTimestamp()
        )

    private companion object {
        const val USERS = "users"
        const val USERNAMES = "usernames"
    }
}
