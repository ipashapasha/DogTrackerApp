package com.example.dogtracker.scan

import android.graphics.BitmapFactory
import com.example.dogtracker.parser.passport.PassportDraft
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/** Whether the on-device model can read handwriting on this phone. */
enum class AiStatus { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

sealed interface AiDownload {
    /** [fraction] is null while the size isn't known yet. */
    data class Progress(val fraction: Float?) : AiDownload
    data object Done : AiDownload
    data object Failed : AiDownload
}

/** Reads a page's handwriting and Cyrillic with an on-device model; a fake stands in for it in tests. */
interface HandwritingReader {
    suspend fun status(): AiStatus

    /** Asks the system to download the model; only on the user's request. */
    fun download(): Flow<AiDownload>

    /** What the model read on [page] (its index [index]); null when it couldn't. */
    suspend fun read(page: ScanPage, index: Int, today: LocalDate): PassportDraft?

    /** Lets go of the model between scans; the next call connects again. */
    fun release() {}
}

/**
 * Gemini Nano through ML Kit's Prompt API. The model runs in the system's AICore service on the
 * phone: the page never leaves it, and the app still has no network access. On phones without
 * AICore every call reports the model as unavailable and the scan uses text recognition alone.
 */
class GeminiNanoReader : HandwritingReader {
    private var client: GenerativeModel? = null

    /** The client keeps a connection to AICore, so it only lives during a scan. */
    private val model: GenerativeModel
        @Synchronized get() = client ?: Generation.getClient().also { client = it }

    @Synchronized
    override fun release() {
        client?.close()
        client = null
    }

    override suspend fun status(): AiStatus = try {
        when (model.checkStatus()) {
            FeatureStatus.AVAILABLE -> AiStatus.AVAILABLE
            FeatureStatus.DOWNLOADABLE -> AiStatus.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> AiStatus.DOWNLOADING
            else -> AiStatus.UNAVAILABLE
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // No AICore, an old system image, or the service refused: treat as not there.
        AiStatus.UNAVAILABLE
    }

    override fun download(): Flow<AiDownload> = flow {
        var total: Long? = null
        emitAll(
            model.download().map { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        total = status.bytesToDownload.takeIf { it > 0 }
                        AiDownload.Progress(0f)
                    }
                    is DownloadStatus.DownloadProgress -> AiDownload.Progress(total?.let { status.totalBytesDownloaded.toFloat() / it })
                    is DownloadStatus.DownloadCompleted -> AiDownload.Done
                    is DownloadStatus.DownloadFailed -> AiDownload.Failed
                    else -> AiDownload.Progress(null)
                }
            },
        )
    }.catch { e -> if (e is CancellationException) throw e else emit(AiDownload.Failed) }

    override suspend fun read(page: ScanPage, index: Int, today: LocalDate): PassportDraft? {
        val bitmap = withContext(Dispatchers.IO) {
            // About 1000 px is plenty for the model and keeps it fast.
            val options = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(page.path, options)
        } ?: return null
        return try {
            val response = model.generateContent(
                generateContentRequest(ImagePart(bitmap), TextPart(AiPassportJson.PROMPT)) {
                    // Reading, not writing: no creativity.
                    temperature = 0f
                    maxOutputTokens = MAX_OUTPUT_TOKENS
                },
            )
            response.candidates.firstOrNull()?.text?.let { AiPassportJson.parse(it, index, today) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Images unsupported on this device's model, busy, or over quota: fall back to OCR.
            null
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val MAX_OUTPUT_TOKENS = 1024
    }
}
