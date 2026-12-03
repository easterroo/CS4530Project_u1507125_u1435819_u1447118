package com.example.drawingapp.library

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.drawingapp.DrawingCanvas
import com.example.drawingapp.auth.AuthRepository
import com.example.drawingapp.cloud.CloudDrawingRepository
import com.example.drawingapp.data.DrawingData
import com.example.drawingapp.data.DrawingRepository
import com.example.drawingapp.drawStrokes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ViewModel representing the drawings that are displayed in the library screen
 */
class LibraryViewModel(
    private val repository: DrawingRepository,
    private val application: Application? = null,
    val authRepository: AuthRepository = AuthRepository(),
    private val cloudDrawingRepository: CloudDrawingRepository = CloudDrawingRepository()
) : ViewModel()
{
    private val _drawings = MutableStateFlow<Map<Int, ImageBitmap>>(emptyMap())
    val drawingsSnapshots : StateFlow<Map<Int, ImageBitmap>> = _drawings.asStateFlow()

    private val _drawingsData = MutableStateFlow<Map<Int, DrawingData>>(emptyMap())

    private val _syncedDrawingIds = MutableStateFlow<Set<Int>>(emptySet())
    val syncedDrawingIds: StateFlow<Set<Int>> = _syncedDrawingIds.asStateFlow()

    private val _syncErrorMessage = MutableStateFlow<String?>(null)
    val syncErrorMessage: StateFlow<String?> = _syncErrorMessage.asStateFlow()
    private val _gallery = MutableStateFlow(GalleryState())
    val gallery: StateFlow<GalleryState> = _gallery.asStateFlow()

    private val _ownerId = MutableStateFlow("")
    private val currentOwner get() = authRepository.currentUserId ?: ""

    init {
        viewModelScope.launch {
            combine(repository.allDrawings, _ownerId) { list, owner ->
                list.filter { it.ownerId == owner }
            }.collect { dataList ->
                val imagesMap = mutableMapOf<Int, ImageBitmap>()
                val dataMap = mutableMapOf<Int, DrawingData>()
                dataList.forEach { data ->
                    dataMap[data.id] = data
                    val loaded = getImage(data.filePath, application)
                    if (loaded != null) {
                        imagesMap[data.id] = loaded
                    }
                }
                _drawingsData.value = dataMap
                _drawings.value = imagesMap
            }
        }
    }

    fun refreshOwner() {
        _ownerId.value = currentOwner
    }

    fun clearSyncError() {
        _syncErrorMessage.value = null
    }

    fun getDrawing(id: Int): DrawingData {
        return _drawingsData.value[id] ?: DrawingData(id = id)
    }

    private fun getImage(filePath: String, context: Context? = null): ImageBitmap? {
        if (filePath.isBlank()) return null
        try {
            val file = File(filePath)
            if (file.exists()) {
                val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                if (bitmap != null) {
                    return bitmap.asImageBitmap()
                }
            }
            val ctx = context ?: application
            if (ctx != null) {
                val uri = filePath.toUri()
                ctx.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val bitmap = BitmapFactory.decodeStream(inputStream)
                    if (bitmap != null) {
                        return bitmap.asImageBitmap()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return null
    }

    /** Saves drawing as a new one if ID doesn't exist or updates an existing one */
    fun saveDrawing(
        data: DrawingData,
        drawing: DrawingCanvas,
        backgroundImage: ImageBitmap? = null,
        context: Context?
    ) {
        viewModelScope.launch {
            val existing = if (data.id != 0) repository.getDrawing(data.id) else null

            val existingImage = if (backgroundImage != null && backgroundImage.width > 1 && backgroundImage.height > 1) {
                backgroundImage
            } else if (existing != null && existing.filePath.isNotBlank()) {
                getImage(existing.filePath, context ?: application)
            } else {
                null
            }

            var finalUriString = ""

            if (context != null) {
                val width = when {
                    drawing.width > 1f -> drawing.width.toInt()
                    else -> 1000
                }
                val height = when {
                    drawing.height > 1f -> drawing.height.toInt()
                    else -> 1000
                }

                val imageBitmap = ImageBitmap(width, height)
                val canvas = Canvas(imageBitmap)
                val drawScope = CanvasDrawScope()
                drawScope.draw(
                    density = Density(1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = canvas,
                    size = Size(width.toFloat(), height.toFloat())
                ) {
                    drawRect(color = Color.White)
                    if (existingImage != null) {
                        drawImage(
                            image = existingImage,
                            dstSize = IntSize(width, height)
                        )
                    }
                    drawStrokes(drawing.strokes)
                }

                val bitmap = imageBitmap.asAndroidBitmap()

                val imagesDir = File(context.filesDir, "drawings").apply { mkdirs() }
                val imageFile = File(imagesDir, "drawing_${System.currentTimeMillis()}.png")
                try {
                    imageFile.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    finalUriString = imageFile.absolutePath
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            val savedId: Int
            if (existing != null) {
                savedId = data.id
                if (finalUriString.isNotEmpty()) {
                    if (existing.filePath.isNotEmpty() && existing.filePath != finalUriString) {
                        try {
                            File(existing.filePath).delete()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    repository.updateFilePath(finalUriString, data.id)
                }
                repository.updateTitle(data.title, data.id)
                repository.updateWidth(drawing.width, data.id)
                repository.updateHeight(drawing.height, data.id)
            } else {
                val newDrawingData = DrawingData(
                    title = if (data.title.isNotBlank()) data.title else "Untitled Drawing",
                    width = drawing.width,
                    height = drawing.height,
                    filePath = finalUriString,
                    ownerId = currentOwner
                )
                savedId = repository.addDrawing(newDrawingData).toInt()
            }

            // Cloud Backup & Sync: automatically upload saved drawing to Firebase Storage + Firestore if logged in
            val userId = authRepository.currentUserId
            if (userId != null && finalUriString.isNotEmpty()) {
                val imageFile = File(finalUriString)
                if (imageFile.exists()) {
                    val uploadResult = cloudDrawingRepository.uploadDrawing(
                        userId = userId,
                        drawingId = savedId,
                        title = if (data.title.isNotBlank()) data.title else "Untitled Drawing",
                        width = drawing.width,
                        height = drawing.height,
                        imageFile = imageFile
                    )
                    uploadResult.onSuccess {
                        _syncedDrawingIds.value = _syncedDrawingIds.value + savedId
                    }.onFailure { exception ->
                        val msg = exception.localizedMessage ?: exception.message ?: "Upload failed"
                        if (msg.contains("terminated the upload session", ignoreCase = true) ||
                            msg.contains("PERMISSION_DENIED", ignoreCase = true) ||
                            msg.contains("permission", ignoreCase = true) ||
                            msg.contains("not authorized", ignoreCase = true)
                        ) {
                            _syncErrorMessage.value = "Firebase Storage Error: Upload session terminated. Please check Firebase Storage security rules in Firebase Console."
                        } else {
                            _syncErrorMessage.value = "Cloud upload failed: $msg"
                        }
                    }
                }
            }
        }
    }

    /** Sync drawings uploaded by current authenticated user from cloud */
    fun syncCloudDrawings(context: Context) {
        val userId = authRepository.currentUserId
        if (userId == null) {
            _syncErrorMessage.value = "Please sign in to sync drawings to the cloud."
            return
        }

        _ownerId.value = userId

        viewModelScope.launch(Dispatchers.IO) {
            _syncErrorMessage.value = null

            // 1. Upload local drawings to cloud if not already synced
            val localDrawings = _drawingsData.value.values.filter { it.ownerId == userId }
            for (drawing in localDrawings) {
                if (drawing.filePath.isNotBlank()) {
                    val file = File(drawing.filePath)
                    if (file.exists()) {
                        val uploadResult = cloudDrawingRepository.uploadDrawing(
                            userId = userId,
                            drawingId = drawing.id,
                            title = drawing.title,
                            width = drawing.width,
                            height = drawing.height,
                            imageFile = file
                        )
                        uploadResult.onSuccess {
                            _syncedDrawingIds.value = _syncedDrawingIds.value + drawing.id
                        }.onFailure { exception ->
                            val msg = exception.localizedMessage ?: exception.message ?: "Permission denied"
                            if (msg.contains("terminated the upload session", ignoreCase = true) ||
                                msg.contains("PERMISSION_DENIED", ignoreCase = true) ||
                                msg.contains("permission", ignoreCase = true) ||
                                msg.contains("not authorized", ignoreCase = true)
                            ) {
                                _syncErrorMessage.value = "Firebase Security Error: Upload session terminated or permission denied. Please configure Firebase Storage security rules in Firebase Console."
                            } else {
                                _syncErrorMessage.value = "Upload error: $msg"
                            }
                        }
                    }
                }
            }

            // 2. Fetch user's drawings from cloud and download any missing local drawings
            val result = cloudDrawingRepository.fetchUserDrawings(userId)
            result.onSuccess { cloudDrawings ->
                val syncedIds = cloudDrawings.map { it.drawingId }.toSet()
                _syncedDrawingIds.value = _syncedDrawingIds.value + syncedIds

                val dir = File(context.filesDir, "drawings").apply { mkdirs() }
                cloudDrawings.forEach { cloudData ->
                    val localFile = File(dir, "cloud_drawing_${cloudData.drawingId}_${cloudData.timestamp}.png")
                    if (!localFile.exists() && cloudData.imageUrl.isNotBlank()) {
                        cloudDrawingRepository.downloadImageToFile(cloudData.imageUrl, localFile)
                    }
                    if (localFile.exists()) {
                        val existing = repository.getDrawing(cloudData.drawingId)
                        if (existing == null) {
                            repository.addDrawing(
                                DrawingData(
                                    id = cloudData.drawingId,
                                    ownerId = userId,
                                    title = cloudData.title,
                                    width = cloudData.width,
                                    height = cloudData.height,
                                    filePath = localFile.absolutePath
                                )
                            )
                        } else if (existing.ownerId == userId){
                            repository.updateTitle(cloudData.title, cloudData.drawingId)
                            repository.updateFilePath(localFile.absolutePath, cloudData.drawingId)
                        }
                    }
                }
            }.onFailure { exception ->
                val msg = exception.localizedMessage ?: "Permission denied"
                if (msg.contains("PERMISSION_DENIED", ignoreCase = true) || msg.contains("permission", ignoreCase = true)) {
                    _syncErrorMessage.value = "Firebase Security Error: Permission denied when accessing Firestore. Please update your Firestore security rules in Firebase Console."
                } else {
                    _syncErrorMessage.value = "Cloud sync error: $msg"
                }
            }
        }
    }

    /** Deleted drawing */
    fun deleteDrawing(id: Int, context: Context?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val drawing = repository.getDrawing(id)
                if (drawing != null && drawing.filePath.isNotBlank()) {
                    try {
                        File(drawing.filePath).delete()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
            _syncedDrawingIds.value = _syncedDrawingIds.value - id
            repository.removeDrawing(id)
        }
    }

    fun shareDrawingToEmail(id: Int, receiverEmail: String) {
        val userId = authRepository.currentUserId
        if (userId == null) {
            _syncErrorMessage.value = "Please sign in to share drawings."
            return
        }
        viewModelScope.launch {
            val drawing = repository.getDrawing(id) ?: run {
                _syncErrorMessage.value = "Could not share: drawing not found."
                return@launch
            }
            val file = File(drawing.filePath)
            if (!file.exists()) {
                _syncErrorMessage.value = "Could not share: drawing file is missing. Try saving it first."
                return@launch
            }
            val uploadResult = cloudDrawingRepository.uploadDrawing(
                userId = userId,
                drawingId = id,
                title = drawing.title,
                width = drawing.width,
                height = drawing.height,
                imageFile = file
            )
            uploadResult.onSuccess { cloudData ->
                val result = cloudDrawingRepository.shareDrawing(
                    senderId = userId,
                    drawingId = id,
                    receiverEmail = receiverEmail,
                    imageUrl = cloudData.imageUrl,
                    title = drawing.title,
                    width = drawing.width,
                    height = drawing.height
                )
                result.onFailure { exception ->
                    _syncErrorMessage.value = "Failed to share drawing: ${exception.localizedMessage}"
                }
            }.onFailure { exception ->
                _syncErrorMessage.value = "Failed to upload drawing for sharing: ${exception.localizedMessage}"
            }
        }
    }

    fun exportDrawing(id: Int, context: Context) {
        viewModelScope.launch {
            val fetchedDrawing = repository.getDrawing(id) ?: return@launch
            val file = File(fetchedDrawing.filePath)
            if (!file.exists()) return@launch
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Export drawing"))
        }
    }

    fun importImage(uri: Uri, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // 1. Read just the dimensions
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@launch

                // 2. Decode downsampled to avoid out-of-memory on big photos
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1000) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val source = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: return@launch

                // 3. Scale so the longest side is 1000
                val scale = 1000f / maxOf(source.width, source.height)
                val w = (source.width * scale).toInt().coerceAtLeast(1)
                val h = (source.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(source, w, h, true)
                // 4. Flatten onto white (handles transparent PNGs) and save
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(out).apply {
                    drawColor(android.graphics.Color.WHITE)
                    drawBitmap(scaled, 0f, 0f, null)
                }
                val dir = File(context.filesDir, "drawings").apply { mkdirs() }
                val file = File(dir, "drawing_${System.currentTimeMillis()}.png")
                file.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }

                repository.addDrawing(
                    DrawingData(
                        title = "Imported Image",
                        width = w.toFloat(),
                        height = h.toFloat(),
                        filePath = file.absolutePath,
                        ownerId = currentOwner
                    )
                )
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun loadGallery(section: LibrarySection) {
        if (section == LibrarySection.LOCAL) return
        val userId = authRepository.currentUserId
        val email = authRepository.currentUserEmail?.trim()?.lowercase()
        if (userId == null || email == null) {
            _gallery.value = GalleryState(error = "Please sign in to view cloud images.")
            return
        }

        viewModelScope.launch {
            _gallery.value = GalleryState(loading = true)
            val failure = { e: Throwable ->
                GalleryState(error = e.localizedMessage ?: "Could not load images. Check your connection.")
            }

            _gallery.value = when (section) {
                LibrarySection.MY_CLOUD -> {
                    val sharedIds = cloudDrawingRepository.fetchSharedByMe(userId)
                        .getOrNull().orEmpty().map { it.drawingId }.toSet()
                    cloudDrawingRepository.fetchUserDrawings(userId).fold(
                        onSuccess = { list ->
                            GalleryState(items = list.sortedByDescending { it.timestamp }.map {
                                GalleryItem(it.docId, it.title, "", it.imageUrl,
                                    it.drawingId in sharedIds, it.width, it.height)
                            })
                        },
                        onFailure = failure
                    )
                }
                LibrarySection.SHARED_BY_ME -> cloudDrawingRepository.fetchSharedByMe(userId).fold(
                    onSuccess = { list ->
                        GalleryState(items = list.sortedByDescending { it.timestamp }.map {
                            GalleryItem(it.docId, it.title, "To: ${it.receiverEmail}", it.imageUrl,
                                true, it.width, it.height,
                                drawingId = it.drawingId, receiverEmail = it.receiverEmail
                            )
                        })
                    },
                    onFailure = failure
                )
                LibrarySection.SHARED_WITH_ME -> cloudDrawingRepository.fetchSharedDrawings(email).fold(
                    onSuccess = { list ->
                        GalleryState(items = list.sortedByDescending { it.timestamp }.map {
                            GalleryItem(it.docId, it.title, "Shared with you", it.imageUrl,
                                true, it.width, it.height)
                        })
                    },
                    onFailure = failure
                )
                LibrarySection.LOCAL -> GalleryState()
            }
        }
    }

    fun unshareFromGallery(item: GalleryItem) {
        val userId = authRepository.currentUserId ?: return
        viewModelScope.launch {
            cloudDrawingRepository.unshareDrawing(userId, item.drawingId, item.receiverEmail)
                .onSuccess { loadGallery(LibrarySection.SHARED_BY_ME) }   // refresh the list
                .onFailure { _syncErrorMessage.value = "Failed to unshare drawing: ${it.localizedMessage}" }
        }
    }

    fun importFromCloud(item: GalleryItem, context: Context, onDone: () -> Unit) {
        val userId = authRepository.currentUserId ?: return
        viewModelScope.launch {
            val dir = File(context.filesDir, "drawings").apply { mkdirs() }
            val file = File(dir, "drawing_${System.currentTimeMillis()}.png")
            cloudDrawingRepository.downloadImageToFile(item.imageUrl, file)
                .onSuccess {
                    if (file.exists() && file.length() > 0) {
                        repository.addDrawing(
                            DrawingData(
                                title = item.title,
                                width = item.width,
                                height = item.height,
                                filePath = file.absolutePath,
                                ownerId = userId
                            )
                        )
                        onDone()
                    } else {
                        _syncErrorMessage.value = "Import failed: image could not be downloaded."
                    }
                }
                .onFailure { _syncErrorMessage.value = "Import failed: ${it.localizedMessage}" }
        }
    }
}
