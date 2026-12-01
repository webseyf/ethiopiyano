package com.ethiopiyano.research.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ethiopiyano.research.data.local.DocumentEntity
import com.ethiopiyano.research.data.local.FolderEntity
import com.ethiopiyano.research.data.local.SyncStatus
import com.ethiopiyano.research.data.repository.SyncStateSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatTimestamp(ms: Long): String {
    val fmt = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())
    return fmt.format(Date(ms))
}

fun formatShortDate(ms: Long): String {
    val fmt = SimpleDateFormat("MMM d", Locale.getDefault())
    return fmt.format(Date(ms))
}

@Composable
fun SyncStatusBadge(
    syncState: SyncStateSummary,
    isLoggedIn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, label, tint) = when {
        syncState.isSyncing -> Triple(Icons.Outlined.Sync, "Syncing", MaterialTheme.colorScheme.primary)
        syncState.conflictCount > 0 -> Triple(Icons.Outlined.WarningAmber, "${syncState.conflictCount} conflict", MaterialTheme.colorScheme.error)
        !isLoggedIn -> Triple(Icons.Outlined.CloudOff, "Offline", MaterialTheme.colorScheme.onSurfaceVariant)
        syncState.lastError != null -> Triple(Icons.Outlined.SyncProblem, "Retry", MaterialTheme.colorScheme.error)
        syncState.pendingCount > 0 -> Triple(Icons.Outlined.CloudUpload, "${syncState.pendingCount}", MaterialTheme.colorScheme.tertiary)
        else -> Triple(Icons.Outlined.CloudDone, "Synced", MaterialTheme.colorScheme.primary)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(28.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun DocumentSummaryCard(
    document: DocumentEntity,
    folderName: String?,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = document.title.ifBlank { "Untitled Document" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (document.syncStatus == SyncStatus.CONFLICT) {
                    Icon(
                        Icons.Outlined.WarningAmber,
                        contentDescription = "Conflict",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (onToggleFavorite != null) {
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = if (document.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Favorite",
                            tint = if (document.isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (document.plainText.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = document.plainText.replace("\n", " "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!folderName.isNullOrBlank()) {
                    Text(folderName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = formatShortDate(document.updatedAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FolderPickerDialog(
    title: String,
    folders: List<FolderEntity>,
    excludeFolderId: String? = null,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val depthMap = computeFolderDepths(folders)
    val ordered = buildFlatOrderedFolders(folders).filter { it.id != excludeFolderId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item {
                    ListItem(
                        headlineContent = { Text("Root (No Folder)") },
                        leadingContent = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                        modifier = Modifier.clickable { onSelect(null) }
                    )
                }
                items(ordered, key = { it.id }) { folder ->
                    val depth = depthMap[folder.id] ?: 0
                    ListItem(
                        headlineContent = { Text(folder.name) },
                        leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                        modifier = Modifier
                            .padding(start = (depth * 16).dp)
                            .clickable { onSelect(folder.id) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun buildFlatOrderedFolders(folders: List<FolderEntity>): List<FolderEntity> {
    val byParent = folders.groupBy { it.parentId }
    val result = mutableListOf<FolderEntity>()
    fun dfs(parentId: String?) {
        val children = byParent[parentId].orEmpty()
            .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name })
        for (child in children) {
            result.add(child)
            dfs(child.id)
        }
    }
    dfs(null)
    return result
}

fun computeFolderDepths(folders: List<FolderEntity>): Map<String, Int> {
    val byId = folders.associateBy { it.id }
    val depths = mutableMapOf<String, Int>()
    for (f in folders) {
        var d = 0
        var curr = f.parentId
        val seen = mutableSetOf(f.id)
        while (curr != null && seen.add(curr)) {
            d++
            curr = byId[curr]?.parentId
        }
        depths[f.id] = d
    }
    return depths
}
