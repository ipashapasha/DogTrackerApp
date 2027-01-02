package com.example.dogtracker.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MlKitPageRecognizerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Interleaved 2 of 5: simple enough to draw here, and chip stickers use barcodes like it. */
    private fun drawItf(canvas: Canvas, digits: String, left: Float, top: Float, height: Float) {
        val patterns = listOf("nnwwn", "wnnnw", "nwnnw", "wwnnn", "nnwnw", "wnwnn", "nwwnn", "nnnww", "wnnwn", "nwnwn")
        val narrow = 4f
        val wide = 12f
        val paint = Paint().apply { color = Color.BLACK }
        var x = left
        fun element(width: Float, bar: Boolean) {
            if (bar) canvas.drawRect(x, top, x + width, top + height, paint)
            x += width
        }
        repeat(2) { element(narrow, bar = true); element(narrow, bar = false) }
        digits.chunked(2).forEach { pair ->
            val bars = patterns[pair[0].digitToInt()]
            val spaces = patterns[pair[1].digitToInt()]
            for (i in 0 until 5) {
                element(if (bars[i] == 'w') wide else narrow, bar = true)
                element(if (spaces[i] == 'w') wide else narrow, bar = false)
            }
        }
        element(wide, bar = true)
        element(narrow, bar = false)
        element(narrow, bar = true)
    }

    private fun page(): ScanPage {
        val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 64f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("VACCINATION AGAINST RABIES", 80f, 200f, paint)
        canvas.drawText("NOBIVAC RABIES", 80f, 360f, paint)
        canvas.drawText("12.03.2026", 80f, 480f, paint)
        drawItf(canvas, "64309810001234", left = 120f, top = 700f, height = 240f)
        val file = File(context.cacheDir, "recognizer-test.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        return ScanPage(1, file.path)
    }

    @Test
    fun readsPrintedTextAndTheBarcodeWithTheirPlaces() = runBlocking {
        val page = page()
        val text = MlKitPageRecognizer().recognize(page)
        File(page.path).delete()

        assertEquals(1200 to 1600, text.width to text.height)
        val lines = text.lines.map { it.text }
        assertTrue("$lines", lines.any { "NOBIVAC" in it })
        assertTrue("$lines", lines.any { "12.03.2026" in it })
        // The title is above the drug name.
        val title = text.lines.first { "RABIES" in it.text && "VACCINATION" in it.text }
        val drug = text.lines.first { "NOBIVAC" in it.text }
        assertTrue(title.box.bottom <= drug.box.top)
        assertEquals(listOf("64309810001234"), text.barcodes)
    }

    @Test
    fun theAppCannotUseTheNetwork() {
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions.orEmpty().toList()
        assertTrue("$permissions", android.Manifest.permission.INTERNET !in permissions)
    }

    @Test
    fun recognizesAgainAfterBeingReleased() = runBlocking {
        val page = page()
        val recognizer = MlKitPageRecognizer()
        val first = recognizer.recognize(page)
        // A scan closed: the models are freed, and the next scan sets them up again.
        recognizer.release()
        val second = recognizer.recognize(page)
        File(page.path).delete()

        assertEquals(first.lines.map { it.text }, second.lines.map { it.text })
        assertEquals(listOf("64309810001234"), second.barcodes)
    }
}
