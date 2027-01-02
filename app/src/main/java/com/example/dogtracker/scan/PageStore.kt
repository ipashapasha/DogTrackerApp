package com.example.dogtracker.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** A photographed or picked passport page, stored as a normalized JPEG at [path]. */
data class ScanPage(val id: Long, val path: String)

/** Where a new page comes from. */
sealed interface PageSource {
    /** A file the camera wrote (see [PageStore.newShotFile]). */
    data class Shot(val path: String) : PageSource

    /** An image from the system photo picker (a content URI string). */
    data class Picked(val uri: String) : PageSource
}

/** Page files of the current scan; a fake stands in for it in tests. */
interface PageStore {
    /** A fresh file for the camera to write the next shot into. */
    fun newShotFile(): File

    /** Stores [source] upright, at most [PAGE_MAX_SIDE_PX] on its longer side, and removes a camera shot's raw file. */
    suspend fun save(source: PageSource): ScanPage

    suspend fun delete(page: ScanPage)

    /** Removes every page file: after a scan ends, and at app start for one that never ended. */
    suspend fun clear()

    companion object {
        /** Enough for OCR of a passport page; larger only costs memory and time. */
        const val PAGE_MAX_SIDE_PX = 2000
    }
}

/**
 * Keeps pages in the cache directory only: they're never backed up and the system may drop them.
 * Both camera shots and picked photos go through [ImageDecoder], which applies the EXIF rotation,
 * so every stored page is upright with no orientation tag to honor later.
 */
class AndroidPageStore(context: Context) : PageStore {
    private val resolver = context.contentResolver
    private val dir = File(context.cacheDir, "scan")
    private var nextId = System.currentTimeMillis()

    override fun newShotFile(): File {
        dir.mkdirs()
        return File(dir, "shot-${nextId++}.jpg")
    }

    override suspend fun save(source: PageSource): ScanPage = withContext(Dispatchers.IO) {
        val decoded = when (source) {
            is PageSource.Shot -> decode(ImageDecoder.createSource(File(source.path)))
            is PageSource.Picked -> decode(ImageDecoder.createSource(resolver, source.uri.toUri()))
        }
        dir.mkdirs()
        val id = nextId++
        val file = File(dir, "page-$id.jpg")
        try {
            file.outputStream().use { decoded.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        } finally {
            decoded.recycle()
            if (source is PageSource.Shot) File(source.path).delete()
        }
        ScanPage(id, file.path)
    }

    override suspend fun delete(page: ScanPage) {
        withContext(Dispatchers.IO) { File(page.path).delete() }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
    }

    /** Downscales while decoding; a software bitmap, since hardware ones can't be compressed. */
    private fun decode(source: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val longer = max(info.size.width, info.size.height)
        if (longer > PageStore.PAGE_MAX_SIDE_PX) {
            val scale = PageStore.PAGE_MAX_SIDE_PX.toFloat() / longer
            decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }

    private companion object {
        const val JPEG_QUALITY = 90
    }
}
