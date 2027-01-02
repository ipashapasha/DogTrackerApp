package com.example.dogtracker.ui.scan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dogtracker.R
import com.example.dogtracker.data.db.BuiltInProcedure
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.parser.passport.PassportDraft
import com.example.dogtracker.scan.ScanPage
import com.example.dogtracker.ui.components.builtInProcedureName
import com.example.dogtracker.ui.components.rememberShortDateFormatter
import com.example.dogtracker.ui.components.toLang
import com.example.dogtracker.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** Passport pages are portrait, about A6 (105 × 148 mm). */
private const val PAGE_ASPECT = 105f / 148f

private val ShutterSize = 72.dp
private val ThumbnailHeight = 72.dp

private fun hasCameraPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun Activity?.canAskForCamera() =
    this != null && ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)

/**
 * The full-screen scan: a camera with a page frame, the pages taken so far, and "Распознать".
 * Shown over the tabs or onboarding while a scan is open (see [ScanViewModel]).
 */
@Composable
fun ScanScreen(viewModel: ScanViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var cameraGranted by remember { mutableStateOf(hasCameraPermission(context)) }
    var confirmingExit by rememberSaveable { mutableStateOf(false) }
    val camera = remember { PageCamera() }
    var flashOn by rememberSaveable { mutableStateOf(false) }

    // Back from system settings with the permission changed.
    LifecycleResumeEffect(Unit) {
        cameraGranted = hasCameraPermission(context)
        onPauseOrDispose { }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        viewModel.onCameraPermissionAsked()
    }
    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ScanViewModel.MAX_PAGES),
    ) { uris -> viewModel.onPicked(uris.map(Uri::toString)) }

    fun close() {
        if (state.pages.isEmpty()) viewModel.close() else confirmingExit = true
    }
    BackHandler {
        when {
            state.phase is ScanPhase.Recognizing -> viewModel.cancelRecognition()
            state.phase is ScanPhase.Recognized -> viewModel.backToPages()
            state.retaking != null -> viewModel.cancelRetake()
            else -> close()
        }
    }
    DarkStatusBarIcons()

    ScanContent(
        state = state,
        camera = when {
            cameraGranted -> CameraAccess.Granted
            state.cameraPermissionAsked && !activity.canAskForCamera() -> CameraAccess.Blocked
            else -> CameraAccess.NotAsked
        },
        flashOn = flashOn,
        preview = { PageCameraPreview(camera, onFailed = viewModel::onCameraFailed, modifier = Modifier.fillMaxSize()) },
        actions = ScanActions(
            onClose = ::close,
            onShoot = {
                if (!state.saving) {
                    scope.launch {
                        val file = viewModel.newShotFile()
                        runCatching { camera.shoot(file, mainExecutor(context)) }
                            .onSuccess { viewModel.onShot(file.path) }
                            .onFailure { viewModel.onCameraFailed() }
                    }
                }
            },
            onFlash = {
                flashOn = !flashOn
                camera.flashOn = flashOn
            },
            onGallery = { pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onAllowCamera = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
                )
            },
            onRetake = viewModel::retake,
            onCancelRetake = viewModel::cancelRetake,
            onDelete = viewModel::delete,
            onRecognize = { viewModel.recognize(locale.toLang()) },
            onCancelRecognition = viewModel::cancelRecognition,
            onBackToPages = viewModel::backToPages,
            onMessageShown = viewModel::messageShown,
        ),
        modifier = modifier,
    )

    if (confirmingExit) {
        AlertDialog(
            onDismissRequest = { confirmingExit = false },
            title = { Text(stringResource(R.string.scan_exit_title)) },
            text = { Text(stringResource(R.string.scan_exit_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingExit = false
                    viewModel.close()
                }) { Text(stringResource(R.string.scan_exit_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmingExit = false }) { Text(stringResource(R.string.scan_exit_continue)) } },
        )
    }
}

/** Light status bar icons over the black camera screen, whatever the theme; restored on close. */
@Composable
private fun DarkStatusBarIcons() {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, view) {
        val controller = WindowCompat.getInsetsController(window, view)
        val wasLight = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = wasLight }
    }
}

enum class CameraAccess { Granted, NotAsked, Blocked }

class ScanActions(
    val onClose: () -> Unit = {},
    val onShoot: () -> Unit = {},
    val onFlash: () -> Unit = {},
    val onGallery: () -> Unit = {},
    val onAllowCamera: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onRetake: (index: Int) -> Unit = {},
    val onCancelRetake: () -> Unit = {},
    val onDelete: (index: Int) -> Unit = {},
    val onRecognize: () -> Unit = {},
    val onCancelRecognition: () -> Unit = {},
    val onBackToPages: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
)

