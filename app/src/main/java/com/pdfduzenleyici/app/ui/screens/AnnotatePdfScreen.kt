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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pdfduzenleyici.app.data.model.NormalizedPoint
import com.pdfduzenleyici.app.viewmodel.AnnotatePdfViewModel
import com.pdfduzenleyici.app.viewmodel.AnnotateToolMode
import kotlinx.coroutines.launch
import kotlin.math.hypot

private val InkPresets = listOf(
    "Siyah" to android.graphics.Color.rgb(17, 17, 17),
    "Mavi" to android.graphics.Color.rgb(27, 77, 137),
    "Kırmızı" to android.graphics.Color.rgb(198, 40, 40),
    "Yeşil" to android.graphics.Color.rgb(46, 125, 50)
)

private val StrokeWidthPresets = listOf(
    "İnce" to 2.0f,
    "Orta" to 4.0f,
    "Kalın" to 7.0f
)

private val FontSizePresets = listOf(
    "Küçük" to 12f,
    "Orta" to 16f,
    "Büyük" to 22f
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
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var activePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var pendingTextPoint by remember { mutableStateOf<NormalizedPoint?>(null) }

    LaunchedEffect(pdfUri) {
        annotateViewModel.loadPdf(pdfUri, initialPage)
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
                            message = "İmza ve notlar PDF'e başarıyla işlendi.",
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
                        title = { Text("İmza, Çizim ve Metin") },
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
                                enabled = uiState.currentPageAnnotations.history.isNotEmpty() && !uiState.isSaving
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Undo,
                                    contentDescription = "Geri Al"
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
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Kaydet")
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
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Mod Seçimi + Sayfa Geçişi
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = uiState.toolMode == AnnotateToolMode.DRAW,
                                        onClick = {
                                            annotateViewModel.setToolMode(AnnotateToolMode.DRAW)
                                        },
                                        label = { Text("Çizim / İmza") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Draw,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                    FilterChip(
                                        selected = uiState.toolMode == AnnotateToolMode.TEXT,
                                        onClick = {
                                            annotateViewModel.setToolMode(AnnotateToolMode.TEXT)
                                        },
                                        label = { Text("Metin Ekle") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.TextFields,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            annotateViewModel.selectPage(uiState.currentPageIndex - 1)
                                        },
                                        enabled = uiState.currentPageIndex > 0 && !uiState.isLoading
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.NavigateBefore,
                                            contentDescription = "Önceki Sayfa"
                                        )
                                    }
                                    Text(
                                        text = "${uiState.currentPageIndex + 1}/${uiState.pageCount}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    IconButton(
                                        onClick = {
                                            annotateViewModel.selectPage(uiState.currentPageIndex + 1)
                                        },
                                        enabled = uiState.currentPageIndex < uiState.pageCount - 1 && !uiState.isLoading
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.NavigateNext,
                                            contentDescription = "Sonraki Sayfa"
                                        )
                                    }
                                }
                            }

                            // Renk ve Kalınlık / Yardım Satırı
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    InkPresets.forEach { (colorName, argb) ->
                                        val isSelected = uiState.selectedColorArgb == argb
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(
                                                    width = if (isSelected) 3.dp else 1.dp,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outline
                                                    },
                                                    shape = CircleShape
                                                )
                                                .clickable { annotateViewModel.setColor(argb) }
                                        )
                                    }
                                }

                                if (uiState.toolMode == AnnotateToolMode.DRAW) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StrokeWidthPresets.forEach { (label, widthPt) ->
                                            FilterChip(
                                                selected = uiState.selectedStrokeWidthPt == widthPt,
                                                onClick = {
                                                    annotateViewModel.setStrokeWidth(widthPt)
                                                },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Metin eklemek için sayfaya dokunun",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(12.dp),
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
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    uiState.currentPageBitmap != null -> {
                        val pageBitmap = uiState.currentPageBitmap!!
                        val pageRatio =
                            (uiState.currentPageWidthPt / uiState.currentPageHeightPt.coerceAtLeast(1f))
                                .coerceIn(0.2f, 5f)

                        BoxWithConstraints(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            val containerRatio =
                                maxWidth / maxHeight.coerceAtLeast(1.dp)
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

                            Surface(
                                modifier = Modifier
                                    .width(fittedWidth)
                                    .height(fittedHeight),
                                shape = RoundedCornerShape(4.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(
                                            uiState.toolMode,
                                            uiState.currentPageIndex,
                                            uiState.selectedColorArgb,
                                            uiState.selectedStrokeWidthPt
                                        ) {
                                            if (uiState.toolMode == AnnotateToolMode.DRAW) {
                                                awaitEachGesture {
                                                    val down =
                                                        awaitFirstDown(requireUnconsumed = false)
                                                    down.consume()
                                                    val w = size.width.coerceAtLeast(1).toFloat()
                                                    val h = size.height.coerceAtLeast(1).toFloat()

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
                                                    } while (event.changes.any { it.pressed })

                                                    annotateViewModel.addStroke(pts.toList())
                                                    activePoints = emptyList()
                                                }
                                            } else {
                                                detectTapGestures { offset ->
                                                    val w = size.width.coerceAtLeast(1).toFloat()
                                                    val h = size.height.coerceAtLeast(1).toFloat()
                                                    pendingTextPoint = NormalizedPoint(
                                                        x = (offset.x / w).coerceIn(0.01f, 0.96f),
                                                        y = (offset.y / h).coerceIn(0.03f, 0.98f)
                                                    )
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
                                    val textPaint = remember {
                                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            typeface = Typeface.SANS_SERIF
                                        }
                                    }

                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val pxPerPt =
                                            size.width / uiState.currentPageWidthPt.coerceAtLeast(1f)

                                        // Kaydedilmiş çizimleri çiz
                                        for (stroke in pageAnnotations.strokes) {
                                            drawNormalizedStroke(
                                                points = stroke.points,
                                                color = Color(stroke.colorArgb),
                                                strokeWidthPx = (stroke.strokeWidthPt * pxPerPt)
                                                    .coerceAtLeast(1.5f)
                                            )
                                        }

                                        // Parmağın altındaki canlı çizimi çiz
                                        if (activePoints.isNotEmpty()) {
                                            drawNormalizedStroke(
                                                points = activePoints,
                                                color = Color(uiState.selectedColorArgb),
                                                strokeWidthPx = (uiState.selectedStrokeWidthPt * pxPerPt)
                                                    .coerceAtLeast(1.5f)
                                            )
                                        }

                                        // Metinleri gerçek PDF ölçeğinde çiz
                                        for (textItem in pageAnnotations.texts) {
                                            val fontPx =
                                                (textItem.fontSizePt * pxPerPt).coerceAtLeast(8f)
                                            textPaint.color = textItem.colorArgb
                                            textPaint.textSize = fontPx
                                            val lineStep = fontPx * 1.25f
                                            val startX = textItem.x * size.width
                                            val startY = textItem.y * size.height

                                            textItem.text.lines().forEachIndexed { idx, line ->
                                                drawContext.canvas.nativeCanvas.drawText(
                                                    line,
                                                    startX,
                                                    startY + idx * lineStep,
                                                    textPaint
                                                )
                                            }
                                        }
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
                            text = "Çizim ve metinler PDF'e işleniyor...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }

    // Dokunulan Konuma Metin Ekleme Diyaloğu
    val targetPoint = pendingTextPoint
    if (targetPoint != null) {
        var textInput by remember { mutableStateOf("") }
        var chosenFontSize by remember { mutableFloatStateOf(uiState.selectedFontSizePt) }

        AlertDialog(
            onDismissRequest = { pendingTextPoint = null },
            title = { Text("Metin Ekle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        label = { Text("Eklenecek metin") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Yazı Boyutu:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FontSizePresets.forEach { (label, pt) ->
                            FilterChip(
                                selected = chosenFontSize == pt,
                                onClick = { chosenFontSize = pt },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        annotateViewModel.addTextAnnotation(
                            normalizedX = targetPoint.x,
                            normalizedY = targetPoint.y,
                            text = textInput,
                            fontSizePt = chosenFontSize
                        )
                        pendingTextPoint = null
                    },
                    enabled = textInput.isNotBlank()
                ) {
                    Text("Ekle")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextPoint = null }) {
                    Text("İptal")
                }
            }
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNormalizedStroke(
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
