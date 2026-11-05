package com.ulpgc.tripping.data.remote

/** Saves profile photos where every user of the app can load them. */
fun interface ProfilePhotoStore {
    /**
     * Saves the photo picked at [localUri] as the profile photo of
     * [userId] and returns the URL under which it can be loaded.
     */
    suspend fun upload(userId: String, localUri: String): String
}

/**
 * Stand-in for the real store until profile photos are saved in
 * Firestore: it keeps the local URI of the picked photo. That URI is only
 * readable on this device and during this session, which is enough while
 * the rest of the app data is mocked as well.
 */
class MockProfilePhotoStore : ProfilePhotoStore {
    override suspend fun upload(userId: String, localUri: String): String = localUri
}
