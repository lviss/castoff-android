package org.castoff.control.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/** One stored image, as shown on the wallpapers screen's thumbnail grid. */
data class WallpaperImageUi(
    val id: String,
    /** The `GET /images/<id>` URL this image's bytes load from. */
    val url: String,
    /** Whether this image is currently tagged for idle-screen wallpaper rotation. */
    val wallpaper: Boolean,
)

/** UI-only snapshot of what the wallpapers screen shows; owned/updated by the caller. */
data class WallpapersUiState(
    val images: List<WallpaperImageUi> = emptyList(),
    /** Whether a `GET /images` listing is in flight. */
    val isLoading: Boolean = false,
    /** Feedback from a failed listing or a failed wallpaper-tag toggle. */
    val statusMessage: String? = null,
)

/**
 * The Wallpapers tab: every image the daemon has stored (`GET /images`, see
 * [org.castoff.control.upload.ImageUploadClient.list]), as a thumbnail grid
 * loaded straight from `GET /images/<id>`. A checkmark marks the images
 * currently tagged for idle-screen wallpaper rotation; tapping a thumbnail
 * toggles that tag via the daemon's `SetImageWallpaper` FCast opcode. Each
 * thumbnail's trash icon and the toolbar's "delete all" icon each confirm
 * with a dialog before calling [onDelete]/[onDeleteAll]. Unlike the play
 * queue, the daemon never pushes a change to this list on its own (no
 * upload/tag notification extension exists), so a manual refresh action is
 * offered alongside whatever automatic refresh the caller wires up (e.g. on
 * connect).
 */
@Composable
fun WallpapersScreen(
    state: WallpapersUiState,
    onRefresh: () -> Unit,
    onToggleWallpaper: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteAll by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "Wallpapers", style = MaterialTheme.typography.titleMedium)
            Row {
                IconButton(onClick = { pendingDeleteAll = true }, enabled = state.images.isNotEmpty()) {
                    Icon(imageVector = Icons.Filled.DeleteSweep, contentDescription = "Delete all")
                }
                IconButton(onClick = onRefresh) {
                    Icon(imageVector = Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            }
        }

        when {
            state.isLoading && state.images.isEmpty() -> Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            state.images.isEmpty() -> Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No images uploaded yet",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(state.images, key = { it.id }) { image ->
                    WallpaperTile(
                        image = image,
                        onClick = { onToggleWallpaper(image.id) },
                        onDeleteClick = { pendingDeleteId = image.id },
                    )
                }
            }
        }

        state.statusMessage?.let { message ->
            Text(text = message, style = MaterialTheme.typography.bodySmall)
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete this image?") },
            text = { Text("This removes it from the daemon's stored images.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(id)
                    pendingDeleteId = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) { Text("Cancel") }
            },
        )
    }

    if (pendingDeleteAll) {
        AlertDialog(
            onDismissRequest = { pendingDeleteAll = false },
            title = { Text("Delete all images?") },
            text = { Text("This removes every stored image from the daemon. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAll()
                    pendingDeleteAll = false
                }) { Text("Delete all") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAll = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * One thumbnail in the wallpapers grid, with a checkmark when
 * [WallpaperImageUi.wallpaper] is tagged on and a trash icon to delete it.
 */
@Composable
private fun WallpaperTile(
    image: WallpaperImageUi,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = image.url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (image.wallpaper) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Tagged for wallpaper rotation",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
        Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = "Delete",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .background(MaterialTheme.colorScheme.surface, CircleShape)
                .padding(2.dp)
                .clickable(onClick = onDeleteClick),
        )
    }
}
