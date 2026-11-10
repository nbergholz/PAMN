package com.ulpgc.tripping.data.remote

import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.ulpgc.tripping.data.model.AuthError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Sign in, sign up and sign out. Each request returns null on success or
 * the [AuthError] to show. An interface so tests can use a fake instead
 * of Firebase.
 */
interface AuthRepository {
    val isSignedIn: Boolean

    /** [identifier] is either the e-mail or the username. */
    suspend fun signIn(identifier: String, password: String): AuthError?

    suspend fun register(fullName: String, username: String, email: String, password: String): AuthError?

    /** Sends the password reset e-mail of [identifier] (e-mail or username); null on success. */
    suspend fun sendPasswordResetEmail(identifier: String): AuthError?

    fun signOut()
}

/**
 * [AuthRepository] backed by Firebase Auth (credentials and session) and
 * the Firestore `users` collection (profile, one document per user id).
 *
 * The password is only stored by Firebase Auth, never in Firestore.
 */
class FirebaseAuthRepository(
    private val auth: FirebaseAuth = Firebase.auth,
    private val db: FirebaseFirestore = Firebase.firestore
) : AuthRepository {

    private val users get() = db.collection(USERS)

    override val isSignedIn: Boolean get() = auth.currentUser != null

    override suspend fun signIn(identifier: String, password: String): AuthError? = request {
        // Firebase Auth only knows e-mails, so a username is looked up first.
        val email = if ('@' in identifier) identifier else findUser(identifier)?.getString("email")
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
        // Not atomic: two people registering the same username at the same
        // moment could both pass. Fine for now, security rules can enforce it.
        if (findUser(username) != null) return@request AuthError.USERNAME_TAKEN
        val uid = auth.createUserWithEmailAndPassword(email, password).await().user!!.uid
        users.document(uid).set(
            mapOf(
                "realname" to fullName,
                "username" to username,
                "email" to email,
                "is_private" to false,
                "follower_ids" to emptyList<String>(),
                "following_ids" to emptyList<String>(),
                "pending_requests" to emptyList<String>(),
                "created_at" to FieldValue.serverTimestamp()
            )
        ).await()
        null
    }

    override fun signOut() = auth.signOut()

    override suspend fun sendPasswordResetEmail(identifier: String): AuthError? = request {
        // Firebase Auth only knows e-mails, so a username is looked up first.
        val email = if ('@' in identifier) identifier else findUser(identifier)?.getString("email")
        if (email == null) return@request AuthError.WRONG_CREDENTIALS
        auth.sendPasswordResetEmail(email).await()
        null
    }

    // Source.SERVER: offline, the cache would answer "no such user" instead
    // of failing, which would show a wrong message.
    private suspend fun findUser(username: String) =
        users.whereEqualTo("username", username).limit(1)
            .get(Source.SERVER).await()
            .documents.firstOrNull()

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

    private companion object {
        const val USERS = "users"
    }
}
