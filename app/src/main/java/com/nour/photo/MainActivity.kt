package com.nour.photo

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.nour.photo.data.PhotoItem
import com.nour.photo.data.PhotoRepository
import com.nour.photo.ui.GalleryScreen
import com.nour.photo.ui.NourPhotoTheme
import com.nour.photo.ui.PhotoFileAction
import com.nour.photo.ui.PhotoFolderDialog
import com.nour.photo.ui.PhotoViewerEditorScreen
import com.nour.photo.ui.VideoViewerScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private data class PhotoTransfer(val photo: PhotoItem, val action: PhotoFileAction)
    private data class PendingMove(val photo: PhotoItem, val destination: String)

    private lateinit var repository: PhotoRepository
    private var photos by mutableStateOf<List<PhotoItem>>(emptyList())
    private var favoriteIds by mutableStateOf<Set<Long>>(emptySet())
    private var copiedPhotos by mutableStateOf<List<PhotoItem>>(emptyList())
    private var pendingDeleteItems by mutableStateOf<List<PhotoItem>>(emptyList())
    private var transfer by mutableStateOf<PhotoTransfer?>(null)
    private var pendingMove: PendingMove? = null
    private var dontAskDelete by mutableStateOf(false)
    private var isGridView by mutableStateOf(true)
    private var isDarkTheme by mutableStateOf(true)
    private var viewerPhotos by mutableStateOf<List<PhotoItem>>(emptyList())
    private var viewerInitialIndex by mutableStateOf(0)
    private var openedUri by mutableStateOf<Uri?>(null)
    private var openedTitle by mutableStateOf("Photo")
    private var openedVideo by mutableStateOf(false)
    private var fullMediaAccess by mutableStateOf(false)
    private var reloadJob: Job? = null
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            reloadPhotos(delayMs = 250)
        }
    }

    private val prefs by lazy { getSharedPreferences("nour_photo_prefs", Context.MODE_PRIVATE) }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshMediaAccess()
        reloadPhotos()
    }

    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            Toast.makeText(this, "Deleted successfully", Toast.LENGTH_SHORT).show()
            if (openedUri != null) closeViewer()
            reloadPhotos()
        }
    }

    private val moveRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val move = pendingMove
        pendingMove = null
        if (result.resultCode == Activity.RESULT_OK && move != null) movePhoto(move, mayRequestAccess = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = PhotoRepository(this)
        dontAskDelete = prefs.getBoolean("dont_ask_delete", false)

        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                openedVideo = intent.type?.startsWith("video/") == true ||
                    runCatching { contentResolver.getType(uri)?.startsWith("video/") == true }.getOrDefault(false)
                openedUri = uri
                openedTitle = uri.lastPathSegment ?: if (openedVideo) "Video" else "Photo"
            }
        } else if (!hasFullMediaAccess() && !hasSelectedMediaAccess() &&
            !prefs.getBoolean(MEDIA_ACCESS_REQUESTED, false)
        ) {
            requestMediaAccess()
        }

        setContent {
            NourPhotoTheme(dark = isDarkTheme) {
                val activeUri = openedUri
                if (openedVideo && activeUri != null) {
                    VideoViewerScreen(
                        uri = activeUri,
                        title = openedTitle,
                        lifecycle = lifecycle,
                        onBack = ::closeViewer,
                        onShare = { shareMedia(listOf(activeUri), "video/*") }
                    )
                } else if (viewerPhotos.isNotEmpty() || activeUri != null) {
                    PhotoViewerEditorScreen(
                        photos = viewerPhotos,
                        initialIndex = viewerInitialIndex,
                        fallbackUri = activeUri,
                        fallbackTitle = openedTitle,
                        repository = repository,
                        onBack = ::closeViewer,
                        onPhotoSaved = { reloadPhotos() },
                        onFileAction = { photo, action ->
                            if (action == PhotoFileAction.DELETE) requestDelete(listOf(photo))
                            else transfer = PhotoTransfer(photo, action)
                        }
                    )
                } else {
                    GalleryScreen(
                        photos = photos,
                        repository = repository,
                        favoriteIds = favoriteIds,
                        copiedCount = copiedPhotos.size,
                        isGridView = isGridView,
                        isDarkTheme = isDarkTheme,
                        onToggleViewMode = { isGridView = !isGridView },
                        onToggleTheme = { isDarkTheme = !isDarkTheme },
                        onManageMediaAccess = if (fullMediaAccess) null else ::manageMediaAccess,
                        onToggleFavorites = { ids ->
                            val allFav = ids.all { it in favoriteIds }
                            favoriteIds = if (allFav) favoriteIds - ids else favoriteIds + ids
                        },
                        onCopyPhotos = { items ->
                            copiedPhotos = items
                        },
                        onPastePhotosToFolder = { folder ->
                            val batch = copiedPhotos
                            if (batch.isEmpty()) return@GalleryScreen
                            lifecycleScope.launch {
                                var okCount = 0
                                batch.forEach { src ->
                                    if (repository.copyMediaToFolder(src, folder)) okCount++
                                }
                                Toast.makeText(
                                    this@MainActivity,
                                    if (okCount > 0) "Pasted $okCount item(s) to $folder" else "Paste failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (okCount > 0) reloadPhotos()
                            }
                        },
                        onSharePhotos = { items -> sharePhotos(items) },
                        onDeletePhotos = ::requestDelete,
                        onOpenPhoto = { item, list ->
                            val images = if (item.isVideo) emptyList() else list.filterNot { it.isVideo }
                            viewerPhotos = images
                            viewerInitialIndex = images.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                            openedUri = item.uri
                            openedTitle = item.displayName
                            openedVideo = item.isVideo
                        }
                    )
                }

                transfer?.let { request ->
                    PhotoFolderDialog(
                        action = request.action,
                        folders = photos.mapNotNull { it.relativePath },
                        sourceFolder = request.photo.relativePath,
                        onDismiss = { transfer = null },
                        onSelect = { destination ->
                            transfer = null
                            if (request.action == PhotoFileAction.MOVE) {
                                movePhoto(PendingMove(request.photo, destination))
                            } else {
                                lifecycleScope.launch {
                                    val copied = repository.copyMediaToPath(request.photo, destination)
                                    Toast.makeText(this@MainActivity, if (copied) "Photo copied" else "Copy failed",
                                        Toast.LENGTH_SHORT).show()
                                    if (copied) reloadPhotos()
                                }
                            }
                        }
                    )
                }

                if (pendingDeleteItems.isNotEmpty()) {
                    var checkDontAsk by remember(pendingDeleteItems) { mutableStateOf(false) }
                    val count = pendingDeleteItems.size
                    AlertDialog(
                        onDismissRequest = { pendingDeleteItems = emptyList() },
                        title = {
                            Text(
                                text = if (count == 1) {
                                    if (pendingDeleteItems.first().isVideo) "Delete video?" else "Delete photo?"
                                } else {
                                    "Delete $count items?"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Column {
                                Text(
                                    text = if (count == 1) {
                                        "Remove ${pendingDeleteItems.first().displayName} permanently from your device."
                                    } else {
                                        "Remove $count selected items permanently from your device."
                                    },
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.clickable { checkDontAsk = !checkDontAsk }
                                ) {
                                    Checkbox(
                                        checked = checkDontAsk,
                                        onCheckedChange = { checkDontAsk = it }
                                    )
                                    Text("Don't ask again", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (checkDontAsk) {
                                        dontAskDelete = true
                                        prefs.edit().putBoolean("dont_ask_delete", true).apply()
                                    }
                                    val toDelete = pendingDeleteItems
                                    pendingDeleteItems = emptyList()
                                    performDeletePhotos(toDelete)
                                }
                            ) {
                                Text("Delete", color = Color(0xFFFB7185), fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingDeleteItems = emptyList() }) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        repository.observeMedia(mediaObserver)
    }

    override fun onResume() {
        super.onResume()
        refreshMediaAccess()
        reloadPhotos()
    }

    override fun onStop() {
        repository.stopObservingMedia(mediaObserver)
        reloadJob?.cancel()
        super.onStop()
    }

    private fun closeViewer() {
        if (intent?.action == Intent.ACTION_VIEW && photos.isEmpty()) {
            finish()
        } else {
            viewerPhotos = emptyList()
            openedUri = null
            openedVideo = false
        }
    }

    private fun sharePhotos(items: List<PhotoItem>) {
        if (items.isEmpty()) return
        val mimeType = when {
            items.all { it.isVideo } -> "video/*"
            items.none { it.isVideo } -> "image/*"
            else -> "*/*"
        }
        shareMedia(items.map { it.uri }, mimeType)
    }

    private fun shareMedia(media: List<Uri>, mimeType: String) {
        val share = Intent(if (media.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            if (media.size == 1) putExtra(Intent.EXTRA_STREAM, media.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(media))
            clipData = ClipData.newRawUri("Media", media.first()).apply {
                media.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(share, "Share"))
    }

    private fun requestDelete(items: List<PhotoItem>) {
        if (items.isEmpty()) return
        if (dontAskDelete) performDeletePhotos(items) else pendingDeleteItems = items
    }

    private fun movePhoto(move: PendingMove, mayRequestAccess: Boolean = true) {
        lifecycleScope.launch {
            val moved = try {
                repository.movePhotoToPath(move.photo, move.destination)
            } catch (_: SecurityException) {
                if (mayRequestAccess && pendingMove == null) {
                    val request = runCatching {
                        MediaStore.createWriteRequest(contentResolver, listOf(move.photo.uri))
                    }.getOrNull()
                    if (request != null) {
                        pendingMove = move
                        moveRequestLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        return@launch
                    }
                }
                false
            }
            Toast.makeText(this@MainActivity, if (moved) "Photo moved" else "Move failed",
                Toast.LENGTH_SHORT).show()
            if (moved) reloadPhotos()
        }
    }

    /**
     * Deletes photos silently without Android's per-delete system dialog when MANAGE_MEDIA /
     * MANAGE_EXTERNAL_STORAGE is granted; falls back to MediaStore.createDeleteRequest only if needed.
     */
    private fun performDeletePhotos(items: List<PhotoItem>) {
        if (items.isEmpty()) return
        val remaining = mutableListOf<PhotoItem>()
        var deletedDirectly = 0
        for (item in items) {
            val ok = runCatching { repository.deletePhotoDirect(item) }.getOrDefault(false)
            if (ok) deletedDirectly++ else remaining += item
        }
        if (deletedDirectly > 0) {
            Toast.makeText(this, "Deleted $deletedDirectly item(s)", Toast.LENGTH_SHORT).show()
            if (openedUri != null) closeViewer()
            reloadPhotos()
        }
        if (remaining.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = runCatching { MediaStore.createDeleteRequest(contentResolver, remaining.map { it.uri }) }
                .getOrNull()
            if (request == null) {
                Toast.makeText(this, "Couldn’t request permission to delete the photo", Toast.LENGTH_SHORT).show()
            } else {
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }
        }
    }

    private fun libraryPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasFullMediaAccess() = libraryPermissions().all(::isGranted)

    private fun hasSelectedMediaAccess() =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

    private fun refreshMediaAccess() {
        fullMediaAccess = hasFullMediaAccess()
    }

    private fun requestMediaAccess() {
        val permissions = libraryPermissions().toMutableList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            permissions += Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        }
        prefs.edit().putBoolean(MEDIA_ACCESS_REQUESTED, true).apply()
        permLauncher.launch(permissions.toTypedArray())
    }

    private fun manageMediaAccess() {
        val missing = libraryPermissions().filterNot(::isGranted)
        val canAskAgain = !prefs.getBoolean(MEDIA_ACCESS_REQUESTED, false) ||
            hasSelectedMediaAccess() || missing.any(::shouldShowRequestPermissionRationale)
        if (canAskAgain) {
            requestMediaAccess()
        } else {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    private fun reloadPhotos(delayMs: Long = 0) {
        reloadJob?.cancel()
        reloadJob = lifecycleScope.launch {
            if (delayMs > 0) delay(delayMs)
            photos = repository.loadMedia()
        }
    }

    private companion object {
        const val MEDIA_ACCESS_REQUESTED = "requested_photo_video_access"
    }
}
