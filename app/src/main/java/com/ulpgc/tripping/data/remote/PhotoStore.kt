package com.ulpgc.tripping.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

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
 * decoded, downscaled to at most [MAX_DIMENSION] px on its longest side
 * and re-encoded as JPEG at [JPEG_QUALITY]% (PLAN.md, section 7.1) on a
 * background thread before the bytes are uploaded. Firestore only ever
 * stores the returned download URL.
 */
class FirebasePhotoStore : PhotoStore {

    override suspend fun upload(userId: String, localUri: String): String =
        withContext(Dispatchers.IO) {
            val bytes = compressed(Uri.parse(localUri))
            // One folder per uploader, shared by profile and trip photos.
            val target =
                Firebase.storage.reference.child("photos/$userId/${UUID.randomUUID()}.jpg")
            target.putBytes(bytes).await()
            target.downloadUrl.await().toString()
        }

    /** Reads [uri] and returns its JPEG bytes at the size and quality of the PLAN. */
    private fun compressed(uri: Uri): ByteArray {
        val resolver = FirebaseApp.getInstance().applicationContext.contentResolver

        // First pass: the size, without decoding the pixels. The bounds
        // decode always returns null (inJustDecodeBounds), so only the
        // stream itself is checked here, not the decode result.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val first = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        first.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Not an image: $uri")

        // Second pass: decode at 1/2^n so a 12 MP photo never needs 48 MB
        // of memory; the result stays below 2 * MAX_DIMENSION.
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= MAX_DIMENSION) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val second = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        val bitmap = second.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Cannot decode $uri")

        // Exact downscale to the limit, then JPEG at 80%.
        val scale = MAX_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt(),
                (bitmap.height * scale).roundToInt(),
                true
            )
        } else {
            bitmap
        }
        try {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            return out.toByteArray()
        } finally {
            if (scaled !== bitmap) bitmap.recycle()
            scaled.recycle()
        }
    }

    private companion object {
        /** Longest side allowed by the compression plan (PLAN.md). */
        const val MAX_DIMENSION = 1080

        /** JPEG quality of the compressed copy (PLAN.md). */
        const val JPEG_QUALITY = 80
    }
}
