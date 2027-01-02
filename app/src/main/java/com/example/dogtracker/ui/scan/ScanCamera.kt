package com.example.dogtracker.ui.scan

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The back camera for photographing pages: a preview plus a full-quality still capture. */
class PageCamera {
    internal val preview: Preview = Preview.Builder().build()
    internal val capture: ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .build()

    var flashOn: Boolean = false
        set(value) {
            field = value
            capture.flashMode = if (value) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        }

    /** Writes a JPEG to [file]. CameraX records the rotation in its EXIF, which the page store applies. */
    suspend fun shoot(file: File, executor: java.util.concurrent.Executor) = suspendCancellableCoroutine { cont ->
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            executor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = cont.resume(Unit)
                override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
            },
        )
    }
}

/**
 * Binds [camera] to the screen's lifecycle while this is composed and shows its preview, cropped
 * to fill the space. [onFailed] is called when there's no usable back camera.
 */
@Composable
fun PageCameraPreview(camera: PageCamera, onFailed: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnFailed by rememberUpdatedState(onFailed)
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }

    LaunchedEffect(camera, lifecycleOwner) {
        camera.preview.setSurfaceProvider { surfaceRequest = it }
        val provider = ProcessCameraProvider.awaitInstance(context)
        try {
            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, camera.preview, camera.capture)
        } catch (e: IllegalArgumentException) {
            // No back camera (some tablets, emulators without one).
            currentOnFailed()
            return@LaunchedEffect
        } catch (e: IllegalStateException) {
            currentOnFailed()
            return@LaunchedEffect
        }
        try {
            awaitCancellation()
        } finally {
            provider.unbind(camera.preview, camera.capture)
        }
    }

    surfaceRequest?.let { request ->
        CameraXViewfinder(surfaceRequest = request, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

internal fun mainExecutor(context: android.content.Context) = ContextCompat.getMainExecutor(context)
