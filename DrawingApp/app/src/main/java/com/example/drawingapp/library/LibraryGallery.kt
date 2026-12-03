package com.example.drawingapp.library

/**
 * Enum with different titles that are used depending on selected Gallery
 *
 * @param title The title displayed in the library
 */
enum class LibrarySection(val title: String) {
    LOCAL("My Drawings"),
    MY_CLOUD("My Cloud Images"),
    SHARED_BY_ME("Shared by Me"),
    SHARED_WITH_ME("Shared with Me")
}

/**
 * One item in the gallery, usually a drawing card
 */
data class GalleryItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val isShared: Boolean,
    val width: Float,
    val height: Float,
    val drawingId: Int = 0,
    val receiverEmail: String = ""
)

/**
 * UI state with loading state, items, and errors if any
 */
data class GalleryState(
    val loading: Boolean = false,
    val items: List<GalleryItem> = emptyList(),
    val error: String? = null
)