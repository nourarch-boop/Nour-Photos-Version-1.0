package com.nour.photo.data

import android.app.WallpaperManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.database.ContentObserver
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class PhotoItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val albumName: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val mimeType: String,
    val durationMs: Long?,
    val relativePath: String?
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val formattedDuration: String get() {
        val seconds = durationMs?.div(1000L) ?: return ""
        val minutes = seconds / 60L
        return if (minutes < 60L) {
            String.format(Locale.US, "%d:%02d", minutes, seconds % 60L)
        } else {
            String.format(Locale.US, "%d:%02d:%02d", minutes / 60L, minutes % 60L, seconds % 60L)
        }
    }
    val formattedSize: String get() = when {
        sizeBytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", sizeBytes / 1_000_000.0)
        sizeBytes >= 1_000L -> String.format(Locale.US, "%.0f KB", sizeBytes / 1_000.0)
        else -> "$sizeBytes B"
    }
    val formattedDate: String get() = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(dateAddedSec * 1000L))
    val formattedDimensions: String get() = if (width > 0 && height > 0) "${width}×${height}" else ""
}

enum class PhotoFilterPreset(val label: String) {
    ORIGINAL("Original"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    BW("B&W"),
    CINEMA("Cinema"),
    VINTAGE("Vintage"),
    FADE("Fade")
}

enum class CropAspect(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f),
    WALLPAPER("9:16", 9f / 16f)
}

@Immutable
data class PhotoCrop(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    fun centeredAtAspect(ratio: Float): PhotoCrop {
        val croppedWidth = (height * ratio).toInt().coerceIn(1, width)
        val croppedHeight = (width / ratio).toInt().coerceIn(1, height)
        val x = left + (width - croppedWidth) / 2
        val y = top + (height - croppedHeight) / 2
        return PhotoCrop(x, y, x + croppedWidth, y + croppedHeight)
    }
}

@Immutable
data class PhotoEditState(
    val brightness: Float = 0.5f,  // 0..1 -> -100..+100
    val contrast: Float = 0.5f,    // 0..1 -> 0.5..1.5
    val saturation: Float = 0.5f,  // 0..1 -> 0.0..2.0
    val warmth: Float = 0.5f,      // 0..1 -> cool..warm
    val rotationDeg: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val filter: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    val cropAspect: CropAspect = CropAspect.ORIGINAL,
    val cropFrame: PhotoCrop? = null
) {
    fun cropBounds(width: Int, height: Int): PhotoCrop {
        val frame = cropFrame ?: PhotoCrop(0, 0, width, height)
        val ratio = cropAspect.ratio ?: return frame
        return frame.centeredAtAspect(if (rotationDeg % 180 == 0) ratio else 1f / ratio)
    }
}

class PhotoRepository(private val context: Context) {

    private val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    private val resolver = context.contentResolver
    private val thumbCache = LruCache<Pair<Uri, Long>, Bitmap>(160)

    fun observeMedia(observer: ContentObserver) {
        resolver.registerContentObserver(images, true, observer)
        resolver.registerContentObserver(videos, true, observer)
    }

    fun stopObservingMedia(observer: ContentObserver) = resolver.unregisterContentObserver(observer)

    suspend fun loadMedia(): List<PhotoItem> = withContext(Dispatchers.IO) {
        (loadCollection(images, video = false) + loadCollection(videos, video = true))
            .sortedWith(compareByDescending<PhotoItem> { it.dateAddedSec }.thenByDescending { it.id })
    }

