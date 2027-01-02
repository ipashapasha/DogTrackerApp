package com.example.dogtracker.scan

import android.graphics.BitmapFactory
import com.example.dogtracker.parser.passport.Box
import com.example.dogtracker.parser.passport.PageText
import com.example.dogtracker.parser.passport.TextLine
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Reads a stored page; a fake stands in for it in tests. */
fun interface PageRecognizer {
    suspend fun recognize(page: ScanPage): PageText

    /** Frees what recognition holds between scans; the next [recognize] sets it up again. */
    fun release() {}
}

/**
 * On-device recognition with ML Kit's bundled models: Latin text (printed labels, vaccine
 * stickers, dates) and barcodes (the chip sticker). Nothing is downloaded or sent anywhere;
 * the app has no INTERNET permission (it's removed from ML Kit's manifest, see AndroidManifest.xml).
 */
class MlKitPageRecognizer : PageRecognizer {
    /** The recognizers hold ML Kit's native models (tens of MB), so they only live during a scan. */
    private class Clients {
        val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val barcodes = BarcodeScanning.getClient()

        fun close() {
            text.close()
            barcodes.close()
        }
    }

    private var clients: Clients? = null

    @Synchronized
    private fun clients(): Clients = clients ?: Clients().also { clients = it }

    @Synchronized
    override fun release() {
        clients?.close()
        clients = null
    }

    override suspend fun recognize(page: ScanPage): PageText {
        val (text, barcodes) = clients().let { it.text to it.barcodes }
        val bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(page.path) }
            ?: throw IllegalStateException("Page ${page.id} can't be decoded")
        try {
            // Pages are stored upright, so no rotation here.
            val image = InputImage.fromBitmap(bitmap, 0)
            return coroutineScope {
                val foundText = async { text.process(image).await() }
                val foundBarcodes = async { barcodes.process(image).await() }
                PageText(
                    width = bitmap.width,
                    height = bitmap.height,
                    lines = foundText.await().textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        val box = line.boundingBox ?: return@mapNotNull null
                        TextLine(line.text, Box(box.left, box.top, box.right, box.bottom))
                    },
                    barcodes = foundBarcodes.await().mapNotNull { it.rawValue },
                )
            }
        } finally {
            bitmap.recycle()
        }
    }
}

/** Google's Task as a suspend call (instead of another dependency for it). */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
