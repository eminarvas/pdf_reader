package com.pdfduzenleyici.app.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pdfduzenleyici.app.data.model.NormalizedPoint
import com.pdfduzenleyici.app.data.model.SavedSignatureData
import com.pdfduzenleyici.app.data.model.TextAnnotationItem
import com.pdfduzenleyici.app.viewmodel.AnnotatePdfViewModel
import com.pdfduzenleyici.app.viewmodel.AnnotateToolMode
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private val QuickMonochromeColors = listOf(
    android.graphics.Color.rgb(20, 20, 20),
    android.graphics.Color.rgb(21, 71, 138),
    android.graphics.Color.rgb(255, 255, 255)
)

private val SpectrumGradientColors = listOf(
    Color(0xFFE53935),
    Color(0xFFFB8C00),
    Color(0xFFFDD835),
    Color(0xFF43A047),
    Color(0xFF00ACC1),
    Color(0xFF1E88E5),
    Color(0xFF8E24AA),
    Color(0xFFE53935)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotatePdfScreen(
    pdfUri: Uri,
    initialPage: Int,
    onNavigateBack: () -> Unit,
    onOpenSavedPdf: (Uri) -> Unit,
    annotateViewModel: AnnotatePdfViewModel = viewModel()
) {
    val uiState by annotateViewModel.uiState.collectAsState()
    val savedSignature by annotateViewModel.savedSignature.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var activePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var pendingNewTextPoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var showEditSelectedTextDialog by remember { mutableStateOf(false) }
    var showSignaturePadDialog by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var workspaceSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(pdfUri) {
        annotateViewModel.loadPdf(pdfUri, initialPage)
    }

    LaunchedEffect(uiState.currentPageIndex) {
        zoomScale = 1f
        panX = 0f
        panY = 0f
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { outputUri: Uri? ->
        if (outputUri != null) {
            annotateViewModel.saveAnnotatedPdf(
                outputUri = outputUri,
                onSuccess = { savedUri ->
                    scope.launch {
                        val res = snackbarHostState.showSnackbar(
                            message = "Düzenlemeler PDF'e başarıyla kaydedildi.",
                            actionLabel = "Aç",
                            duration = SnackbarDuration.Long
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            onOpenSavedPdf(savedUri)
                        }
                    }
                },
                onError = { err ->
                    scope.launch { snackbarHostState.showSnackbar(err) }
                }
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Column(
                                modifier = Modifier.clickable(enabled = zoomScale > 1.05f) {
                                    zoomScale = 1f
                                    panX = 0f
                                    panY = 0f
                                }
                            ) {
                                Text(
                                    text = "Belge Düzenle",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (uiState.pageCount > 0) {
                                    val zoomInfo = if (zoomScale > 1.05f) {
                                        " • %${(zoomScale * 100).roundToInt()} (Sıfırla)"
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = "Sayfa ${uiState.currentPageIndex + 1} / ${uiState.pageCount}$zoomInfo",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onNavigateBack,
                                enabled = !uiState.isSaving
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Geri"
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { annotateViewModel.undoOnCurrentPage() },
                                enabled = uiState.canUndo && !uiState.isSaving
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Undo,
                                    contentDescription = "Geri Al"
                                )
                            }
                            IconButton(
                                onClick = { annotateViewModel.redoOnCurrentPage() },
                                enabled = uiState.canRedo && !uiState.isSaving
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Redo,
                                    contentDescription = "İleri Al"
                                )
                            }
                            IconButton(
                                onClick = { annotateViewModel.clearCurrentPage() },
                                enabled = uiState.currentPageAnnotations.hasChanges && !uiState.isSaving
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteSweep,
                                    contentDescription = "Sayfayı Temizle"
                                )
                            }
                            Button(
                                onClick = {
                                    val cleanBase = uiState.documentName
                                        .replace(Regex("\\.[pP][dD][fF]$"), "")
                                    savePdfLauncher.launch("Imzali_$cleanBase.pdf")
                                },
                                enabled = uiState.hasAnyChanges && !uiState.isSaving,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Kaydet",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            },
            bottomBar = {
                if (uiState.pageCount > 0) {
                    AnnotateBottomToolbar(
                        uiState = uiState,
                        hasSavedSignature = savedSignature != null,
                        onSelectMode = { annotateViewModel.setToolMode(it) },
                        onToggleWhiteBg = { annotateViewModel.toggleTextWhiteBackground() },
                        onEditSelectedText = { showEditSelectedTextDialog = true },
                        onDeleteSelectedText = { annotateViewModel.deleteSelectedText() },
                        onOpenSignaturePad = { showSignaturePadDialog = true },
                        onPlaceSavedSignature = { annotateViewModel.placeSavedSignature() },
                        onDeleteSelectedSignature = { annotateViewModel.deleteSelectedSignature() },
                        onColorPicked = { argb, continuous ->
                            annotateViewModel.setColor(argb, fromContinuousDrag = continuous)
                        },
                        onDrawWidthChange = { annotateViewModel.setDrawStrokeWidth(it) },
                        onHighlightWidthChange = { annotateViewModel.setHighlightStrokeWidth(it) },
                        onFontSizeChange = { annotateViewModel.setFontSize(it, fromContinuousDrag = true) },
                        onSignatureSizeChange = {
                            annotateViewModel.setSignatureWidth(it, fromContinuousDrag = true)
                        },
                        onContinuousEditStart = { annotateViewModel.beginContinuousEdit() },
                        onContinuousEditEnd = { annotateViewModel.endContinuousEdit() }
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .clipToBounds()
                    .onSizeChanged { workspaceSize = it }
                    // İki parmakla yakınlaştırma ve kaydırma (Pinch-to-Zoom & Pan)
                    .pointerInput(uiState.currentPageIndex) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    val zoomDelta = event.calculateZoom()
                                    val panDelta = event.calculatePan()
                                    val newScale = (zoomScale * zoomDelta).coerceIn(1f, 4f)
                                    zoomScale = newScale

                                    val maxX = (workspaceSize.width * (newScale - 1f)) / 2f
                                    val maxY = (workspaceSize.height * (newScale - 1f)) / 2f
                                    panX = (panX + panDelta.x).coerceIn(-maxX, maxX)
                                    panY = (panY + panDelta.y).coerceIn(-maxY, maxY)

                                    event.changes.forEach { ch ->
                                        if (ch.positionChanged()) ch.consume()
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (zoomScale <= 1.02f) {
                                zoomScale = 1f
                                panX = 0f
                                panY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    uiState.isLoading -> {
                        CircularProgressIndicator()
                    }

                    uiState.errorMessage != null -> {
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(24.dp)
                        )
                    }

                    uiState.currentPageBitmap != null -> {
                        val pageBitmap = uiState.currentPageBitmap!!
                        val pageRatio =
                            (uiState.currentPageWidthPt / uiState.currentPageHeightPt.coerceAtLeast(1f))
                                .coerceIn(0.2f, 5f)

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val containerRatio = maxWidth / maxHeight.coerceAtLeast(1.dp)
                            val fittedWidth = if (pageRatio > containerRatio) {
                                maxWidth
                            } else {
                                maxHeight * pageRatio
                            }
                            val fittedHeight = if (pageRatio > containerRatio) {
                                maxWidth / pageRatio
                            } else {
                                maxHeight
                            }

                            val latestState by rememberUpdatedState(uiState)
                            val latestSavedSig by rememberUpdatedState(savedSignature)

                            val textPaint = remember {
                                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    typeface = Typeface.SANS_SERIF
                                }
                            }
                            val measurePaint = remember {
                                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    typeface = Typeface.SANS_SERIF
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .width(fittedWidth)
                                    .height(fittedHeight)
                                    .graphicsLayer {
                                        scaleX = zoomScale
                                        scaleY = zoomScale
                                        translationX = panX
                                        translationY = panY
                                    },
                                shape = RoundedCornerShape(4.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(uiState.toolMode, uiState.currentPageIndex) {
                                            val touchSlop = viewConfiguration.touchSlop
                                            val hitPadPx = 12.dp.toPx()

                                            when (uiState.toolMode) {
                                                AnnotateToolMode.DRAW,
                                                AnnotateToolMode.HIGHLIGHT -> {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        val w = size.width.coerceAtLeast(1).toFloat()
                                                        val h = size.height.coerceAtLeast(1).toFloat()

                                                        var abortedByMultiTouch = false
                                                        var lastPos = down.position
                                                        val pts = ArrayList<NormalizedPoint>()
                                                        pts.add(
                                                            NormalizedPoint(
                                                                x = (down.position.x / w).coerceIn(0f, 1f),
                                                                y = (down.position.y / h).coerceIn(0f, 1f)
                                                            )
                                                        )
                                                        activePoints = pts.toList()

                                                        do {
                                                            val event = awaitPointerEvent()
                                                            if (event.changes.count { it.pressed } >= 2) {
                                                                abortedByMultiTouch = true
                                                                activePoints = emptyList()
                                                            } else if (!abortedByMultiTouch) {
                                                                val change = event.changes.firstOrNull {
                                                                    it.id == down.id
                                                                } ?: event.changes.firstOrNull()

                                                                if (change != null && change.pressed) {
                                                                    val pos = change.position
                                                                    val dist = hypot(
                                                                        pos.x - lastPos.x,
                                                                        pos.y - lastPos.y
                                                                    )
                                                                    if (dist >= 1.5f) {
                                                                        lastPos = pos
                                                                        pts.add(
                                                                            NormalizedPoint(
                                                                                x = (pos.x / w).coerceIn(0f, 1f),
                                                                                y = (pos.y / h).coerceIn(0f, 1f)
                                                                            )
                                                                        )
                                                                        activePoints = pts.toList()
                                                                    }
                                                                    if (change.positionChanged()) {
                                                                        change.consume()
                                                                    }
                                                                }
                                                            }
                                                        } while (event.changes.any { it.pressed })

                                                        if (!abortedByMultiTouch && pts.isNotEmpty()) {
                                                            annotateViewModel.addStroke(pts.toList())
                                                        }
                                                        activePoints = emptyList()
                                                    }
                                                }

                                                AnnotateToolMode.TEXT -> {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        val w = size.width.coerceAtLeast(1).toFloat()
                                                        val h = size.height.coerceAtLeast(1).toFloat()
                                                        val stateNow = latestState
                                                        val pxPerPt =
                                                            w / stateNow.currentPageWidthPt.coerceAtLeast(1f)

                                                        val hitItem = stateNow.currentPageAnnotations.texts
                                                            .asReversed()
                                                            .firstOrNull { item ->
                                                                isPointInsideTextItem(
                                                                    point = down.position,
                                                                    item = item,
                                                                    canvasW = w,
                                                                    canvasH = h,
                                                                    pxPerPt = pxPerPt,
                                                                    padPx = hitPadPx,
                                                                    paint = measurePaint
                                                                )
                                                            }

                                                        var multiTouch = false
                                                        var dragInitiated = false
                                                        var totalMove = 0f
                                                        var prevPos = down.position

                                                        do {
                                                            val event = awaitPointerEvent()
                                                            if (event.changes.count { it.pressed } >= 2) {
                                                                multiTouch = true
                                                            } else if (!multiTouch) {
                                                                val change = event.changes.firstOrNull {
                                                                    it.id == down.id
                                                                } ?: event.changes.firstOrNull()

                                                                if (change != null && change.pressed) {
                                                                    val delta = change.position - prevPos
                                                                    prevPos = change.position
                                                                    totalMove += hypot(delta.x, delta.y)

                                                                    if (hitItem != null) {
                                                                        if (!dragInitiated && totalMove > 3f) {
                                                                            dragInitiated = true
                                                                            annotateViewModel.beginDragText(hitItem.id)
                                                                        }
                                                                        if (dragInitiated) {
                                                                            annotateViewModel.dragTextBy(
                                                                                textId = hitItem.id,
                                                                                deltaNormX = delta.x / w,
                                                                                deltaNormY = delta.y / h
                                                                            )
                                                                        }
                                                                        if (change.positionChanged()) {
                                                                            change.consume()
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        } while (event.changes.any { it.pressed })

                                                        if (!multiTouch) {
                                                            if (hitItem != null) {
                                                                if (!dragInitiated) {
                                                                    annotateViewModel.selectText(hitItem.id)
                                                                }
                                                            } else if (totalMove < touchSlop) {
                                                                if (latestState.selectedTextId != null) {
                                                                    annotateViewModel.selectText(null)
                                                                } else {
                                                                    pendingNewTextPoint = NormalizedPoint(
                                                                        x = (down.position.x / w).coerceIn(0.02f, 0.94f),
                                                                        y = (down.position.y / h).coerceIn(0.05f, 0.97f)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }

                                                AnnotateToolMode.SIGNATURE -> {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        val w = size.width.coerceAtLeast(1).toFloat()
                                                        val h = size.height.coerceAtLeast(1).toFloat()
                                                        val stateNow = latestState

                                                        val hitSig = stateNow.currentPageAnnotations.signatures
                                                            .asReversed()
                                                            .firstOrNull { sig ->
                                                                val sigW = sig.widthNormalized * w
                                                                val sigH = sigW / sig.aspectRatio.coerceAtLeast(0.25f)
                                                                val cx = sig.centerX * w
                                                                val cy = sig.centerY * h
                                                                down.position.x in (cx - sigW / 2f - hitPadPx)..(cx + sigW / 2f + hitPadPx) &&
                                                                    down.position.y in (cy - sigH / 2f - hitPadPx)..(cy + sigH / 2f + hitPadPx)
                                                            }

                                                        var multiTouch = false
                                                        var dragInitiated = false
                                                        var totalMove = 0f
                                                        var prevPos = down.position

                                                        do {
                                                            val event = awaitPointerEvent()
                                                            if (event.changes.count { it.pressed } >= 2) {
                                                                multiTouch = true
                                                            } else if (!multiTouch) {
                                                                val change = event.changes.firstOrNull {
                                                                    it.id == down.id
                                                                } ?: event.changes.firstOrNull()

                                                                if (change != null && change.pressed) {
                                                                    val delta = change.position - prevPos
                                                                    prevPos = change.position
                                                                    totalMove += hypot(delta.x, delta.y)

                                                                    if (hitSig != null) {
                                                                        if (!dragInitiated && totalMove > 3f) {
                                                                            dragInitiated = true
                                                                            annotateViewModel.beginDragSignature(hitSig.id)
                                                                        }
                                                                        if (dragInitiated) {
                                                                            annotateViewModel.dragSignatureBy(
                                                                                sigId = hitSig.id,
                                                                                deltaNormX = delta.x / w,
                                                                                deltaNormY = delta.y / h
                                                                            )
                                                                        }
                                                                        if (change.positionChanged()) {
                                                                            change.consume()
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        } while (event.changes.any { it.pressed })

                                                        if (!multiTouch) {
                                                            if (hitSig != null) {
                                                                if (!dragInitiated) {
                                                                    annotateViewModel.selectSignature(hitSig.id)
                                                                }
                                                            } else if (totalMove < touchSlop) {
                                                                if (latestState.selectedSignatureId != null) {
                                                                    annotateViewModel.selectSignature(null)
                                                                } else if (latestSavedSig != null) {
                                                                    annotateViewModel.placeSavedSignature(
                                                                        centerX = (down.position.x / w).coerceIn(0.1f, 0.9f),
                                                                        centerY = (down.position.y / h).coerceIn(0.1f, 0.9f)
                                                                    )
                                                                } else {
                                                                    showSignaturePadDialog = true
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                ) {
                                    if (!pageBitmap.isRecycled) {
                                        Image(
                                            bitmap = pageBitmap.asImageBitmap(),
                                            contentDescription = "PDF Sayfası",
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    val pageAnnotations = uiState.currentPageAnnotations
                                    val primarySelectColor = MaterialTheme.colorScheme.primary

                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val pxPerPt =
                                            size.width / uiState.currentPageWidthPt.coerceAtLeast(1f)

                                        // 1. Kaydedilmiş Kalem ve Fosforlu Çizimler
                                        for (stroke in pageAnnotations.strokes) {
                                            val drawColor = if (stroke.isHighlighter) {
                                                Color(stroke.colorArgb).copy(alpha = 0.35f)
                                            } else {
                                                Color(stroke.colorArgb)
                                            }
                                            drawNormalizedStroke(
                                                points = stroke.points,
                                                color = drawColor,
                                                strokeWidthPx = (stroke.strokeWidthPt * pxPerPt)
                                                    .coerceAtLeast(1.5f)
                                            )
                                        }

                                        // Canlı parmak altı çizimi
                                        if (activePoints.isNotEmpty()) {
                                            val isHl = uiState.toolMode == AnnotateToolMode.HIGHLIGHT
                                            val activeWidthPt = if (isHl) {
                                                uiState.highlightStrokeWidthPt
                                            } else {
                                                uiState.drawStrokeWidthPt
                                            }
                                            val liveColor = if (isHl) {
                                                Color(uiState.selectedColorArgb).copy(alpha = 0.35f)
                                            } else {
                                                Color(uiState.selectedColorArgb)
                                            }
                                            drawNormalizedStroke(
                                                points = activePoints,
                                                color = liveColor,
                                                strokeWidthPx = (activeWidthPt * pxPerPt)
                                                    .coerceAtLeast(1.5f)
                                            )
                                        }

                                        // 2. Kayıtlı İmzalar
                                        for (sig in pageAnnotations.signatures) {
                                            val sigW = sig.widthNormalized * size.width
                                            val sigH = sigW / sig.aspectRatio.coerceAtLeast(0.25f)
                                            val leftX = sig.centerX * size.width - sigW / 2f
                                            val topY = sig.centerY * size.height - sigH / 2f
                                            val strokePx = (sig.strokeWidthPt * pxPerPt).coerceAtLeast(1.5f)
                                            val sigColor = Color(sig.colorArgb)

                                            for (poly in sig.strokes) {
                                                if (poly.isEmpty()) continue
                                                if (poly.size == 1) {
                                                    val p0 = poly.first()
                                                    drawCircle(
                                                        color = sigColor,
                                                        radius = strokePx / 2f,
                                                        center = Offset(
                                                            leftX + p0.x * sigW,
                                                            topY + p0.y * sigH
                                                        )
                                                    )
                                                } else {
                                                    val path = Path().apply {
                                                        val p0 = poly.first()
                                                        moveTo(leftX + p0.x * sigW, topY + p0.y * sigH)
                                                        for (k in 1 until poly.size) {
                                                            val pk = poly[k]
                                                            lineTo(leftX + pk.x * sigW, topY + pk.y * sigH)
                                                        }
                                                    }
                                                    drawPath(
                                                        path = path,
                                                        color = sigColor,
                                                        style = Stroke(
                                                            width = strokePx,
                                                            cap = StrokeCap.Round,
                                                            join = StrokeJoin.Round
                                                        )
                                                    )
                                                }
                                            }

                                            if (sig.id == uiState.selectedSignatureId) {
                                                val pad = 6.dp.toPx()
                                                drawRect(
                                                    color = primarySelectColor,
                                                    topLeft = Offset(leftX - pad, topY - pad),
                                                    size = Size(sigW + pad * 2f, sigH + pad * 2f),
                                                    style = Stroke(
                                                        width = 1.5.dp.toPx(),
                                                        pathEffect = PathEffect.dashPathEffect(
                                                            floatArrayOf(10f, 8f)
                                                        )
                                                    )
                                                )
                                            }
                                        }

                                        // 3. Metinler (Beyaz Zemin + Seçim Çerçevesi + Çizim)
                                        for (textItem in pageAnnotations.texts) {
                                            val fontPx =
                                                (textItem.fontSizePt * pxPerPt).coerceAtLeast(8f)
                                            textPaint.color = textItem.colorArgb
                                            textPaint.textSize = fontPx
                                            val lineStep = fontPx * 1.30f
                                            val startX = textItem.x * size.width
                                            val startY = textItem.y * size.height
                                            val lines = textItem.text.lines()

                                            val maxLineW = lines.maxOfOrNull { line ->
                                                textPaint.measureText(line)
                                            }?.coerceAtLeast(fontPx * 0.5f) ?: fontPx

                                            val padX = fontPx * 0.30f
                                            val padY = fontPx * 0.22f
                                            val rectLeft = startX - padX
                                            val rectTop = startY - fontPx * 0.85f - padY
                                            val rectBottom =
                                                startY + (lines.size - 1) * lineStep + fontPx * 0.24f + padY

                                            if (textItem.hasWhiteBackground) {
                                                drawRect(
                                                    color = Color.White,
                                                    topLeft = Offset(rectLeft, rectTop),
                                                    size = Size(
                                                        width = maxLineW + padX * 2f,
                                                        height = (rectBottom - rectTop).coerceAtLeast(fontPx)
                                                    )
                                                )
                                            }

                                            lines.forEachIndexed { idx, line ->
                                                drawContext.canvas.nativeCanvas.drawText(
                                                    line,
                                                    startX,
                                                    startY + idx * lineStep,
                                                    textPaint
                                                )
                                            }

                                            if (textItem.id == uiState.selectedTextId) {
                                                drawRect(
                                                    color = primarySelectColor,
                                                    topLeft = Offset(rectLeft - 2f, rectTop - 2f),
                                                    size = Size(
                                                        width = maxLineW + padX * 2f + 4f,
                                                        height = (rectBottom - rectTop).coerceAtLeast(fontPx) + 4f
                                                    ),
                                                    style = Stroke(
                                                        width = 1.5.dp.toPx(),
                                                        pathEffect = PathEffect.dashPathEffect(
                                                            floatArrayOf(10f, 8f)
                                                        )
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // PDF Önizlemesinin Sol ve Sağ Kenarında Sayfa Geçiş Okları
                        if (uiState.pageCount > 1) {
                            if (uiState.currentPageIndex > 0) {
                                Surface(
                                    onClick = {
                                        annotateViewModel.selectPage(uiState.currentPageIndex - 1)
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 6.dp)
                                        .size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.NavigateBefore,
                                            contentDescription = "Önceki Sayfa",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            if (uiState.currentPageIndex < uiState.pageCount - 1) {
                                Surface(
                                    onClick = {
                                        annotateViewModel.selectPage(uiState.currentPageIndex + 1)
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 6.dp)
                                        .size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.NavigateNext,
                                            contentDescription = "Sonraki Sayfa",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isSaving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Düzenlemeler PDF'e işleniyor...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }

    // Yeni Metin Ekleme Diyaloğu
    val targetPoint = pendingNewTextPoint
    if (targetPoint != null) {
        TextEditorDialog(
            title = "Metin Ekle",
            initialText = "",
            initialFontSize = uiState.selectedFontSizePt,
            initialWhiteBg = uiState.textWhiteBackground,
            showSizeSlider = true,
            onDismiss = { pendingNewTextPoint = null },
            onConfirm = { enteredText, chosenSize, whiteBg ->
                annotateViewModel.addTextAnnotation(
                    normalizedX = targetPoint.x,
                    normalizedY = targetPoint.y,
                    text = enteredText,
                    fontSizePt = chosenSize,
                    hasWhiteBackground = whiteBg
                )
                pendingNewTextPoint = null
            }
        )
    }

    // Seçili Metni Düzenleme Diyaloğu
    val editingItem = uiState.selectedTextItem
    if (showEditSelectedTextDialog && editingItem != null) {
        TextEditorDialog(
            title = "Metni Düzenle",
            initialText = editingItem.text,
            initialFontSize = editingItem.fontSizePt,
            initialWhiteBg = editingItem.hasWhiteBackground,
            showSizeSlider = false,
            onDismiss = { showEditSelectedTextDialog = false },
            onConfirm = { updatedText, _, whiteBg ->
                annotateViewModel.updateSelectedTextContent(updatedText, whiteBg)
                showEditSelectedTextDialog = false
            }
        )
    }

    // Kayıtlı İmza Oluşturma Diyaloğu
    if (showSignaturePadDialog) {
        SignaturePadDialog(
            inkColor = Color(uiState.selectedColorArgb),
            onDismiss = { showSignaturePadDialog = false },
            onSaveSignature = { sigData ->
                showSignaturePadDialog = false
                annotateViewModel.saveSignatureAndPlace(sigData)
            }
        )
    }
}

@Composable
private fun AnnotateBottomToolbar(
    uiState: com.pdfduzenleyici.app.viewmodel.AnnotatePdfUiState,
    hasSavedSignature: Boolean,
    onSelectMode: (AnnotateToolMode) -> Unit,
    onToggleWhiteBg: () -> Unit,
    onEditSelectedText: () -> Unit,
    onDeleteSelectedText: () -> Unit,
    onOpenSignaturePad: () -> Unit,
    onPlaceSavedSignature: () -> Unit,
    onDeleteSelectedSignature: () -> Unit,
    onColorPicked: (Int, Boolean) -> Unit,
    onDrawWidthChange: (Float) -> Unit,
    onHighlightWidthChange: (Float) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onSignatureSizeChange: (Float) -> Unit,
    onContinuousEditStart: () -> Unit,
    onContinuousEditEnd: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 1. Mod Seçici (Yatay Kaydırılabilir - Asla Sıkışmaz)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = uiState.toolMode == AnnotateToolMode.DRAW,
                    onClick = { onSelectMode(AnnotateToolMode.DRAW) },
                    label = { Text("Kalem", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Draw,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
                FilterChip(
                    selected = uiState.toolMode == AnnotateToolMode.HIGHLIGHT,
                    onClick = { onSelectMode(AnnotateToolMode.HIGHLIGHT) },
                    label = { Text("Fosforlu", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.BorderColor,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
                FilterChip(
                    selected = uiState.toolMode == AnnotateToolMode.TEXT,
                    onClick = { onSelectMode(AnnotateToolMode.TEXT) },
                    label = { Text("Metin", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.TextFields,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
                FilterChip(
                    selected = uiState.toolMode == AnnotateToolMode.SIGNATURE,
                    onClick = { onSelectMode(AnnotateToolMode.SIGNATURE) },
                    label = { Text("İmza", maxLines = 1, softWrap = false) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Gesture,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
            }

            // 2. Metin ve İmza Moduna Özel Bağlamsal Araç Satırı
            if (uiState.toolMode == AnnotateToolMode.TEXT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.textWhiteBackground,
                        onClick = onToggleWhiteBg,
                        label = { Text("Beyaz Zemin", maxLines = 1, softWrap = false) },
                        leadingIcon = if (uiState.textWhiteBackground) {
                            {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        }
                    )

                    if (uiState.selectedTextItem != null) {
                        OutlinedButton(
                            onClick = onEditSelectedText,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Yazıyı Değiştir", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onDeleteSelectedText,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sil", maxLines = 1, softWrap = false)
                        }
                    } else {
                        Text(
                            text = "Boş yere dokun: Ekle • Metni sürükle: Taşı",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else if (uiState.toolMode == AnnotateToolMode.SIGNATURE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenSignaturePad,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Gesture,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (hasSavedSignature) "Yeni İmza Çiz" else "İmza Oluştur",
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (hasSavedSignature) {
                        Button(
                            onClick = onPlaceSavedSignature,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Kayıtlı İmzayı Ekle", maxLines = 1, softWrap = false)
                        }
                    }

                    if (uiState.selectedSignatureItem != null) {
                        OutlinedButton(
                            onClick = onDeleteSelectedSignature,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sil", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // 3. Gradyent Renk Spektrumu + Hızlı Tonlar
            SpectrumColorPickerRow(
                selectedColorArgb = uiState.selectedColorArgb,
                onQuickColorClick = { argb -> onColorPicked(argb, false) },
                onGradientDragStart = onContinuousEditStart,
                onGradientColorChange = { argb -> onColorPicked(argb, true) },
                onGradientDragEnd = onContinuousEditEnd
            )

            // 4. Kesintisiz Kalınlık / Boyut Kaydırıcısı (Slider)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (uiState.toolMode) {
                    AnnotateToolMode.DRAW -> {
                        Text(
                            text = String.format(Locale.US, "%.1f pt", uiState.drawStrokeWidthPt),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = uiState.drawStrokeWidthPt,
                            onValueChange = onDrawWidthChange,
                            valueRange = 1f..20f,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                        )
                    }

                    AnnotateToolMode.HIGHLIGHT -> {
                        Text(
                            text = "${uiState.highlightStrokeWidthPt.roundToInt()} pt",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = uiState.highlightStrokeWidthPt,
                            onValueChange = onHighlightWidthChange,
                            valueRange = 6f..32f,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                        )
                    }

                    AnnotateToolMode.TEXT -> {
                        Text(
                            text = "${uiState.selectedFontSizePt.roundToInt()} pt",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = uiState.selectedFontSizePt,
                            onValueChange = onFontSizeChange,
                            onValueChangeFinished = onContinuousEditEnd,
                            valueRange = 8f..48f,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                        )
                    }

                    AnnotateToolMode.SIGNATURE -> {
                        Text(
                            text = "%${(uiState.signatureWidthNorm * 100).roundToInt()}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = uiState.signatureWidthNorm,
                            onValueChange = onSignatureSizeChange,
                            onValueChangeFinished = onContinuousEditEnd,
                            valueRange = 0.08f..0.75f,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpectrumColorPickerRow(
    selectedColorArgb: Int,
    onQuickColorClick: (Int) -> Unit,
    onGradientDragStart: () -> Unit,
    onGradientColorChange: (Int) -> Unit,
    onGradientDragEnd: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Seçili aktif renk önizlemesi
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(selectedColorArgb))
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
        )

        // Hızlı Siyah / Lacivert / Beyaz Seçenekleri
        QuickMonochromeColors.forEach { argb ->
            val isSelected = selectedColorArgb == argb
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape
                    )
                    .clickable { onQuickColorClick(argb) }
            )
        }

        // Kesintisiz Gökkuşağı / Renk Spektrumu Çubuğu
        Box(
            modifier = Modifier
                .weight(1f)
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Brush.horizontalGradient(SpectrumGradientColors))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(13.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        onGradientDragStart()

                        fun pickAt(xPx: Float) {
                            val fraction = (xPx / size.width.coerceAtLeast(1).toFloat())
                                .coerceIn(0f, 1f)
                            val hue = fraction * 360f
                            val argb = android.graphics.Color.HSVToColor(
                                floatArrayOf(hue, 0.90f, 0.88f)
                            )
                            onGradientColorChange(argb)
                        }

                        pickAt(down.position.x)

                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change != null && change.pressed) {
                                pickAt(change.position.x)
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        onGradientDragEnd()
                    }
                }
        )
    }
}

@Composable
private fun TextEditorDialog(
    title: String,
    initialText: String,
    initialFontSize: Float,
    initialWhiteBg: Boolean,
    showSizeSlider: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Float, Boolean) -> Unit
) {
    var textInput by remember { mutableStateOf(initialText) }
    var chosenFontSize by remember { mutableFloatStateOf(initialFontSize) }
    var useWhiteBg by remember { mutableStateOf(initialWhiteBg) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Metin içeriği") },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                if (showSizeSlider) {
                    Column {
                        Text(
                            text = "Yazı Boyutu: ${chosenFontSize.roundToInt()} pt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = chosenFontSize,
                            onValueChange = { chosenFontSize = it },
                            valueRange = 8f..48f
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { useWhiteBg = !useWhiteBg }
                ) {
                    Checkbox(
                        checked = useWhiteBg,
                        onCheckedChange = { useWhiteBg = it }
                    )
                    Text(
                        text = "Arka planı beyaz kutu ile kapat",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(textInput, chosenFontSize, useWhiteBg) },
                enabled = textInput.isNotBlank()
            ) {
                Text("Uygula")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

@Composable
private fun SignaturePadDialog(
    inkColor: Color,
    onDismiss: () -> Unit,
    onSaveSignature: (SavedSignatureData) -> Unit
) {
    var completedStrokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("İmza Çiz ve Kaydet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Aşağıdaki alana imzanızı atın. Kaydedilen imzanızı sonraki tüm PDF'lerde tek dokunuşla kullanabilirsiniz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    val pts = ArrayList<Offset>()
                                    pts.add(down.position)
                                    currentStroke = pts.toList()
                                    var last = down.position

                                    do {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change != null && change.pressed) {
                                            val pos = change.position
                                            if (hypot(pos.x - last.x, pos.y - last.y) >= 1.5f) {
                                                last = pos
                                                pts.add(pos)
                                                currentStroke = pts.toList()
                                            }
                                            if (change.positionChanged()) {
                                                change.consume()
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })

                                    if (pts.isNotEmpty()) {
                                        completedStrokes = completedStrokes + listOf(pts.toList())
                                    }
                                    currentStroke = emptyList()
                                }
                            }
                    ) {
                        // İmza hizalama çizgisi
                        val guideY = size.height * 0.76f
                        drawLine(
                            color = Color(0xFFDADEE5),
                            start = Offset(20.dp.toPx(), guideY),
                            end = Offset(size.width - 20.dp.toPx(), guideY),
                            strokeWidth = 1.dp.toPx()
                        )

                        val strokeStyle = Stroke(
                            width = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )

                        val allToDraw = if (currentStroke.isNotEmpty()) {
                            completedStrokes + listOf(currentStroke)
                        } else {
                            completedStrokes
                        }

                        for (poly in allToDraw) {
                            if (poly.isEmpty()) continue
                            if (poly.size == 1) {
                                drawCircle(
                                    color = inkColor,
                                    radius = 1.8.dp.toPx(),
                                    center = poly.first()
                                )
                            } else {
                                val path = Path().apply {
                                    moveTo(poly.first().x, poly.first().y)
                                    for (i in 1 until poly.size) {
                                        lineTo(poly[i].x, poly[i].y)
                                    }
                                }
                                drawPath(path = path, color = inkColor, style = strokeStyle)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            completedStrokes = emptyList()
                            currentStroke = emptyList()
                        },
                        enabled = completedStrokes.isNotEmpty()
                    ) {
                        Text("Alanı Temizle")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalized = buildNormalizedSignature(completedStrokes)
                    if (normalized != null) {
                        onSaveSignature(normalized)
                    }
                },
                enabled = completedStrokes.isNotEmpty()
            ) {
                Text("Kaydet ve Ekle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

private fun buildNormalizedSignature(rawStrokes: List<List<Offset>>): SavedSignatureData? {
    val allPoints = rawStrokes.flatten()
    if (allPoints.isEmpty()) return null

    val minX = allPoints.minOf { it.x }
    val maxX = allPoints.maxOf { it.x }
    val minY = allPoints.minOf { it.y }
    val maxY = allPoints.maxOf { it.y }

    val spanX = (maxX - minX).coerceAtLeast(12f)
    val spanY = (maxY - minY).coerceAtLeast(12f)
    val aspect = (spanX / spanY).coerceIn(0.35f, 7.5f)

    val normalizedStrokes = rawStrokes.mapNotNull { poly ->
        if (poly.isEmpty()) {
            null
        } else {
            poly.map { pt ->
                NormalizedPoint(
                    x = ((pt.x - minX) / spanX).coerceIn(0f, 1f),
                    y = ((pt.y - minY) / spanY).coerceIn(0f, 1f)
                )
            }
        }
    }

    return if (normalizedStrokes.isEmpty()) {
        null
    } else {
        SavedSignatureData(strokes = normalizedStrokes, aspectRatio = aspect)
    }
}

private fun isPointInsideTextItem(
    point: Offset,
    item: TextAnnotationItem,
    canvasW: Float,
    canvasH: Float,
    pxPerPt: Float,
    padPx: Float,
    paint: Paint
): Boolean {
    val fontPx = (item.fontSizePt * pxPerPt).coerceAtLeast(8f)
    paint.textSize = fontPx
    val lines = item.text.lines()
    val maxLineW = lines.maxOfOrNull { paint.measureText(it) }
        ?.coerceAtLeast(fontPx * 0.8f) ?: fontPx
    val lineStep = fontPx * 1.30f

    val startX = item.x * canvasW
    val startY = item.y * canvasH

    val left = startX - padPx
    val right = startX + maxLineW + padPx
    val top = startY - fontPx * 0.90f - padPx
    val bottom = startY + (lines.size - 1) * lineStep + fontPx * 0.30f + padPx

    return point.x in left..right && point.y in top..bottom
}

private fun DrawScope.drawNormalizedStroke(
    points: List<NormalizedPoint>,
    color: Color,
    strokeWidthPx: Float
) {
    if (points.isEmpty()) return
    if (points.size == 1) {
        val pt = points.first()
        drawCircle(
            color = color,
            radius = strokeWidthPx / 2f,
            center = Offset(pt.x * size.width, pt.y * size.height)
        )
        return
    }

    val path = Path().apply {
        val first = points.first()
        moveTo(first.x * size.width, first.y * size.height)
        for (i in 1 until points.size) {
            val pt = points[i]
            lineTo(pt.x * size.width, pt.y * size.height)
        }
    }

    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}
