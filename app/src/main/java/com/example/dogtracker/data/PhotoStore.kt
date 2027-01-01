package com.example.dogtracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** What the profile needs from photo storage; a fake stands in for it in tests. */
interface PhotoFiles {
    /** Copies a picked image (a content URI string) into the app and returns the stored name. */
    suspend fun import(uri: String): String

    suspend fun delete(name: String)
}

/**
 * The dog's photo lives in the app's own storage as a downscaled JPEG, so it survives the
 * original being deleted from the gallery and needs no storage permission. Files are named
 * by time, so a new photo never reuses a path an image cache might still hold.
 */
class PhotoStore(context: Context) : PhotoFiles {
    private val resolver = context.contentResolver
    private val dir = File(context.filesDir, "photos")

    /** Copies the picked image, at most [MAX_SIDE_PX] on its longer side. Returns the stored file name. */
    override suspend fun import(uri: String): String = withContext(Dispatchers.IO) {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri.toUri())) { decoder, info, _ ->
            val longer = max(info.size.width, info.size.height)
            if (longer > MAX_SIDE_PX) {
                val scale = MAX_SIDE_PX.toFloat() / longer
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        save(bitmap)
    }

    /** Stores an already decoded image (e.g. from a backup). */
    suspend fun save(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val name = "dog-${System.currentTimeMillis()}.jpg"
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        name
    }

    /** Stores JPEG bytes as they are (a photo restored from a backup). */
    suspend fun saveBytes(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val name = "dog-${System.currentTimeMillis()}.jpg"
        File(dir, name).writeBytes(bytes)
        name
    }

    fun file(name: String): File = File(dir, name)

    /** Decodes a stored photo for display, at most [maxSidePx] on its longer side; null if it's gone. */
    suspend fun load(name: String, maxSidePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = file(name)
        if (!file.exists()) return@withContext null
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val longer = max(info.size.width, info.size.height)
                if (longer > maxSidePx) {
                    val scale = maxSidePx.toFloat() / longer
                    decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                }
            }
        }.getOrNull()
    }

    /** A picked image shown before the profile is saved. */
    suspend fun loadUri(uri: Uri, maxSidePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val longer = max(info.size.width, info.size.height)
                if (longer > maxSidePx) {
                    val scale = maxSidePx.toFloat() / longer
                    decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                }
            }
        }.getOrNull()
    }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) { file(name).delete() }
    }

    private companion object {
        const val MAX_SIDE_PX = 1024
        const val JPEG_QUALITY = 85
    }
}
