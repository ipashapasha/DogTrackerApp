package com.example.dogtracker.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AndroidPageStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = AndroidPageStore(context)

    @After
    fun tearDown() = runBlocking { store.clear() }

    private fun writeJpeg(file: File, width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bitmap.recycle()
    }

    private fun size(path: String): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        return options.outWidth to options.outHeight
    }

    @Test
    fun aLargeShotIsDownscaledAndItsRawFileRemoved() = runBlocking {
        val shot = store.newShotFile()
        writeJpeg(shot, 3000, 4000)

        val page = store.save(PageSource.Shot(shot.path))

        assertEquals(1500 to 2000, size(page.path))
        assertFalse(shot.exists())
    }

    @Test
    fun aPickedPhotoIsStoredAndASmallOneKeepsItsSize() = runBlocking<Unit> {
        val picked = File(context.cacheDir, "picked.jpg")
        writeJpeg(picked, 800, 1100)

        val page = store.save(PageSource.Picked(Uri.fromFile(picked).toString()))

        assertEquals(800 to 1100, size(page.path))
        // The original belongs to the gallery and stays.
        assertTrue(picked.exists())
        picked.delete()
    }

    @Test
    fun clearRemovesEveryPage() = runBlocking {
        val shot = store.newShotFile()
        writeJpeg(shot, 400, 600)
        val page = store.save(PageSource.Shot(shot.path))
        store.delete(page)
        assertFalse(File(page.path).exists())

        val other = store.newShotFile().also { writeJpeg(it, 400, 600) }
        val kept = store.save(PageSource.Shot(other.path))
        store.clear()

        assertFalse(File(kept.path).exists())
        assertFalse(File(context.cacheDir, "scan").exists())
    }
}
