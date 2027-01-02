package com.example.dogtracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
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

    /**
     * Decoded photos by name and size: Today and the Pet tab show the same avatar, and switching
     * tabs would otherwise decode it again each time. A few avatars fit in far less than the limit.
     */
    private val decoded = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private fun key(name: String, maxSidePx: Int) = "$name@$maxSidePx"

    /** The photo if it's already decoded at this size, for showing it without waiting. */
    fun cached(name: String, maxSidePx: Int): Bitmap? = decoded[key(name, maxSidePx)]

    /** Copies the picked image, at most [MAX_SIDE_PX] on its longer side. Returns the stored file name. */
    override suspend fun import(uri: String): String = withContext(Dispatchers.IO) {
        // Software bitmap: hardware ones can't be compressed.
        val bitmap = decodeScaled(ImageDecoder.createSource(resolver, uri.toUri()), MAX_SIDE_PX, software = true)
        dir.mkdirs()
        val name = newName()
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        name
    }

    /** Stores JPEG bytes as they are (a photo restored from a backup). */
    suspend fun saveBytes(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val name = newName()
        File(dir, name).writeBytes(bytes)
        name
    }

    fun file(name: String): File = File(dir, name)

    /** Decodes a stored photo for display, at most [maxSidePx] on its longer side; null if it's gone. */
    suspend fun load(name: String, maxSidePx: Int): Bitmap? {
        cached(name, maxSidePx)?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = file(name)
            if (!file.exists()) return@withContext null
            runCatching { decodeScaled(ImageDecoder.createSource(file), maxSidePx) }.getOrNull()
                ?.also { decoded.put(key(name, maxSidePx), it) }
        }
    }

    /** A picked image shown before the profile is saved. */
    suspend fun loadUri(uri: Uri, maxSidePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { decodeScaled(ImageDecoder.createSource(resolver, uri), maxSidePx) }.getOrNull()
    }

    private fun newName() = "dog-${System.currentTimeMillis()}.jpg"

    /** Decodes with the longer side at most [maxSidePx], downscaling while decoding rather than after. */
    private fun decodeScaled(source: ImageDecoder.Source, maxSidePx: Int, software: Boolean = false): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longer = max(info.size.width, info.size.height)
            if (longer > maxSidePx) {
                val scale = maxSidePx.toFloat() / longer
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            if (software) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    override suspend fun delete(name: String) {
        decoded.snapshot().keys.filter { it.startsWith("$name@") }.forEach(decoded::remove)
        withContext(Dispatchers.IO) { file(name).delete() }
    }

    private companion object {
        const val MAX_SIDE_PX = 1024
        const val JPEG_QUALITY = 85
        const val CACHE_BYTES = 4 * 1024 * 1024
    }
}
