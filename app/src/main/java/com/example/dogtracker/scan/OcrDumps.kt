package com.example.dogtracker.scan

import android.content.Context
import com.example.dogtracker.parser.passport.PageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Debug builds only: saves what recognition read to the app's external files folder
 * (Android/data/<app>/files/ocr-dumps), where `adb pull` can fetch it to build anonymized
 * parser test fixtures. Release builds never write these.
 */
class OcrDumps(private val context: Context) {
    suspend fun save(pages: List<PageText>) = withContext(Dispatchers.IO) {
        val dir = File(context.getExternalFilesDir(null) ?: return@withContext, "ocr-dumps").apply { mkdirs() }
        val json = JSONArray(
            pages.map { page ->
                JSONObject()
                    .put("width", page.width)
                    .put("height", page.height)
                    .put("barcodes", JSONArray(page.barcodes))
                    .put(
                        "lines",
                        JSONArray(
                            page.lines.map { line ->
                                JSONObject()
                                    .put("text", line.text)
                                    .put("box", JSONArray(listOf(line.box.left, line.box.top, line.box.right, line.box.bottom)))
                            },
                        ),
                    )
            },
        )
        File(dir, "scan-${System.currentTimeMillis()}.json").writeText(json.toString(2))
    }
}
