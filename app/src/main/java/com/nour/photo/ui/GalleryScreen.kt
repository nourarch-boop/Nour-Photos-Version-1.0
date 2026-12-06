package com.nour.photo.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nour.photo.data.PhotoItem
import com.nour.photo.data.PhotoRepository
import kotlinx.coroutines.launch

@Composable
fun GalleryScreen(
    photos: List<PhotoItem>,
    repository: PhotoRepository,
    favoriteIds: Set<Long>,
    copiedCount: Int,
    isGridView: Boolean,
    isDarkTheme: Boolean,
    onToggleViewMode: () -> Unit,
    onToggleTheme: () -> Unit,
    onManageMediaAccess: (() -> Unit)?,
    onToggleFavorites: (Set<Long>) -> Unit,
    onCopyPhotos: (List<PhotoItem>) -> Unit,
    onPastePhotosToFolder: (String) -> Unit,
    onSharePhotos: (List<PhotoItem>) -> Unit,
    onDeletePhotos: (List<PhotoItem>) -> Unit,
    onOpenPhoto: (PhotoItem, List<PhotoItem>) -> Unit
) {
    val p = LocalNourPhotoPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    var selectedFolder by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectionMode by remember { mutableStateOf(false) }
    var dockExpanded by remember { mutableStateOf(false) }

    val folderCounts = remember(photos) {
        photos.groupingBy { it.albumName }.eachCount().toSortedMap()
    }

    val filtered = remember(photos, selectedFolder, searchQuery, favoriteIds) {
        photos.filter { item ->
            val folderOk = when (selectedFolder) {
                "All" -> true
                "Favorites" -> item.id in favoriteIds
                else -> item.albumName == selectedFolder
            }
            val searchOk = searchQuery.isBlank() ||
                item.displayName.contains(searchQuery, ignoreCase = true) ||
                item.albumName.contains(searchQuery, ignoreCase = true)
            folderOk && searchOk
        }
    }

    val currentFiltered by rememberUpdatedState(filtered)
    val currentSelectedIds by rememberUpdatedState(selectedIds)

    val selectedPhotos = remember(selectedIds, photos) {
        photos.filter { it.id in selectedIds }
    }
    val inMultiSelect = selectionMode || selectedIds.isNotEmpty()

    fun togglePick(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun clearSelection() {
        selectedIds = emptySet()
        selectionMode = false
        dockExpanded = false
    }

    fun closeDockTools() {
        dockExpanded = false
        if (!selectionMode) selectedIds = emptySet()
    }

    BackHandler(enabled = drawerState.isOpen || inMultiSelect || dockExpanded) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            dockExpanded -> closeDockTools()
            inMultiSelect -> clearSelection()
        }
    }

    // Auto-Hiding Side Slide Folder Panel (swipe from left edge or tap Menu icon)
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !inMultiSelect,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = p.surface,
                modifier = Modifier.width(276.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "SYSTEM FOLDERS",
                        color = p.muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.0.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        text = "Nour Photo 1.0",
                        color = p.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.height(10.dp))

                    SidebarFolderRow(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = "All Photos",
                        count = photos.size,
                        selected = selectedFolder == "All",
                        onClick = {
                            selectedFolder = "All"
                            clearSelection()
                            scope.launch { drawerState.close() }
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    SidebarFolderRow(
                        icon = Icons.Rounded.Favorite,
                        label = "Favorites",
                        count = favoriteIds.size,
                        selected = selectedFolder == "Favorites",
                        onClick = {
                            selectedFolder = "Favorites"
                            clearSelection()
                            scope.launch { drawerState.close() }
                        }
                    )

                    Spacer(Modifier.height(14.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "DEVICE ALBUMS",
                        color = p.muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.8.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(folderCounts.entries.toList(), key = { it.key }) { (folder, count) ->
                            SidebarFolderRow(
                                icon = Icons.Rounded.Folder,
                                label = folder,
                                count = count,
                                selected = selectedFolder == folder,
                                onClick = {
                                    selectedFolder = folder
                                    clearSelection()
                                    scope.launch { drawerState.close() }
                                }
                            )
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar: switches smoothly between Normal Mode and Multi-Select Mode
                if (inMultiSelect) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.surface)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { clearSelection() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Exit Selection", tint = p.text)
                            }
                            Column {
                                Text(
                                    text = "${selectedIds.size} Selected",
                                    color = p.emerald,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Tap to pick · Long-press & drag across photos",
                                    color = p.muted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = {
                                    val allVisibleIds = filtered.map { it.id }.toSet()
                                    selectedIds = if (selectedIds.containsAll(allVisibleIds) && allVisibleIds.isNotEmpty()) {
                                        emptySet()
                                    } else {
                                        allVisibleIds
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.SelectAll, contentDescription = "Select All", tint = p.text)
                            }
                            IconButton(
                                onClick = {
                                    if (selectedPhotos.isNotEmpty()) {
                                        onSharePhotos(selectedPhotos)
                                    } else {
                                        Toast.makeText(context, "Select at least 1 photo to share", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share Selected", tint = p.accent)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.surface)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Rounded.Menu, contentDescription = "Open Folders Panel", tint = p.text)
                            }
                            Column {
                                Text(
                                    text = "NOUR PHOTO 1.0",
                                    color = p.muted,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.8.sp
                                )
                                Text(
                                    text = "$selectedFolder · ${filtered.size}",
                                    color = p.text,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(onClick = { selectionMode = true }) {
                                Icon(Icons.Rounded.Checklist, contentDescription = "Multi-Select", tint = p.emerald)
                            }
                            IconButton(onClick = onToggleViewMode) {
                                Icon(
                                    imageVector = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                    contentDescription = "Toggle Grid / List",
                                    tint = p.text
                                )
                            }
                            IconButton(onClick = onToggleTheme) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Toggle Theme",
                                    tint = p.text
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search in $selectedFolder...", color = p.muted, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = p.muted) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )

                onManageMediaAccess?.let { manageAccess ->
                    TextButton(onClick = manageAccess, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text("Manage photo and video access", color = p.accent)
                    }
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No photos or videos in $selectedFolder", color = p.muted, fontSize = 14.sp)
                    }
                } else if (isGridView) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            // WAY 2: Drag-by-finger multi-select across the photo grid!
                            .pointerInput(Unit) {
                                var dragAdding = true
                                var lastTouchedId: Long? = null
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { startOffset ->
                                        val hitId = gridState.itemIdAtOffset(startOffset, currentFiltered)
                                        if (hitId != null) {
                                            selectionMode = true
                                            dragAdding = hitId !in currentSelectedIds
                                            selectedIds = if (dragAdding) {
                                                currentSelectedIds + hitId
                                            } else {
                                                currentSelectedIds - hitId
                                            }
                                            lastTouchedId = hitId
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pos = change.position
                                        val hitId = gridState.itemIdAtOffset(pos, currentFiltered)
                                        if (hitId != null && hitId != lastTouchedId) {
                                            selectedIds = if (dragAdding) {
                                                currentSelectedIds + hitId
                                            } else {
                                                currentSelectedIds - hitId
                                            }
                                            lastTouchedId = hitId
                                        }
                                        // Smooth edge auto-scroll while dragging finger
                                        val vpHeight = gridState.layoutInfo.viewportSize.height
                                        if (pos.y > vpHeight - 130f) {
                                            scope.launch { gridState.scrollBy(22f) }
                                        } else if (pos.y < 100f) {
                                            scope.launch { gridState.scrollBy(-22f) }
                                        }
                                    },
                                    onDragEnd = {
                                        lastTouchedId = null
                                        if (currentSelectedIds.isNotEmpty()) dockExpanded = true
                                    },
                                    onDragCancel = {
                                        lastTouchedId = null
                                    }
                                )
                            }
                    ) {
                        itemsIndexed(filtered, key = { _, it -> it.id }) { _, item ->
                            val isSelected = item.id in selectedIds
                            val isFav = item.id in favoriteIds
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) p.emerald else p.border,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    // WAY 1: Tap-to-pick in selection mode; tap to view normally
                                    .clickable {
                                        if (inMultiSelect) {
                                            togglePick(item.id)
                                        } else {
                                            onOpenPhoto(item, filtered)
                                        }
                                    }
                            ) {
                                PhotoThumbnail(
                                    item = item,
                                    repository = repository,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .scale(if (isSelected) 0.92f else 1f)
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(p.emerald.copy(alpha = 0.16f))
                                    )
                                }
                                if (isFav) {
                                    Icon(
                                        imageVector = Icons.Rounded.Favorite,
                                        contentDescription = "Favorite",
                                        tint = Color(0xFFFB7185),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(16.dp)
                                    )
                                }
                                if (inMultiSelect) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) p.emerald else Color.Black.copy(alpha = 0.45f))
                                            .border(1.5.dp, if (isSelected) Color.White else Color.White.copy(alpha = 0.7f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF06130E), modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            // WAY 2: Drag-by-finger multi-select across the photo list!
                            .pointerInput(Unit) {
                                var dragAdding = true
                                var lastTouchedId: Long? = null
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { startOffset ->
                                        val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                            startOffset.y >= info.offset && startOffset.y <= info.offset + info.size
                                        }
                                        val hitId = hit?.index?.let { currentFiltered.getOrNull(it)?.id }
                                        if (hitId != null) {
                                            selectionMode = true
                                            dragAdding = hitId !in currentSelectedIds
                                            selectedIds = if (dragAdding) currentSelectedIds + hitId else currentSelectedIds - hitId
                                            lastTouchedId = hitId
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pos = change.position
                                        val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                            pos.y >= info.offset && pos.y <= info.offset + info.size
                                        }
                                        val hitId = hit?.index?.let { currentFiltered.getOrNull(it)?.id }
                                        if (hitId != null && hitId != lastTouchedId) {
                                            selectedIds = if (dragAdding) currentSelectedIds + hitId else currentSelectedIds - hitId
                                            lastTouchedId = hitId
                                        }
                                        val vpHeight = listState.layoutInfo.viewportSize.height
                                        if (pos.y > vpHeight - 130f) {
                                            scope.launch { listState.scrollBy(22f) }
                                        } else if (pos.y < 100f) {
                                            scope.launch { listState.scrollBy(-22f) }
                                        }
                                    },
                                    onDragEnd = {
                                        lastTouchedId = null
                                        if (currentSelectedIds.isNotEmpty()) dockExpanded = true
                                    },
                                    onDragCancel = {
                                        lastTouchedId = null
                                    }
                                )
                            }
                    ) {
                        itemsIndexed(filtered, key = { _, it -> it.id }) { _, item ->
                            val isSelected = item.id in selectedIds
                            val isFav = item.id in favoriteIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) p.emerald.copy(alpha = 0.14f) else p.surface)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) p.emerald else p.border,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        if (inMultiSelect) {
                                            togglePick(item.id)
                                        } else {
                                            onOpenPhoto(item, filtered)
                                        }
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (inMultiSelect) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) p.emerald else Color.Transparent)
                                            .border(1.5.dp, if (isSelected) p.emerald else p.muted, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF06130E), modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                PhotoThumbnail(
                                    item = item,
                                    repository = repository,
                                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.displayName, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = listOf(item.formattedDuration, item.formattedDimensions, item.formattedSize, item.formattedDate)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        color = p.muted,
                                        fontSize = 11.sp
                                    )
                                }
                                if (isFav) {
                                    Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color(0xFFFB7185), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            val targets = selectedPhotos.ifEmpty { listOfNotNull(filtered.firstOrNull()) }
            val allFavorite = targets.isNotEmpty() && targets.all { it.id in favoriteIds }
            PhotoGalleryDock(
                expanded = dockExpanded,
                selectedCount = selectedPhotos.size,
                isGridView = isGridView,
                selectedFolder = selectedFolder,
                onGallery = {
                    selectedFolder = "All"
                    clearSelection()
                },
                onAlbums = {
                    closeDockTools()
                    scope.launch { drawerState.open() }
                },
                onFavorites = {
                    selectedFolder = "Favorites"
                    clearSelection()
                },
                onView = onToggleViewMode,
                onToggleTools = {
                    if (dockExpanded) {
                        closeDockTools()
                    } else {
                        if (selectedIds.isEmpty()) filtered.firstOrNull()?.let { selectedIds = setOf(it.id) }
                        dockExpanded = true
                    }
                },
                onDismissTools = ::closeDockTools,
                actions = listOf(
                    PhotoDockAction("Copy", Icons.Rounded.ContentCopy, enabled = targets.isNotEmpty()) {
                        onCopyPhotos(targets)
                        Toast.makeText(context, "Copied ${targets.size} item(s)", Toast.LENGTH_SHORT).show()
                    },
                    PhotoDockAction("Paste", Icons.Rounded.ContentPaste, p.emerald, enabled = copiedCount > 0) {
                        onPastePhotosToFolder(selectedFolder)
                        closeDockTools()
                    },
                    PhotoDockAction("Share", Icons.Rounded.Share, Color(0xFF38BDF8), enabled = targets.isNotEmpty()) {
                        closeDockTools()
                        onSharePhotos(targets)
                    },
                    PhotoDockAction("Edit", Icons.Rounded.Edit, p.accent, enabled = targets.isNotEmpty()) {
                        targets.firstOrNull()?.let { target ->
                            clearSelection()
                            onOpenPhoto(target, filtered)
                        }
                    },
                    PhotoDockAction(
                        if (allFavorite) "Remove from Favorites" else "Add to Favorites",
                        if (allFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        Color(0xFFFBBF24),
                        enabled = targets.isNotEmpty()
                    ) {
                        onToggleFavorites(targets.mapTo(mutableSetOf()) { it.id })
                    },
                    PhotoDockAction("Delete", Icons.Rounded.DeleteOutline, Color(0xFFFB7185), enabled = targets.isNotEmpty()) {
                        onDeletePhotos(targets)
                        clearSelection()
                    }
                )
            )
        }
    }
}