/** The camera UI is dark in both themes, like the system camera. */
private val CameraBackground = Color.Black
private val OnCamera = Color.White
private val OnCameraDim = Color.White.copy(alpha = 0.75f)

@Composable
fun ScanContent(
    state: ScanUiState,
    camera: CameraAccess,
    flashOn: Boolean,
    preview: @Composable () -> Unit,
    actions: ScanActions,
    modifier: Modifier = Modifier,
) {
    var openPage by rememberSaveable { mutableStateOf<Int?>(null) }

    (state.phase as? ScanPhase.Recognized)?.let { recognized ->
        RecognizedText(recognized, actions.onBackToPages, modifier)
        return
    }

    Box(
        modifier
            .fillMaxSize()
            .background(CameraBackground),
    ) {
        if (camera == CameraAccess.Granted) {
            preview()
            PageFrame()
        }

        Column(Modifier.fillMaxSize()) {
            TopBar(camera == CameraAccess.Granted, flashOn, actions)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when (camera) {
                    CameraAccess.Granted -> Hint(state)
                    else -> CameraPermission(blocked = camera == CameraAccess.Blocked, actions)
                }
            }
            BottomBar(state, camera == CameraAccess.Granted, actions, onOpenPage = { openPage = it })
        }

        (state.phase as? ScanPhase.Recognizing)?.let { RecognizingOverlay(it, actions.onCancelRecognition) }

        state.message?.let { message ->
            MessageBanner(message, actions.onMessageShown, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp))
        }
    }

    openPage?.let { index ->
        val page = state.pages.getOrNull(index)
        if (page == null) {
            openPage = null
        } else {
            PageDialog(
                index = index,
                page = page,
                onRetake = { openPage = null; actions.onRetake(index) },
                onDelete = { openPage = null; actions.onDelete(index) },
                onDismiss = { openPage = null },
            )
        }
    }
}

/** Dims the preview outside a page-shaped frame in the middle. */
@Composable
private fun PageFrame() {
    Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        val frameWidth = minOf(size.width * 0.84f, size.height * 0.62f * PAGE_ASPECT)
        val frameHeight = frameWidth / PAGE_ASPECT
        val topLeft = Offset((size.width - frameWidth) / 2, (size.height - frameHeight) / 2 - size.height * 0.04f)
        val corner = CornerRadius(16.dp.toPx())
        drawRect(Color.Black.copy(alpha = 0.45f))
        drawRoundRect(Color.Transparent, topLeft, Size(frameWidth, frameHeight), corner, blendMode = BlendMode.Clear)
        drawRoundRect(OnCamera, topLeft, Size(frameWidth, frameHeight), corner, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
private fun TopBar(cameraOn: Boolean, flashOn: Boolean, actions: ScanActions) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = Dimens.space8, vertical = Dimens.space4),
    ) {
        IconButton(onClick = actions.onClose) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.scan_close), tint = OnCamera)
        }
        Spacer(Modifier.weight(1f))
        if (cameraOn) {
            IconButton(onClick = actions.onFlash) {
                Icon(
                    painter = painterResource(if (flashOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off),
                    contentDescription = stringResource(if (flashOn) R.string.scan_flash_on else R.string.scan_flash_off),
                    tint = OnCamera,
                )
            }
        }
    }
}

@Composable
private fun Hint(state: ScanUiState) {
    val text = state.retaking?.let { stringResource(R.string.scan_retake_hint, it + 1) } ?: stringResource(R.string.scan_hint)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = OnCamera,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = Dimens.screenEdge)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(horizontal = Dimens.space12, vertical = Dimens.space8),
        )
    }
}

@Composable
private fun CameraPermission(blocked: Boolean, actions: ScanActions) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = Dimens.screenEdge),
    ) {
        Icon(painterResource(R.drawable.ic_scan), contentDescription = null, tint = OnCamera, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(Dimens.space16))
        Text(stringResource(R.string.scan_camera_title), style = MaterialTheme.typography.titleLarge, color = OnCamera)
        Spacer(Modifier.height(Dimens.space8))
        Text(
            text = stringResource(if (blocked) R.string.scan_camera_blocked else R.string.scan_camera_body),
            style = MaterialTheme.typography.bodyLarge,
            color = OnCameraDim,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Dimens.space24))
        Button(
            onClick = if (blocked) actions.onOpenSettings else actions.onAllowCamera,
            modifier = Modifier.heightIn(min = Dimens.minTouchTarget),
        ) { Text(stringResource(if (blocked) R.string.scan_camera_settings else R.string.scan_camera_allow)) }
    }
}

