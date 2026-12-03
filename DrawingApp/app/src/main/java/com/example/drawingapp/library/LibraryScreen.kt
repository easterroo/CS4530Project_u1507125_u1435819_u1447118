package com.example.drawingapp.library

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.material3.TopAppBarDefaults.topAppBarColors
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.drawingapp.DrawingViewModelProvider
import com.example.drawingapp.auth.AuthViewModel

/**
 * Main library screen that allows you to add, edit, and delete drawings
 *
 * @param myVM ViewModel used to retrieve the drawings to display
 * @param authViewModel ViewModel used for user authentication
 * @param onOpenDrawing Calls the correct navigation path when clicked
 * @param onNewDrawing Calls the correct navigation to new drawing
 * @param onBackToSignIn Calls the correct navigation to go back to sign in page
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    myVM: LibraryViewModel = viewModel(),
    authViewModel: AuthViewModel = viewModel(factory = DrawingViewModelProvider.Factory),
    onOpenDrawing: (Int) -> Unit = {},
    onNewDrawing: () -> Unit = {},
    onBackToSignIn: () -> Unit = {}
) {
    val drawings by myVM.drawingsSnapshots.collectAsStateWithLifecycle()
    val syncedDrawingIds by myVM.syncedDrawingIds.collectAsStateWithLifecycle()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val syncError by myVM.syncErrorMessage.collectAsStateWithLifecycle()

    var menuOpen by rememberSaveable { mutableStateOf(false)}
    var accountMenuOpen by remember { mutableStateOf(false)}
    var section by rememberSaveable { mutableStateOf(LibrarySection.LOCAL) }
    val gallery by myVM.gallery.collectAsStateWithLifecycle()

    LaunchedEffect(section, authState.userEmail) { myVM.loadGallery(section) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) myVM.importImage(uri, context) }

    if (syncError != null) {
        AlertDialog(
            onDismissRequest = { myVM.clearSyncError() },
            title = { Text("Cloud Sync") },
            text = { Text(syncError ?: "") },
            confirmButton = {
                Button(onClick = { myVM.clearSyncError() }) { Text("OK") }
            }
        )
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = topAppBarColors(
                        containerColor = Color.LightGray
                    ),
                    navigationIcon = {
                        IconButton(onClick = { menuOpen = !menuOpen }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    title = { Text(section.title) },
                    actions = {
                        if (authState.isLoggedIn && !authState.userEmail.isNullOrBlank()) {
                            Box {
                                TextButton(onClick = { accountMenuOpen = true }) {
                                    Text(
                                        authState.userEmail ?: "",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "Account menu"
                                    )
                                }
                                DropdownMenu(
                                    expanded = accountMenuOpen,
                                    onDismissRequest = { accountMenuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Sign Out") },
                                        onClick = {
                                            accountMenuOpen = false
                                            onBackToSignIn()
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.LightGray)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onNewDrawing) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("New Drawing")
                    }
                }
            }
        }
    ) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            AnimatedVisibility(
                visible = menuOpen,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut()
            ) {
                LibrarySideMenu(
                    section = section,
                    loggedIn = authState.isLoggedIn,
                    onSelectSection = { section = it; menuOpen = false },
                    onImportImage = {
                        menuOpen = false
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onCloudSync = { menuOpen = false; myVM.syncCloudDrawings(context) }
                )
            }

            if (section == LibrarySection.LOCAL) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (menuOpen) 1 else 2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(drawings.entries.toList(), key = { entry -> entry.key }) { drawing ->
                        DrawingCard(
                            thumbnail = drawing.value.copy(),
                            title = myVM.getDrawing(drawing.key).title,
                            isSynced = syncedDrawingIds.contains(drawing.key),
                            onOpen = { onOpenDrawing(drawing.key) },
                            onDelete = { myVM.deleteDrawing(drawing.key, context) },
                            onExport = { myVM.exportDrawing(drawing.key, context) },
                            onShareByEmail = { email -> myVM.shareDrawingToEmail(drawing.key, email) },
                        )
                    }
                }
            } else {
                GalleryContent(
                    state = gallery,
                    columns = if (menuOpen) 1 else 2,
                    modifier = Modifier.weight(1f),
                    onRetry = { myVM.loadGallery(section) },
                    onImport = { item ->
                        myVM.importFromCloud(item, context) {
                            section = LibrarySection.LOCAL
                            Toast.makeText(context, "Imported to My Drawings", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onUnshare = if (section == LibrarySection.SHARED_BY_ME) {
                        { item -> myVM.unshareFromGallery(item) }
                    } else null,
                )
            }
        }
    }
}

/**
 * Left-side collapsable menu with menu actions. This makes the main top
 * bar less cluttered
 *
 * @param section The gallery type
 * @param loggedIn True if logged in, false if not
 * @param onSelectSection Updates gallery type when type changed
 * @param onImportImage Imports image from gallery into user's local library
 * @param onCloudSync Syncs user's drawing to cloud
 */
