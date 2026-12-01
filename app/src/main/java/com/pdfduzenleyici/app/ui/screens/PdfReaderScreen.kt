package com.pdfduzenleyici.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pdfduzenleyici.app.viewmodel.PdfReaderViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val NightReadingColorMatrix = ColorMatrix(
    floatArrayOf(
        -0.88f, 0f, 0f, 0f, 245f,
        0f, -0.88f, 0f, 0f, 245f,
        0f, 0f, -0.88f, 0f, 245f,
        0f, 0f, 0f, 1f, 0f
    )
)

@Composable
fun PdfReaderScreen(
    pdfUri: Uri,
    onNavigateBack: () -> Unit,
    onNavigatePageEditor: (Uri) -> Unit,
    onNavigateAnnotate: (Uri, Int) -> Unit,
    readerViewModel: PdfReaderViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by readerViewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val lazyListState = rememberLazyListState()

    var showJumpDialog by remember { mutableStateOf(false) }
    var showEditMenuDialog by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(pdfUri) {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        readerViewModel.loadPdf(pdfUri)
    }

    val currentPageIndex by remember {
        derivedStateOf {
            val layoutInfo = lazyListState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                0
            } else {
                val viewportCenter =
                    (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visibleItems.minByOrNull { item ->
                    val itemCenter = item.offset + item.size / 2
                    abs(itemCenter - viewportCenter)
                }?.index ?: lazyListState.firstVisibleItemIndex
            }
        }
    }

    val readerBackgroundColor = if (uiState.isNightMode) {
        Color(0xFF0D0E10)
    } else {
        MaterialTheme.colorScheme.background
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBackgroundColor)
    ) {
        when {
            uiState.isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "PDF yükleniyor...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (uiState.isNightMode) Color.White else MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            uiState.errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = uiState.errorMessage ?: "Hata oluştu.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                    Button(onClick = onNavigateBack) {
                        Text(text = "Ana Ekrana Dön")
                    }
                }
            }

            else -> {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { containerSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { readerViewModel.toggleControls() },
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        scale = 2.2f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var panStarted = false
                                var accumulatedSinglePan = 0f

                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }

                                    if (pressedCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()

                                        val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                                        scale = newScale

                                        val maxX =
                                            (containerSize.width * (newScale - 1f)) / 2f
                                        val maxY =
                                            (containerSize.height * (newScale - 1f)) / 2f

                                        offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)

                                        val consumedScroll = -lazyListState.dispatchRawDelta(
                                            -panChange.y / newScale
                                        ) * newScale
                                        val leftoverY = panChange.y - consumedScroll
                                        offsetY = (offsetY + leftoverY).coerceIn(-maxY, maxY)

                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) {
                                                change.consume()
                                            }
                                        }
                                    } else if (pressedCount == 1 && scale > 1.02f) {
                                        val panChange = event.calculatePan()
                                        accumulatedSinglePan +=
                                            abs(panChange.x) + abs(panChange.y)

                                        if (panStarted || accumulatedSinglePan > touchSlop) {
                                            panStarted = true
                                            val maxX =
                                                (containerSize.width * (scale - 1f)) / 2f
                                            val maxY =
                                                (containerSize.height * (scale - 1f)) / 2f

                                            offsetX =
                                                (offsetX + panChange.x).coerceIn(-maxX, maxX)

                                            val consumedScroll =
                                                -lazyListState.dispatchRawDelta(
                                                    -panChange.y / scale
                                                ) * scale
                                            val leftoverY = panChange.y - consumedScroll
                                            offsetY =
                                                (offsetY + leftoverY).coerceIn(-maxY, maxY)

                                            event.changes.forEach { change ->
                                                if (change.positionChanged()) {
                                                    change.consume()
                                                }
                                            }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })

                                if (scale <= 1.02f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                ) {
                    val density = LocalDensity.current
                    val targetRenderWidthPx = remember(maxWidth, scale) {
                        val baseWidthPx = with(density) { maxWidth.toPx() }
                        val renderMultiplier = if (scale > 1.6f) 1.75f else 1.15f
                        (baseWidthPx * renderMultiplier).roundToInt().coerceIn(360, 2200)
                    }

                    LazyColumn(
                        state = lazyListState,
                        userScrollEnabled = scale <= 1.02f,
                        contentPadding = PaddingValues(
                            top = if (uiState.isControlsVisible) 68.dp else 12.dp,
                            bottom = if (uiState.isControlsVisible) 80.dp else 16.dp,
                            start = 8.dp,
                            end = 8.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            }
                    ) {
                        items(
                            count = uiState.pageCount,
                            key = { pageIndex -> pageIndex }
                        ) { pageIndex ->
                            PdfPageItem(
                                pageIndex = pageIndex,
                                targetWidthPx = targetRenderWidthPx,
                                isNightMode = uiState.isNightMode,
                                readerViewModel = readerViewModel
                            )
                        }
                    }
                }
            }
        }

        // Üst Kontrol Çubuğu (Ekrana dokununca gizlenip açılır)
        if (uiState.isControlsVisible) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Geri"
                            )
                        }
                        Text(
                            text = uiState.documentName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (scale > 1.05f) {
                            TextButton(
                                onClick = {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            ) {
                                Text(text = "%${(scale * 100).roundToInt()}")
                            }
                        }
                        IconButton(onClick = { readerViewModel.toggleNightMode() }) {
                            Icon(
                                imageVector = Icons.Outlined.Contrast,
                                contentDescription = "Gece Okuma Modu",
                                tint = if (uiState.isNightMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                readerViewModel.sharePdf(
                                    uri = pdfUri,
                                    onShareReady = { chooser ->
                                        context.startActivity(chooser)
                                    },
                                    onError = { msg ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(msg)
                                        }
                                    }
                                )
                            },
                            enabled = !uiState.isSharing && uiState.pageCount > 0
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = "Paylaş"
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        // Alt Kontrol Çubuğu (Ekrana dokununca gizlenip açılır)
        if (uiState.isControlsVisible && uiState.pageCount > 0 && !uiState.isLoading) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OutlinedButton(
                            onClick = { showJumpDialog = true },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${currentPageIndex + 1} / ${uiState.pageCount}",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        Button(
                            onClick = { showEditMenuDialog = true },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Düzenle")
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (uiState.isControlsVisible) 68.dp else 12.dp)
        )
    }

    // Sayfa Numarasına Atlama Diyaloğu
    if (showJumpDialog && uiState.pageCount > 0) {
        var pageInput by remember(currentPageIndex) {
            mutableStateOf((currentPageIndex + 1).toString())
        }
        var inputError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text(text = "Sayfaya Git") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "1 ile ${uiState.pageCount} arasında bir sayfa numarası girin:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = pageInput,
                        onValueChange = { value ->
                            pageInput = value.filter { it.isDigit() }
                            inputError = null
                        },
                        singleLine = true,
                        isError = inputError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Sayfa No") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (inputError != null) {
                        Text(
                            text = inputError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = pageInput.toIntOrNull()
                        if (parsed == null || parsed !in 1..uiState.pageCount) {
                            inputError = "Geçerli bir sayfa numarası girin (1 - ${uiState.pageCount})."
                        } else {
                            showJumpDialog = false
                            scope.launch {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                                lazyListState.scrollToItem(parsed - 1)
                            }
                        }
                    }
                ) {
                    Text("Git")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) {
                    Text("İptal")
                }
            }
        )
    }

    // "Düzenle" Kısayol Seçim Diyaloğu
    if (showEditMenuDialog) {
        AlertDialog(
            onDismissRequest = { showEditMenuDialog = false },
            title = { Text(text = "PDF Düzenleme Araçları") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showEditMenuDialog = false
                                onNavigateAnnotate(pdfUri, currentPageIndex)
                            },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Draw,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "İmza, Çizim ve Metin Ekle",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${currentPageIndex + 1}. sayfada aç",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showEditMenuDialog = false
                                onNavigatePageEditor(pdfUri)
                            },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Sayfa Yönetimi",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Sayfaları döndür, sil veya yeni PDF olarak ayır",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showEditMenuDialog = false }) {
                    Text("Kapat")
                }
            }
        )
    }
}

@Composable
private fun PdfPageItem(
    pageIndex: Int,
    targetWidthPx: Int,
    isNightMode: Boolean,
    readerViewModel: PdfReaderViewModel
) {
    val aspectRatio by produceState(initialValue = 0.707f, pageIndex) {
        value = readerViewModel.getPageAspectRatio(pageIndex)
    }

    val bitmap by produceState<Bitmap?>(initialValue = null, pageIndex, targetWidthPx) {
        value = readerViewModel.renderPage(pageIndex, targetWidthPx)
    }

    val colorFilter = remember(isNightMode) {
        if (isNightMode) ColorFilter.colorMatrix(NightReadingColorMatrix) else null
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio),
        shape = RoundedCornerShape(4.dp),
        color = if (isNightMode) Color(0xFF16181B) else Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val rendered = bitmap
        if (rendered != null && !rendered.isRecycled) {
            Image(
                bitmap = rendered.asImageBitmap(),
                contentDescription = "Sayfa ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }
    }
}
