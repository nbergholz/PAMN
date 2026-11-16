package com.ulpgc.tripping.data.remote

import com.google.firebase.Firebase
import com.google.firebase.storage.storage
import kotlinx.coroutines.tasks.await
import java.util.UUID

/** Saves photos where every user of the app can load them. */
fun interface PhotoStore {
    /**
     * Saves the photo picked at [localUri] and returns the URL under which
     * it can be loaded from any device (the copy stored in the cloud).
     */
    suspend fun upload(userId: String, localUri: String): String
}

/**
 * [PhotoStore] backed by Firebase Storage. The local picker URI only
 * lives on this device and dies when the phone restarts, so the photo is
 * compressed by [photoCompressor] first (PLAN.md, section 7.1) before the
 * bytes are uploaded; Firestore only ever stores the returned download
 * URL. Used by the photos of trips.
 */
class FirebasePhotoStore(
    private val photoCompressor: PhotoCompressor = JpegPhotoCompressor()
) : PhotoStore {

    override suspend fun upload(userId: String, localUri: String): String {
        val bytes = photoCompressor.compress(localUri)
        // One folder per uploader, shared by profile and trip photos.
        val target =
            Firebase.storage.reference.child("photos/$userId/${UUID.randomUUID()}.jpg")
        target.putBytes(bytes).await()
        return target.downloadUrl.await().toString()
    }
}