@Composable
private fun BottomBar(state: ScanUiState, cameraOn: Boolean, actions: ScanActions, onOpenPage: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.6f))
            .navigationBarsPadding()
            .padding(vertical = Dimens.space12),
    ) {
        if (state.pages.isNotEmpty()) {
            val listState = rememberLazyListState()
            // Keep the newest page in view.
            LaunchedEffect(state.pages.size) { listState.animateScrollToItem(state.pages.lastIndex) }
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(Dimens.space8),
                contentPadding = PaddingValues(horizontal = Dimens.screenEdge),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(state.pages, key = { _, page -> page.id }) { index, page ->
                    Thumbnail(index, page, retaking = state.retaking == index, onClick = { onOpenPage(index) })
                }
            }
            Spacer(Modifier.height(Dimens.space12))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.screenEdge),
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (state.retaking != null) {
                    TextButton(onClick = actions.onCancelRetake) { Text(stringResource(R.string.scan_retake_cancel), color = OnCamera) }
                } else {
                    IconButton(onClick = actions.onGallery, modifier = Modifier.size(Dimens.minTouchTarget)) {
                        Icon(painterResource(R.drawable.ic_gallery), stringResource(R.string.scan_gallery), tint = OnCamera)
                    }
                }
            }
            if (cameraOn) Shutter(enabled = !state.saving, onClick = actions.onShoot)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (state.pages.isNotEmpty() && state.retaking == null) {
                    Button(
                        onClick = actions.onRecognize,
                        contentPadding = PaddingValues(horizontal = Dimens.space12),
                        modifier = Modifier.heightIn(min = Dimens.minTouchTarget),
                    ) {
                        Text(
                            text = pluralStringResource(R.plurals.scan_recognize, state.pages.size, state.pages.size),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (!cameraOn && state.pages.isEmpty()) {
            Spacer(Modifier.height(Dimens.space8))
            OutlinedButton(
                onClick = actions.onGallery,
                border = BorderStroke(1.dp, OnCameraDim),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = Dimens.minTouchTarget),
            ) { Text(stringResource(R.string.scan_gallery), color = OnCamera) }
        }
    }
}

@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.scan_shutter)
    Box(
        Modifier
            .size(ShutterSize)
            .border(4.dp, OnCamera, CircleShape)
            .padding(8.dp)
            .background(if (enabled) OnCamera else OnCameraDim, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun Thumbnail(index: Int, page: ScanPage, retaking: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.scan_page, index + 1)
    val bitmap = rememberPageBitmap(page.path, maxSidePx = 240)
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = Modifier
            .height(ThumbnailHeight)
            .aspectRatio(PAGE_ASPECT)
            .border(if (retaking) 3.dp else 1.dp, if (retaking) MaterialTheme.colorScheme.primary else OnCameraDim, RoundedCornerShape(8.dp))
            .padding(1.dp)
            .background(Color.DarkGray, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelLarge,
            color = OnCamera,
            modifier = Modifier
                .padding(4.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PageDialog(index: Int, page: ScanPage, onRetake: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val bitmap = rememberPageBitmap(page.path, maxSidePx = 1200)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scan_page, index + 1)) },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(PAGE_ASPECT),
                contentAlignment = Alignment.Center,
            ) {
                bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            }
        },
        confirmButton = { TextButton(onClick = onRetake) { Text(stringResource(R.string.scan_page_retake)) } },
        dismissButton = {
            TextButton(onClick = onDelete) { Text(stringResource(R.string.scan_page_delete), color = MaterialTheme.colorScheme.error) }
        },
    )
}

@Composable
private fun MessageBanner(message: ScanMessage, onShown: () -> Unit, modifier: Modifier = Modifier) {
    val text = when (message) {
        ScanMessage.SAVE_FAILED -> stringResource(R.string.scan_message_save_failed)
        ScanMessage.TOO_MANY_PAGES -> pluralStringResource(R.plurals.scan_message_too_many, ScanViewModel.MAX_PAGES, ScanViewModel.MAX_PAGES)
        ScanMessage.CAMERA_FAILED -> stringResource(R.string.scan_message_camera_failed)
        ScanMessage.RECOGNITION_FAILED -> stringResource(R.string.scan_message_recognition_failed)
    }
    LaunchedEffect(message) {
        kotlinx.coroutines.delay(MESSAGE_MILLIS)
        onShown()
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 4.dp,
        modifier = modifier.padding(horizontal = Dimens.screenEdge),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = Dimens.space16, vertical = Dimens.space12))
    }
}

private const val MESSAGE_MILLIS = 3_000L

