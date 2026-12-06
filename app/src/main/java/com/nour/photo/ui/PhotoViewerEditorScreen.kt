package com.nour.photo.ui

import android.app.WallpaperManager
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.nour.photo.data.CropAspect
import com.nour.photo.data.PhotoCrop
import com.nour.photo.data.PhotoEditState
import com.nour.photo.data.PhotoFilterPreset
import com.nour.photo.data.PhotoItem
import com.nour.photo.data.PhotoRepository
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class EditorToolTab(val label: String) {
    ADJUST("Color Knobs"),
    FILTERS("Filters"),
    CROP("Crop"),
    TRANSFORM("Transform")
}

private data class ViewerEntry(val uri: Uri, val title: String, val item: PhotoItem? = null)

enum class PhotoFileAction(val label: String) {
    COPY("Copy"), MOVE("Move"), DELETE("Delete")
}

@Composable
fun PhotoViewerEditorScreen(
    photos: List<PhotoItem>,
    initialIndex: Int,
    fallbackUri: Uri?,
    fallbackTitle: String,
    repository: PhotoRepository,
    onBack: () -> Unit,
    onPhotoSaved: () -> Unit,
    onFileAction: (PhotoItem, PhotoFileAction) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // System Back button / gesture returns cleanly to the photo thumbnails grid
    BackHandler(enabled = true) { onBack() }

    val entries = remember(photos, fallbackUri, fallbackTitle) {
        if (photos.isNotEmpty()) {
            photos.map { ViewerEntry(it.uri, it.displayName, it) }
        } else if (fallbackUri != null) {
            listOf(ViewerEntry(fallbackUri, fallbackTitle))
        } else {
            emptyList()
        }
    }
    if (entries.isEmpty()) return

    val safeInitial = initialIndex.coerceIn(0, entries.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { entries.size })
    val activePage = pagerState.settledPage.coerceIn(0, entries.lastIndex)
    val currentEntry = entries[activePage]

    // Cache loaded bitmaps per URI so swiping back & forth is instant
    val bitmapCache = remember { mutableStateMapOf<Uri, Bitmap>() }
    var edit by remember(currentEntry.uri) { mutableStateOf(PhotoEditState()) }
    var activeTab by remember { mutableStateOf(EditorToolTab.ADJUST) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var fileMenuOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var pullDistance by remember { mutableFloatStateOf(0f) }
    val pullOffset by animateFloatAsState(
        targetValue = pullDistance,
        animationSpec = if (pullDistance > 0f) snap() else tween(170),
        label = "Return to photo grid"
    )

    var zoom by remember(currentEntry.uri) { mutableFloatStateOf(1f) }
    var panX by remember(currentEntry.uri) { mutableFloatStateOf(0f) }
    var panY by remember(currentEntry.uri) { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val activeBitmap = bitmapCache[currentEntry.uri]
    val cropBounds = remember(activeBitmap, edit.cropFrame, edit.cropAspect, edit.rotationDeg) {
        activeBitmap?.let { edit.cropBounds(it.width, it.height) }
    }
    val croppedPreview = remember(activeBitmap, cropBounds) {
        if (activeBitmap == null || cropBounds == null) null
        else Bitmap.createBitmap(activeBitmap, cropBounds.left, cropBounds.top, cropBounds.width, cropBounds.height)
    }

    fun resetViewport() {
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    val hasFraming = zoom > 1.02f
    fun editForVisibleFrame(): PhotoEditState? {
        if (!hasFraming) return edit
        val frame = cropBounds?.visibleFrame(viewportSize, edit, zoom, panX, panY)
        if (frame == null) {
            Toast.makeText(context, "Move the photo into view to crop it", Toast.LENGTH_SHORT).show()
            return null
        }
        return edit.copy(cropFrame = frame, cropAspect = CropAspect.ORIGINAL)
    }

    fun cropZoomedView() {
        if (!hasFraming) return
        edit = editForVisibleFrame() ?: return
        resetViewport()
    }

    val filterThumbBitmap = remember(activeBitmap) {
        activeBitmap?.let { bmp ->
            val maxSide = 160
            val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
            val w = (bmp.width * scale).toInt().coerceAtLeast(1)
            val h = (bmp.height * scale).toInt().coerceAtLeast(1)
            runCatching { Bitmap.createScaledBitmap(bmp, w, h, true) }.getOrDefault(bmp)
        }
    }

    val composeColorMatrix = remember(edit) {
        ColorMatrix(repository.buildColorMatrix(edit).array)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF141618))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Action Bar with Photo Name & Position Counter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pullDownToGallery(onPull = { pullDistance = it }, onDismiss = onBack)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(
                    text = currentEntry.title,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entries.size > 1) {
                    Text(
                        text = "${activePage + 1} / ${entries.size} · Swipe to browse",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 10.sp
                    )
                }
            }
            Box {
                IconButton(onClick = { fileMenuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Photo tools", tint = Color.White)
                }
                DropdownMenu(expanded = fileMenuOpen, onDismissRequest = { fileMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Share") }, onClick = {
                        fileMenuOpen = false
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "image/*"
                            putExtra(Intent.EXTRA_STREAM, currentEntry.uri)
                            clipData = ClipData.newRawUri("Photo", currentEntry.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(share, "Share Photo"))
                    })
                    currentEntry.item?.let { photo ->
                        PhotoFileAction.entries.forEach { action ->
                            DropdownMenuItem(text = { Text(action.label) }, onClick = {
                                fileMenuOpen = false
                                onFileAction(photo, action)
                            })
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF2EE59D))
                    .clickable { showWallpaperDialog = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Wallpaper, contentDescription = null, tint = Color(0xFF06130E), modifier = Modifier.height(15.dp))
                    Text("Wallpaper", color = Color(0xFF06130E), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            userScrollEnabled = !hasFraming && pullDistance == 0f,
            key = { entries[it].uri },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF0D0F11))
                .pullDownToGallery(enabled = !hasFraming, onPull = { pullDistance = it }, onDismiss = onBack)
        ) { page ->
            val entry = entries[page]
            val isCurrentPage = page == activePage
            val bmp = if (isCurrentPage) croppedPreview else bitmapCache[entry.uri]

            LaunchedEffect(entry.uri) {
                if (bitmapCache[entry.uri] == null) {
                    repository.loadFullBitmap(entry.uri)?.let { loaded ->
                        bitmapCache[entry.uri] = loaded
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(entry.uri, activePage) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (isCurrentPage) {
                                    if (zoom > 1.02f) {
                                        resetViewport()
                                    } else {
                                        zoom = 2.5f
                                    }
                                }
                            }
                        )
                    }
                    // Pinch-to-zoom (2 fingers) & pan (only when zoomed in, so 1-finger swipe slides pages!)
                    .pointerInput(entry.uri, activePage) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pointerCount = event.changes.count { it.pressed }
                                if (isCurrentPage && (pointerCount >= 2 || zoom > 1.02f)) {
                                    val z = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (pointerCount >= 2 || z != 1f) {
                                        zoom = (zoom * z).coerceIn(1f, 5f)
                                    }
                                    if (zoom > 1.02f) {
                                        panX += pan.x
                                        panY += pan.y
                                        event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                                    } else {
                                        panX = 0f
                                        panY = 0f
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val offset = pagerState.currentPage - page + pagerState.currentPageOffsetFraction
                        val distance = abs(offset).coerceAtMost(1f)
                        val scale = lerp(1f, .86f, distance)
                        scaleX = scale
                        scaleY = scale
                        alpha = lerp(1f, .45f, distance)
                        translationX = offset * size.width * .08f
                        translationY = pullOffset
                    },
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Box(
                            Modifier.fillMaxSize().padding(10.dp)
                                .onSizeChanged { viewportSize = it }
                                .clipToBounds()
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = entry.title,
                                contentScale = ContentScale.Fit,
                                colorFilter = if (isCurrentPage) ColorFilter.colorMatrix(composeColorMatrix) else null,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (isCurrentPage) {
                                            val scale = zoom * rotationFit(
                                                size.width, size.height, bmp.width, bmp.height, edit.rotationDeg
                                            )
                                            scaleX = scale * if (edit.flipHorizontal) -1f else 1f
                                            scaleY = scale * if (edit.flipVertical) -1f else 1f
                                            rotationZ = edit.rotationDeg.toFloat()
                                            translationX = panX
                                            translationY = panY
                                        }
                                    }
                            )
                        }
                    } else {
                        Text("Loading photo...", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    }
                }
            }
        }

        // Editor Mode Tabs + Save
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1A1E22))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EditorToolTab.entries.forEach { tab ->
                    val on = tab == activeTab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (on) Color(0xFF378EF0) else Color.White.copy(alpha = 0.08f))
                            .clickable {
                                if (tab == EditorToolTab.CROP) cropZoomedView()
                                activeTab = tab
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(tab.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                text = if (saving) "Saving…" else "Save",
                color = Color(0xFF2EE59D).copy(alpha = if (saving) .65f else 1f),
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable(enabled = !saving && activeBitmap != null) {
                        val bmp = activeBitmap ?: return@clickable
                        val editToSave = if (activeTab == EditorToolTab.CROP) {
                            editForVisibleFrame() ?: return@clickable
                        } else {
                            edit
                        }
                        if (editToSave != edit) {
                            edit = editToSave
                            resetViewport()
                        }
                        val title = currentEntry.title
                        saving = true
                        scope.launch {
                            try {
                                val ok = repository.saveEditedCopy(bmp, editToSave, title)
                                val cropped = editToSave.cropFrame != null || editToSave.cropAspect != CropAspect.ORIGINAL
                                val message = when {
                                    !ok -> "Save failed"
                                    cropped -> "Cropped copy saved to Pictures/Nour Photo"
                                    else -> "Saved to Pictures/Nour Photo"
                                }
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                if (ok) onPhotoSaved()
                            } finally {
                                saving = false
                            }
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }

        // Bottom Tool Deck (Color Knobs / Filters / Crop / Transform)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111417))
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            when (activeTab) {
                EditorToolTab.ADJUST -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        KnobTool("Bright", edit.brightness, Color(0xFF2EE59D)) { edit = edit.copy(brightness = it) }
                        KnobTool("Contrast", edit.contrast, Color(0xFF378EF0)) { edit = edit.copy(contrast = it) }
                        KnobTool("Saturate", edit.saturation, Color(0xFFFF9F1C)) { edit = edit.copy(saturation = it) }
                        KnobTool("Warmth", edit.warmth, Color(0xFFFB7185)) { edit = edit.copy(warmth = it) }
                    }
                }

                EditorToolTab.FILTERS -> {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(PhotoFilterPreset.entries) { preset ->
                            val on = edit.filter == preset
                            val previewMatrix = remember(preset) {
                                ColorMatrix(repository.buildColorMatrix(PhotoEditState(filter = preset)).array)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.clickable { edit = edit.copy(filter = preset) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1D2227))
                                        .border(
                                            width = if (on) 2.5.dp else 1.dp,
                                            color = if (on) Color(0xFF2EE59D) else Color.White.copy(alpha = 0.18f),
                                            shape = RoundedCornerShape(12.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    filterThumbBitmap?.let { thumb ->
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = preset.label,
                                            contentScale = ContentScale.Crop,
                                            colorFilter = ColorFilter.colorMatrix(previewMatrix),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Text(
                                    text = preset.label,
                                    color = if (on) Color(0xFF2EE59D) else Color.White.copy(alpha = 0.85f),
                                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                EditorToolTab.CROP -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            CropAspect.entries.forEach { aspect ->
                                val on = edit.cropAspect == aspect &&
                                    (aspect != CropAspect.ORIGINAL || edit.cropFrame == null)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (on) Color(0xFF378EF0) else Color.White.copy(alpha = 0.08f))
                                        .clickable {
                                            edit = if (aspect == CropAspect.ORIGINAL) {
                                                edit.copy(cropFrame = null, cropAspect = aspect)
                                            } else {
                                                (editForVisibleFrame() ?: return@clickable).copy(cropAspect = aspect)
                                            }
                                            resetViewport()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(aspect.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val message = when {
                                hasFraming -> "Zoom and pan to frame the crop"
                                edit.cropFrame != null || edit.cropAspect != CropAspect.ORIGINAL ->
                                    cropBounds?.let {
                                        if (edit.rotationDeg % 180 == 0) "Crop ready · ${it.width} × ${it.height}"
                                        else "Crop ready · ${it.height} × ${it.width}"
                                    }.orEmpty()
                                else -> "Zoom in or choose a ratio"
                            }
                            Text(message, color = Color.White.copy(alpha = .75f), fontSize = 12.sp,
                                modifier = Modifier.weight(1f))
                            TextButton(onClick = ::cropZoomedView, enabled = hasFraming && cropBounds != null) {
                                Text("Crop to view")
                            }
                        }
                    }
                }

                EditorToolTab.TRANSFORM -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TransformBtn("Rotate 90°") { edit = edit.copy(rotationDeg = (edit.rotationDeg + 90) % 360) }
                        TransformBtn("Flip H") { edit = edit.copy(flipHorizontal = !edit.flipHorizontal) }
                        TransformBtn("Flip V") { edit = edit.copy(flipVertical = !edit.flipVertical) }
                        TransformBtn("Reset All") { edit = PhotoEditState(); resetViewport() }
                    }
                }
            }
        }
    }

    if (showWallpaperDialog) {
        AlertDialog(
            onDismissRequest = { showWallpaperDialog = false },
            containerColor = Color(0xFF1A1F24),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFB0BEC5),
            title = { Text("Set as Wallpaper") },
            text = { Text("Apply this photo (with your current color, filter & crop edits) to:") },
            confirmButton = {
                TextButton(onClick = {
                    showWallpaperDialog = false
                    val bmp = activeBitmap ?: return@TextButton
                    scope.launch {
                        val ok = repository.setAsWallpaper(bmp, edit, WallpaperManager.FLAG_SYSTEM)
                        Toast.makeText(context, if (ok) "Home Desktop Wallpaper updated!" else "Failed", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Home Desktop", color = Color(0xFF2EE59D), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showWallpaperDialog = false
                        val bmp = activeBitmap ?: return@TextButton
                        scope.launch {
                            val ok = repository.setAsWallpaper(bmp, edit, WallpaperManager.FLAG_LOCK)
                            Toast.makeText(context, if (ok) "Lock Screen Wallpaper updated!" else "Failed", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Lock Screen", color = Color.White) }
                    TextButton(onClick = {
                        showWallpaperDialog = false
                        val bmp = activeBitmap ?: return@TextButton
                        scope.launch {
                            val ok = repository.setAsWallpaper(bmp, edit, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                            Toast.makeText(context, if (ok) "Both Wallpapers updated!" else "Failed", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Both", color = Color(0xFF378EF0), fontWeight = FontWeight.Bold) }
                }
            }
        )
    }
}

@Composable
private fun Modifier.pullDownToGallery(
    enabled: Boolean = true,
    onPull: (Float) -> Unit,
    onDismiss: () -> Unit
): Modifier {
    val pull by rememberUpdatedState(onPull)
    val dismiss by rememberUpdatedState(onDismiss)
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        var distance = 0f
        detectVerticalDragGestures(
            onDragEnd = {
                if (distance >= 72.dp.toPx()) dismiss()
                distance = 0f
                pull(0f)
            },
            onDragCancel = {
                distance = 0f
                pull(0f)
            },
            onVerticalDrag = { _, amount ->
                distance = (distance + amount).coerceAtLeast(0f)
                pull(distance)
            }
        )
    }
}

private fun rotationFit(
    viewportWidth: Float,
    viewportHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    rotation: Int
): Float {
    if (rotation % 180 == 0 || viewportWidth <= 0 || viewportHeight <= 0) return 1f
    val normal = minOf(viewportWidth / imageWidth, viewportHeight / imageHeight)
    val rotated = minOf(viewportWidth / imageHeight, viewportHeight / imageWidth)
    return rotated / normal
}

private fun PhotoCrop.visibleFrame(
    viewport: IntSize,
    edit: PhotoEditState,
    zoom: Float,
    panX: Float,
    panY: Float
): PhotoCrop? {
    if (viewport.width <= 0 || viewport.height <= 0) return null
    val viewWidth = viewport.width.toFloat()
    val viewHeight = viewport.height.toFloat()
    val fit = minOf(viewWidth / width, viewHeight / height)
    val scale = fit * zoom * rotationFit(viewWidth, viewHeight, width, height, edit.rotationDeg)
    val xScale = if (edit.flipHorizontal) -scale else scale
    val yScale = if (edit.flipVertical) -scale else scale
    val imageToViewport = Matrix().apply {
        setTranslate(-width / 2f, -height / 2f)
        postScale(xScale, yScale)
        postRotate(edit.rotationDeg.toFloat())
        postTranslate(viewWidth / 2f + panX, viewHeight / 2f + panY)
    }
    val viewportToImage = Matrix()
    if (!imageToViewport.invert(viewportToImage)) return null
    val visible = RectF(0f, 0f, viewWidth, viewHeight)
    viewportToImage.mapRect(visible)
    if (!visible.intersect(0f, 0f, width.toFloat(), height.toFloat())) return null
    val x1 = visible.left.roundToInt().coerceIn(0, width - 1)
    val y1 = visible.top.roundToInt().coerceIn(0, height - 1)
    val x2 = visible.right.roundToInt().coerceIn(x1 + 1, width)
    val y2 = visible.bottom.roundToInt().coerceIn(y1 + 1, height)
    return PhotoCrop(left + x1, top + y1, left + x2, top + y2)
}

@Composable
private fun KnobTool(label: String, value: Float, color: Color, onChange: (Float) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NourRotaryKnob(value = value, onValueChange = onChange, accentColor = color, size = 62.dp)
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TransformBtn(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