@Composable
private fun LibrarySideMenu(
    section: LibrarySection,
    loggedIn: Boolean,
    onSelectSection: (LibrarySection) -> Unit,
    onImportImage: () -> Unit,
    onCloudSync: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(200.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(8.dp)
    ) {
        NavigationDrawerItem(
            label = { Text("My Drawings") },
            icon = { Icon(Icons.Default.Home, contentDescription = null) },
            selected = section == LibrarySection.LOCAL,
            onClick = { onSelectSection(LibrarySection.LOCAL) }
        )
        if (loggedIn) {
            NavigationDrawerItem(
                label = { Text("My Cloud") },
                icon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                selected = section == LibrarySection.MY_CLOUD,
                onClick = { onSelectSection(LibrarySection.MY_CLOUD) }
            )
            NavigationDrawerItem(
                label = { Text("Shared by Me") },
                icon = { Icon(Icons.Default.Share, contentDescription = null) },
                selected = section == LibrarySection.SHARED_BY_ME,
                onClick = { onSelectSection(LibrarySection.SHARED_BY_ME) }
            )
            NavigationDrawerItem(
                label = { Text("Shared with Me") },
                icon = { Icon(Icons.Default.Person, contentDescription = null) },
                selected = section == LibrarySection.SHARED_WITH_ME,
                onClick = { onSelectSection(LibrarySection.SHARED_WITH_ME) }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        NavigationDrawerItem(
            label = { Text("Import Image") },
            icon = { Icon(Icons.Default.Image, contentDescription = null) },
            selected = false,
            onClick = onImportImage
        )
        if (loggedIn) {
            NavigationDrawerItem(
                label = { Text("Cloud Sync") },
                icon = { Icon(Icons.Default.CloudSync, contentDescription = null) },
                selected = false,
                onClick = onCloudSync
            )
        }
    }
}

/**
 * Holds the gallery items depending on section
 *
 * @param state Gallery state
 * @param columns Number of columns to display (this depends on whether the side menu is opened or not)
 * @param modifier Display modifier
 * @onRetry Retry sync if error occurs
 * @onImport Attempts importing image to library
 * @onUnshare Unshares drawings if in selected state
 */
@Composable
private fun GalleryContent(
    state: GalleryState,
    columns: Int,
    modifier: Modifier,
    onRetry: () -> Unit,
    onImport: (GalleryItem) -> Unit,
    onUnshare: ((GalleryItem) -> Unit)? = null
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            state.loading -> CircularProgressIndicator()
            state.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.error, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                Button(onClick = onRetry) { Text("Retry") }
            }
            state.items.isEmpty() -> Text("Nothing here yet.")
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.items, key = { it.key }) { item ->
                    GalleryCard(item, onImport = { onImport(item) }, onUnshare = onUnshare?.let { f -> {f(item)} })
                }
            }
        }
    }
}

/**
 * One item in the gallery
 * This changes depending on the gallery state
 *
 * @param item Item that is being displayed
 * @param onImport If importing is a possibility, drawings can be imported to library
 * @param onUnshare If unsharing is a possibility, drawings can be unshared
 */
@Composable
private fun GalleryCard(item: GalleryItem, onImport: () -> Unit, onUnshare: (() -> Unit)?) {
    var confirmUnshare by remember { mutableStateOf(false) }

    if (confirmUnshare && onUnshare != null) {
        AlertDialog(
            onDismissRequest = { confirmUnshare = false },
            title = { Text("Unshare Drawing") },
            text = { Text("Remove \"${item.title}\" from ${item.receiverEmail}'s view?") },
            confirmButton = {
                Button(onClick = { confirmUnshare = false; onUnshare() }) { Text("Unshare") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnshare = false }) { Text("Cancel") }
            }
        )
    }

    Column {
        Card(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Inside,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.isShared) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    ) {
                        Text(
                            "Shared",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        Text(
            item.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp)
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                item.subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Row {
            TextButton(onClick = onImport) { Text("Import") }
            if (onUnshare != null) {
                TextButton(onClick = { confirmUnshare = true }) { Text("Unshare") }
            }
        }
    }
}

/**
 * Helper method that creates a drawing card that is duplicated
 * on the library screen
 *
 * @param thumbnail Image to display on card
 * @param title The title of the drawing
 * @param isSynced Whether drawing is synced to cloud
 * @param onOpen When card is clicked, opens it up on the canvas
 * @param onDelete When "Delete" is selected from the menu, it is deleted
 */
@Composable
private fun DrawingCard(
    thumbnail: ImageBitmap,
    title: String,
    isSynced: Boolean = false,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onShareByEmail: (String) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    var shareDialogOpen by remember { mutableStateOf(false) }

    if (shareDialogOpen) {
        var emailInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { shareDialogOpen = false },
            title = { Text("Share Drawing") },
            text = {
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = { Text("Receiver Email") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onShareByEmail(emailInput)
                    shareDialogOpen = false
                }) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { shareDialogOpen = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Column {
        // Card with the selectable thumbnail and menu option
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .testTag("drawingCard")
                .clickable(onClick = onOpen)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = title,
                    contentScale = ContentScale.Inside,
                    modifier = Modifier.fillMaxSize()
                )
                if (isSynced) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = "Synced to Cloud",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(24.dp)
                    )
                }
                Box(Modifier.align(Alignment.TopEnd)) {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("dropdownMenu")
                    ) {
                        Text("⋮")
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Share by Email") },
                            onClick = {
                                menuOpen = false
                                shareDialogOpen = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export") },
                            onClick = {
                                menuOpen = false
                                onExport()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
        // Text showing the drawing's title
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .align(Alignment.CenterHorizontally)
        )
    }
}

/**
 * Creates a mutable copy of an ImageBitmap so modifications do not alter the cached original.
 */
fun ImageBitmap.copy(): ImageBitmap {
    val androidBitmap = this.asAndroidBitmap()
    val config = androidBitmap.config ?: Bitmap.Config.ARGB_8888
    return androidBitmap.copy(config, true).asImageBitmap()
}
