package com.ulpgc.tripping.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Turns a photo picked by the user (a local `content://` URI) into JPEG
 * bytes. Every backend needs the same bytes before it can store them:
 * Firebase Storage uploads them (trip photos) and Firestore keeps them
 * as a blob inside the user document (profile photo, Fase 4: the
 * project does not use Cloud Storage).
 */
fun interface PhotoCompressor {
    /** JPEG bytes of the photo at [localUri], ready to be stored. */
    suspend fun compress(localUri: String): ByteArray
}

/**
 * [PhotoCompressor] of PLAN.md section 7.1: the photo is decoded in two
 * passes so a 12 MP picture never needs 48 MB of memory (first the size
 * without the pixels, then the pixels at 1/2^n), downscaled to at most
 * [MAX_DIMENSION] px on its longest side and re-encoded as JPEG at
 * [JPEG_QUALITY]%, all on a background thread.
 */
class JpegPhotoCompressor : PhotoCompressor {

    override suspend fun compress(localUri: String): ByteArray =
        withContext(Dispatchers.IO) {
            val resolver = FirebaseApp.getInstance().applicationContext.contentResolver
            val uri = Uri.parse(localUri)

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
                out.toByteArray()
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