/** What the parser made of the pages; also a stand-in until the review screen (step E5). */
@Composable
private fun UnderstoodSummary(draft: PassportDraft) {
    val dates = rememberShortDateFormatter()
    val today = java.time.LocalDate.now()
    val rows = buildList {
        draft.name?.let { add(stringResource(R.string.profile_name) to it.value) }
        draft.breed?.let { add(stringResource(R.string.profile_breed) to it.value) }
        draft.birthDate?.let { add(stringResource(R.string.profile_birth) to dates.dayMonth(it.value, today)) }
        draft.chipNumber?.let { add(stringResource(R.string.profile_chip) to PetIdentifiers.displayChip(it.value)) }
        draft.tattooNumber?.let { add(stringResource(R.string.profile_tattoo) to it.value) }
        draft.treatments.forEach { treatment ->
            val date = treatment.date?.let { dates.dayMonth(it, today) }
                ?: treatment.yearHint?.toString()
                ?: stringResource(R.string.scan_date_unknown)
            add(stringResource(builtInProcedureName(BuiltInProcedure.valueOf(treatment.kind.name))) to "${treatment.drug} · $date")
        }
    }
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Dimens.cardPadding), verticalArrangement = Arrangement.spacedBy(Dimens.space4)) {
            Text(stringResource(R.string.scan_understood_title), style = MaterialTheme.typography.titleMedium, color = OnCamera)
            if (rows.isEmpty()) Text(stringResource(R.string.scan_understood_nothing), color = OnCameraDim)
            rows.forEach { (label, value) ->
                Text("$label: $value", style = MaterialTheme.typography.bodyLarge, color = OnCamera)
            }
        }
    }
}

/** Covers the camera while pages are read; the camera stays bound so a cancel returns instantly. */
@Composable
private fun RecognizingOverlay(phase: ScanPhase.Recognizing, onCancel: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            // Swallows taps so the camera underneath can't be used.
            .clickable(enabled = false) {},
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(Dimens.screenEdge)) {
            CircularProgressIndicator(
                progress = { if (phase.total == 0) 0f else phase.done.toFloat() / phase.total },
                color = OnCamera,
                trackColor = OnCameraDim.copy(alpha = 0.3f),
            )
            Spacer(Modifier.height(Dimens.space16))
            Text(
                text = stringResource(R.string.scan_recognizing, minOf(phase.done + 1, phase.total), phase.total),
                style = MaterialTheme.typography.titleMedium,
                color = OnCamera,
            )
            Spacer(Modifier.height(Dimens.space16))
            OutlinedButton(onClick = onCancel, border = BorderStroke(1.dp, OnCameraDim)) {
                Text(stringResource(R.string.scan_recognize_cancel), color = OnCamera)
            }
        }
    }
}

/**
 * The raw recognized text, page by page. A stand-in until the review screen (step E5) shows what
 * was understood instead; it lets the recognition be judged on a real passport meanwhile.
 */
@Composable
private fun RecognizedText(phase: ScanPhase.Recognized, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .background(CameraBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Text(
            text = stringResource(R.string.scan_recognized_title),
            style = MaterialTheme.typography.headlineSmall,
            color = OnCamera,
            modifier = Modifier.padding(horizontal = Dimens.screenEdge, vertical = Dimens.space16),
        )
        androidx.compose.foundation.lazy.LazyColumn(
            contentPadding = PaddingValues(horizontal = Dimens.screenEdge),
            verticalArrangement = Arrangement.spacedBy(Dimens.space12),
            modifier = Modifier.weight(1f),
        ) {
            item { UnderstoodSummary(phase.draft) }
            itemsIndexed(phase.pages) { index, page ->
                Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.08f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Dimens.cardPadding)) {
                        Text(stringResource(R.string.scan_page, index + 1), style = MaterialTheme.typography.titleMedium, color = OnCamera)
                        Spacer(Modifier.height(Dimens.space8))
                        if (page.barcodes.isNotEmpty()) {
                            Text(
                                stringResource(R.string.scan_recognized_barcodes, page.barcodes.joinToString()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.inversePrimary,
                            )
                        }
                        Text(
                            text = page.lines.joinToString("\n") { it.text }.ifEmpty { stringResource(R.string.scan_recognized_empty) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnCameraDim,
                        )
                    }
                }
            }
        }
        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.screenEdge)
                .heightIn(min = Dimens.minTouchTarget),
        ) { Text(stringResource(R.string.scan_recognized_back)) }
    }
}

/** A stored page decoded for display, at most [maxSidePx] on its longer side; null while loading. */
@Composable
private fun rememberPageBitmap(path: String, maxSidePx: Int): ImageBitmap? =
    produceState<ImageBitmap?>(null, path, maxSidePx) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                    val longer = max(info.size.width, info.size.height)
                    if (longer > maxSidePx) {
                        val scale = maxSidePx.toFloat() / longer
                        decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                    }
                }.asImageBitmap()
            }.getOrNull()
        }
    }.value