    private suspend fun loadCollection(collection: Uri, video: Boolean): List<PhotoItem> {
        val projection = buildList {
            addAll(listOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.RELATIVE_PATH
            ))
            if (video) add(MediaStore.Video.VideoColumns.DURATION)
        }.toTypedArray()
        return try {
            resolver.query(collection, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        val rowId = cursor.getLong(0)
                        add(PhotoItem(
                            id = if (video) -rowId else rowId,
                            uri = ContentUris.withAppendedId(collection, rowId),
                            displayName = cursor.getString(1) ?: if (video) "Video" else "Photo",
                            albumName = cursor.getString(2) ?: "Other",
                            sizeBytes = cursor.getLong(3),
                            width = cursor.getInt(4),
                            height = cursor.getInt(5),
                            dateAddedSec = cursor.getLong(6),
                            dateModifiedSec = cursor.getLong(7),
                            mimeType = cursor.getString(8) ?: if (video) "video/*" else "image/*",
                            durationMs = if (video && !cursor.isNull(10)) cursor.getLong(10) else null,
                            relativePath = cursor.getString(9)
                        ))
                    }
                }
            }.orEmpty()
        } catch (_: SecurityException) {
            // Access may change while the app is open and differ between images and videos.
            emptyList()
        }
    }

    suspend fun loadThumbnail(item: PhotoItem): Bitmap? = withContext(Dispatchers.IO) {
        val key = item.uri to item.dateModifiedSec
        thumbCache.get(key)?.let { return@withContext it }
        val bmp = runCatching {
            resolver.loadThumbnail(item.uri, Size(320, 320), null)
        }.getOrNull()
        if (bmp != null) thumbCache.put(key, bmp)
        bmp
    }

    suspend fun loadFullBitmap(uri: Uri, maxDim: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decOpts) }
        }.getOrNull()
    }

    fun buildColorMatrix(edit: PhotoEditState): ColorMatrix {
        val cm = ColorMatrix()

        // 1. Filter preset base
        when (edit.filter) {
            PhotoFilterPreset.ORIGINAL -> Unit
            PhotoFilterPreset.VIVID -> cm.setSaturation(1.45f)
            PhotoFilterPreset.WARM -> cm.postConcat(ColorMatrix(floatArrayOf(
                1.12f, 0f, 0f, 0f, 10f,
                0f, 1.04f, 0f, 0f, 4f,
                0f, 0f, 0.88f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            )))
            PhotoFilterPreset.COOL -> cm.postConcat(ColorMatrix(floatArrayOf(
                0.88f, 0f, 0f, 0f, -6f,
                0f, 1.02f, 0f, 0f, 2f,
                0f, 0f, 1.15f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            )))
            PhotoFilterPreset.BW -> cm.setSaturation(0f)
            PhotoFilterPreset.CINEMA -> {
                cm.setSaturation(0.82f)
                cm.postConcat(ColorMatrix(floatArrayOf(
                    1.15f, 0f, 0f, 0f, -8f,
                    0f, 1.08f, 0f, 0f, -4f,
                    0f, 0f, 1.18f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            PhotoFilterPreset.VINTAGE -> {
                cm.setSaturation(0.75f)
                cm.postConcat(ColorMatrix(floatArrayOf(
                    1.08f, 0.08f, 0f, 0f, 12f,
                    0.04f, 1.00f, 0.02f, 0f, 6f,
                    0f, 0.04f, 0.84f, 0f, 4f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            PhotoFilterPreset.FADE -> cm.postConcat(ColorMatrix(floatArrayOf(
                0.90f, 0f, 0f, 0f, 24f,
                0f, 0.90f, 0f, 0f, 24f,
                0f, 0f, 0.92f, 0f, 26f,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 2. Saturation knob (0..2)
        val satMatrix = ColorMatrix().apply { setSaturation(edit.saturation * 2f) }
        cm.postConcat(satMatrix)

        // 3. Contrast & Brightness knobs
        val contrast = 0.5f + edit.contrast // 0.5..1.5
        val brightness = (edit.brightness - 0.5f) * 180f // -90..+90
        val offset = (-0.5f * contrast + 0.5f) * 255f + brightness
        cm.postConcat(ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, offset,
            0f, contrast, 0f, 0f, offset,
            0f, 0f, contrast, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )))

        // 4. Warmth knob (-1..+1)
        val w = (edit.warmth - 0.5f) * 2f
        if (kotlin.math.abs(w) > 0.02f) {
            cm.postConcat(ColorMatrix(floatArrayOf(
                1f + w * 0.14f, 0f, 0f, 0f, w * 14f,
                0f, 1f + w * 0.03f, 0f, 0f, 0f,
                0f, 0f, 1f - w * 0.14f, 0f, -w * 14f,
                0f, 0f, 0f, 1f, 0f
            )))
        }
        return cm
    }

    fun renderEditedBitmap(src: Bitmap, edit: PhotoEditState): Bitmap {
        val crop = edit.cropBounds(src.width, src.height)
        val m = Matrix().apply {
            postScale(if (edit.flipHorizontal) -1f else 1f, if (edit.flipVertical) -1f else 1f)
            postRotate(edit.rotationDeg.toFloat())
        }
        val transformed = Bitmap.createBitmap(src, crop.left, crop.top, crop.width, crop.height, m, true)

        val out = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(edit))
        }
        canvas.drawBitmap(transformed, 0f, 0f, paint)
        return out
    }

    suspend fun saveEditedCopy(src: Bitmap, edit: PhotoEditState, baseName: String): Boolean = withContext(Dispatchers.IO) {
        var pendingUri: Uri? = null
        runCatching {
            val edited = renderEditedBitmap(src, edit)
            val suffix = if (edit.cropFrame != null || edit.cropAspect != CropAspect.ORIGINAL) "crop" else "nour"
            val cleanName = "${baseName.substringBeforeLast('.')}_${suffix}_${System.currentTimeMillis()}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, cleanName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Nour Photo")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val outUri = resolver.insert(images, values) ?: return@runCatching false
            pendingUri = outUri
            check(resolver.openOutputStream(outUri)?.use { stream ->
                edited.compress(Bitmap.CompressFormat.JPEG, 94, stream)
            } == true)
            check(resolver.update(outUri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) > 0)
            pendingUri = null
            true
        }.getOrElse {
            pendingUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
            false
        }
    }

    suspend fun setAsWallpaper(src: Bitmap, edit: PhotoEditState, flags: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val edited = renderEditedBitmap(src, edit)
            val wm = WallpaperManager.getInstance(context)
            wm.setBitmap(edited, null, true, flags)
            true
        }.getOrDefault(false)
    }

    suspend fun copyMediaToFolder(item: PhotoItem, targetFolder: String): Boolean {
        val folder = if (targetFolder == "All" || targetFolder == "Favorites") "Nour Photo" else targetFolder
        val directory = if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        return copyMediaToPath(item, "$directory/$folder/")
    }

    suspend fun copyMediaToPath(item: PhotoItem, relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val base = item.displayName.substringBeforeLast('.')
        val extension = item.displayName.substringAfterLast('.', "").takeIf { it.isNotBlank() }
        val name = "${base}_copy_${System.currentTimeMillis()}" + (extension?.let { ".$it" } ?: "")
        val collection = if (item.isVideo) videos else images
        var copy: Uri? = null
        var published = false
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                if (!item.mimeType.endsWith("/*")) put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return@withContext false
            copy = uri
            val input = resolver.openInputStream(item.uri) ?: return@withContext false
            input.use { source ->
                val output = resolver.openOutputStream(uri) ?: return@withContext false
                output.use { source.copyTo(it) }
            }
            coroutineContext.ensureActive()
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            published = resolver.update(uri, ready, null, null) > 0
            published
        } catch (_: java.io.IOException) {
            false
        } catch (_: SecurityException) {
            false
        } finally {
            if (!published) copy?.let { runCatching { resolver.delete(it, null, null) } }
        }
    }

    // Let Android request write access for photos created by another app.
    suspend fun movePhotoToPath(item: PhotoItem, relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath) }
        try {
            resolver.update(item.uri, values, null, null) > 0
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /** Deletes a photo via ContentResolver (returns PendingIntent sender if Android 11+ requires user confirmation). */
    fun deletePhotoDirect(item: PhotoItem): Boolean = runCatching {
        context.contentResolver.delete(item.uri, null, null) > 0
    }.getOrDefault(false)
}
