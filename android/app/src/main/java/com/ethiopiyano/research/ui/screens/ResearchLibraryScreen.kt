package com.ethiopiyano.research.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ethiopiyano.research.data.local.DocumentEntity
import com.ethiopiyano.research.data.local.FolderEntity
import com.ethiopiyano.research.data.local.ResearchSection
import com.ethiopiyano.research.data.repository.ResearchRepository
import com.ethiopiyano.research.data.repository.SyncStateSummary
import com.ethiopiyano.research.export.BackupManager
import com.ethiopiyano.research.ui.components.*
import kotlinx.coroutines.launch

private sealed class SectionTreeRow {
    data class FolderRow(val folder: FolderEntity, val depth: Int, val docCount: Int) : SectionTreeRow()
    data class DocumentRow(val document: DocumentEntity, val depth: Int) : SectionTreeRow()
}

@Composable
fun ResearchLibraryScreen(
    section: ResearchSection,
    repository: ResearchRepository,
    backupManager: BackupManager,
    syncState: SyncStateSummary,
    isLoggedIn: Boolean,
    onShareZip: (java.io.File, String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onCreateDocumentInFolder: (String?) -> Unit,
    onSyncNow: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val folders by repository.observeFolders(section).collectAsState(initial = emptyList())
    val docsWithTags by repository.observeDocumentsWithTags(section).collectAsState(initial = emptyList())
    val docs = remember(docsWithTags) { docsWithTags.map { it.document } }
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    var searchQuery by remember(section) { mutableStateOf("") }
    var favoritesOnly by remember(section) { mutableStateOf(false) }

    val searchResults by remember(section, searchQuery) {
        if (searchQuery.isBlank()) kotlinx.coroutines.flow.flowOf(emptyList())
        else repository.searchInSection(section, searchQuery)
    }.collectAsState(initial = emptyList())

    var showNewFolderParent by remember { mutableStateOf<FolderEntity?>(null) }
    var showCreateRootFolder by remember { mutableStateOf(false) }
    var folderToRename by remember { mutableStateOf<FolderEntity?>(null) }
    var folderToMove by remember { mutableStateOf<FolderEntity?>(null) }
    var folderToDelete by remember { mutableStateOf<FolderEntity?>(null) }
    var docToMove by remember { mutableStateOf<DocumentEntity?>(null) }
    var docToDelete by remember { mutableStateOf<DocumentEntity?>(null) }

    val treeRows = remember(folders, docs) {
        val byParent = folders.groupBy { it.parentId }
        val docsByFolder = docs.groupBy { it.folderId }
        val rows = mutableListOf<SectionTreeRow>()

        fun visit(parentId: String?, depth: Int) {
            val children = byParent[parentId].orEmpty()
                .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name })
            for (folder in children) {
                val folderDocs = docsByFolder[folder.id].orEmpty()
                rows.add(SectionTreeRow.FolderRow(folder, depth, folderDocs.size))
                if (folder.isExpanded) {
                    visit(folder.id, depth + 1)
                    folderDocs.sortedByDescending { it.updatedAt }.forEach { doc ->
                        rows.add(SectionTreeRow.DocumentRow(doc, depth + 1))
                    }
                }
            }
        }
        visit(null, 0)
        docsByFolder[null].orEmpty().sortedByDescending { it.updatedAt }.forEach { doc ->
            rows.add(SectionTreeRow.DocumentRow(doc, 0))
        }
        rows
    }

    val sectionTitle = if (section == ResearchSection.CHRISTIAN) "Christian" else "Islam"

    Column(modifier = Modifier.fillMaxSize()) {
        // Compact Top Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = sectionTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    SyncStatusBadge(
                        syncState = syncState,
                        isLoggedIn = isLoggedIn,
                        onClick = onSyncNow
                    )
                    IconButton(
                        onClick = { favoritesOnly = !favoritesOnly },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (favoritesOnly) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Favorites",
                            tint = if (favoritesOnly) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { showCreateRootFolder = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New Folder", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = { onCreateDocumentInFolder(null) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = "New Document", modifier = Modifier.size(20.dp))
                    }
                }

                // Compact Search Bar
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                        .height(40.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                Box {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search $sectionTitle research, tags, folders...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Content Area
        when {
            searchQuery.isNotBlank() -> {
                if (searchResults.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Outlined.Search,
                        title = "No matches found",
                        subtitle = "No documents in $sectionTitle matched \"$searchQuery\".",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(searchResults, key = { "sr_${it.id}" }) { doc ->
                            DocumentSummaryCard(
                                document = doc,
                                folderName = doc.folderId?.let { folderMap[it]?.name },
                                onClick = { onOpenDocument(doc.id) },
                                onToggleFavorite = { scope.launch { repository.toggleFavorite(doc.id) } }
                            )
                        }
                    }
                }
            }

            favoritesOnly -> {
                val favDocs = docs.filter { it.isFavorite }
                if (favDocs.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Outlined.StarOutline,
                        title = "No favorites in $sectionTitle",
                        subtitle = "Star important documents to access them quickly here.",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(favDocs, key = { "fav_${it.id}" }) { doc ->
                            DocumentSummaryCard(
                                document = doc,
                                folderName = doc.folderId?.let { folderMap[it]?.name },
                                onClick = { onOpenDocument(doc.id) },
                                onToggleFavorite = { scope.launch { repository.toggleFavorite(doc.id) } }
                            )
                        }
                    }
                }
            }

            treeRows.isEmpty() -> {
                EmptyStateView(
                    icon = Icons.Outlined.FolderOpen,
                    title = "$sectionTitle library is empty",
                    subtitle = "Create a folder or start a new research document.",
                    actionLabel = "New Document",
                    onAction = { onCreateDocumentInFolder(null) },
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = treeRows,
                        key = { row ->
                            when (row) {
                                is SectionTreeRow.FolderRow -> "f_${row.folder.id}"
                                is SectionTreeRow.DocumentRow -> "d_${row.document.id}"
                            }
                        }
                    ) { row ->
                        when (row) {
                            is SectionTreeRow.FolderRow -> {
                                FolderTreeItem(
                                    row = row,
                                    onToggleExpand = {
                                        scope.launch {
                                            repository.toggleFolderExpanded(row.folder.id, !row.folder.isExpanded)
                                        }
                                    },
                                    onNewSubfolder = { showNewFolderParent = row.folder },
                                    onNewDocument = { onCreateDocumentInFolder(row.folder.id) },
                                    onRename = { folderToRename = row.folder },
                                    onMove = { folderToMove = row.folder },
                                    onMoveUp = { scope.launch { repository.reorderFolder(row.folder.id, moveUp = true) } },
                                    onMoveDown = { scope.launch { repository.reorderFolder(row.folder.id, moveUp = false) } },
                                    onExportZip = {
                                        scope.launch {
                                            val zip = backupManager.exportFolderAsZip(row.folder)
                                            onShareZip(zip, "Export ${row.folder.name}")
                                        }
                                    },
                                    onDelete = { folderToDelete = row.folder }
                                )
                            }

                            is SectionTreeRow.DocumentRow -> {
                                DocumentTreeItem(
                                    doc = row.document,
                                    depth = row.depth,
                                    onClick = { onOpenDocument(row.document.id) },
                                    onToggleFavorite = {
                                        scope.launch { repository.toggleFavorite(row.document.id) }
                                    },
                                    onMove = { docToMove = row.document },
                                    onDelete = { docToDelete = row.document }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateRootFolder) {
        FolderNameDialog(
            title = "New Folder",
            initialName = "",
            onConfirm = { name ->
                scope.launch { repository.createFolder(section, name, parentId = null) }
                showCreateRootFolder = false
            },
            onDismiss = { showCreateRootFolder = false }
        )
    }

    showNewFolderParent?.let { parent ->
        FolderNameDialog(
            title = "New Subfolder in ${parent.name}",
            initialName = "",
            onConfirm = { name ->
                scope.launch {
                    repository.createFolder(section, name, parentId = parent.id)
                    repository.toggleFolderExpanded(parent.id, true)
                }
                showNewFolderParent = null
            },
            onDismiss = { showNewFolderParent = null }
        )
    }

    folderToRename?.let { folder ->
        FolderNameDialog(
            title = "Rename Folder",
            initialName = folder.name,
            onConfirm = { name ->
                scope.launch { repository.renameFolder(folder.id, name) }
                folderToRename = null
            },
            onDismiss = { folderToRename = null }
        )
    }

    folderToMove?.let { folder ->
        FolderPickerDialog(
            title = "Move '${folder.name}' to...",
            folders = folders,
            excludeFolderId = folder.id,
            onSelect = { newParentId ->
                scope.launch { repository.moveFolder(folder.id, newParentId) }
                folderToMove = null
            },
            onDismiss = { folderToMove = null }
        )
    }

    folderToDelete?.let { folder ->
        var deleteDocs by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            title = { Text("Delete '${folder.name}'?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Deleting this folder will also remove any subfolders inside it. Choose what to do with its documents:")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { deleteDocs = false }
                    ) {
                        RadioButton(selected = !deleteDocs, onClick = { deleteDocs = false })
                        Text("Keep documents (move to Root)", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { deleteDocs = true }
                    ) {
                        RadioButton(selected = deleteDocs, onClick = { deleteDocs = true })
                        Text("Delete documents inside this folder", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repository.deleteFolder(folder.id, deleteContainedDocuments = deleteDocs) }
                    folderToDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToDelete = null }) { Text("Cancel") }
            }
        )
    }

    docToMove?.let { doc ->
        FolderPickerDialog(
            title = "Move '${doc.title.ifBlank { "Untitled" }}' to...",
            folders = folders,
            onSelect = { targetFolderId ->
                scope.launch { repository.moveDocument(doc.id, targetFolderId) }
                docToMove = null
            },
            onDismiss = { docToMove = null }
        )
    }

    docToDelete?.let { doc ->
        AlertDialog(
            onDismissRequest = { docToDelete = null },
            title = { Text("Delete Document?") },
            text = { Text("Are you sure you want to delete '${doc.title.ifBlank { "Untitled Document" }}'?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repository.deleteDocument(doc.id) }
                    docToDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { docToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FolderTreeItem(
    row: SectionTreeRow.FolderRow,
    onToggleExpand: () -> Unit,
    onNewSubfolder: () -> Unit,
    onNewDocument: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onExportZip: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (row.depth * 16).dp)
            .clickable { onToggleExpand() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = if (row.folder.isExpanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                contentDescription = if (row.folder.isExpanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = if (row.folder.isExpanded) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = row.folder.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (row.docCount > 0) {
                Text(
                    text = "${row.docCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Folder actions", modifier = Modifier.size(17.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("New Document") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.NoteAdd, null) },
                        onClick = { menuExpanded = false; onNewDocument() }
                    )
                    DropdownMenuItem(
                        text = { Text("New Subfolder") },
                        leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) },
                        onClick = { menuExpanded = false; onNewSubfolder() }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move Folder") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                        onClick = { menuExpanded = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move Up") },
                        leadingIcon = { Icon(Icons.Outlined.ArrowUpward, null) },
                        onClick = { menuExpanded = false; onMoveUp() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move Down") },
                        leadingIcon = { Icon(Icons.Outlined.ArrowDownward, null) },
                        onClick = { menuExpanded = false; onMoveDown() }
                    )
                    DropdownMenuItem(
                        text = { Text("Export Folder (ZIP)") },
                        leadingIcon = { Icon(Icons.Outlined.FolderZip, null) },
                        onClick = { menuExpanded = false; onExportZip() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete Folder", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentTreeItem(
    doc: DocumentEntity,
    depth: Int,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp)
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Icon(
                Icons.Outlined.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title.ifBlank { "Untitled Document" },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (doc.plainText.isNotBlank()) {
                    Text(
                        text = doc.plainText.replace("\n", " "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (doc.isFavorite) {
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = "Favorite",
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Document actions", modifier = Modifier.size(17.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(if (doc.isFavorite) "Remove Favorite" else "Add to Favorites") },
                        leadingIcon = { Icon(Icons.Outlined.StarOutline, null) },
                        onClick = { menuExpanded = false; onToggleFavorite() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Folder") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                        onClick = { menuExpanded = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Folder name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name) },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

