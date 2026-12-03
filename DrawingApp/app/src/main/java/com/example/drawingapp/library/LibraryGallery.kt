package com.example.drawingapp.library

enum class LibrarySection(val title: String) {
    LOCAL("My Drawings"),
    MY_CLOUD("My Cloud Images"),
    SHARED_BY_ME("Shared by Me"),
    SHARED_WITH_ME("Shared with Me")
}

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

data class GalleryState(
    val loading: Boolean = false,
    val items: List<GalleryItem> = emptyList(),
    val error: String? = null
)