private fun LazyGridState.itemIdAtOffset(offset: Offset, items: List<PhotoItem>): Long? {
    val hit = layoutInfo.visibleItemsInfo.firstOrNull { info ->
        offset.x >= info.offset.x &&
            offset.x <= info.offset.x + info.size.width &&
            offset.y >= info.offset.y &&
            offset.y <= info.offset.y + info.size.height
    } ?: return null
    return items.getOrNull(hit.index)?.id
}

@Composable
private fun SidebarFolderRow(
    icon: ImageVector,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val p = LocalNourPhotoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) p.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = if (selected) p.accent else p.muted, modifier = Modifier.size(18.dp))
            Text(label, color = if (selected) p.accent else p.text, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
        }
        Text("$count", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PhotoThumbnail(
    item: PhotoItem,
    repository: PhotoRepository,
    modifier: Modifier = Modifier
) {
    val p = LocalNourPhotoPalette.current
    var bmp by remember(item.uri, item.dateModifiedSec) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.uri, item.dateModifiedSec) {
        bmp = repository.loadThumbnail(item)
    }

    Box(modifier = modifier.background(p.inset), contentAlignment = Alignment.Center) {
        bmp?.let { b ->
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (item.isVideo) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.74f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(16.dp))
                if (item.formattedDuration.isNotEmpty()) {
                    Text(item.formattedDuration, color = Color.White, fontSize = 10.sp)
                }
            }
        }
    }
}
