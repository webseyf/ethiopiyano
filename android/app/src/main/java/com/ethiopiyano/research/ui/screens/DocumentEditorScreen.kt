package com.ethiopiyano.research.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.ethiopiyano.research.data.local.*
import com.ethiopiyano.research.data.model.*
import com.ethiopiyano.research.data.repository.ResearchRepository
import com.ethiopiyano.research.export.PdfExporter
import com.ethiopiyano.research.ui.components.FolderPickerDialog
import com.ethiopiyano.research.ui.components.formatShortDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private data class EditorSnapshot(
    val title: String,
    val blocks: List<DocumentBlock>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentEditorScreen(
    documentId: String,
    initialEditMode: Boolean,
    repository: ResearchRepository,
    fileStorage: FileStorageManager,
    pdfExporter: PdfExporter,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val docWithTags by repository.observeDocumentWithTags(documentId).collectAsState(initial = null)
    val attachments by repository.observeAttachmentsForDocument(documentId).collectAsState(initial = emptyList())
    val document = docWithTags?.document
    val tags = docWithTags?.tags.orEmpty()

    val section = document?.researchSection ?: ResearchSection.CHRISTIAN
    val folders by repository.observeFolders(section).collectAsState(initial = emptyList())

    var isEditMode by remember(documentId) { mutableStateOf(initialEditMode) }
    var initialized by remember(documentId) { mutableStateOf(false) }
    var title by remember(documentId) { mutableStateOf("") }
    var blocks by remember(documentId) { mutableStateOf<List<DocumentBlock>>(listOf(TextBlock())) }
    var folderId by remember(documentId) { mutableStateOf<String?>(null) }

    var activeBlockId by remember(documentId) { mutableStateOf<String?>(null) }
    var requestedFocusBlockId by remember(documentId) { mutableStateOf<String?>(null) }
    var activeSelection by remember { mutableStateOf(TextRange.Zero) }

    val undoStack = remember(documentId) { mutableStateListOf<EditorSnapshot>() }
    val redoStack = remember(documentId) { mutableStateListOf<EditorSnapshot>() }

    var saveStatus by remember { mutableStateOf("Saved") }
    var showFolderPicker by remember { mutableStateOf(false) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var captionEditingBlock by remember { mutableStateOf<ImageBlock?>(null) }

    LaunchedEffect(document?.id) {
        if (document != null && !initialized) {
            title = document.title
            blocks = RichContentCodec.decode(document.contentJson)
            folderId = document.folderId
            activeBlockId = blocks.firstOrNull()?.id
            initialized = true
        }
    }

    fun pushUndoSnapshot() {
        val snap = EditorSnapshot(title, blocks)
        if (undoStack.lastOrNull() != snap) {
            undoStack.add(snap)
            if (undoStack.size > 40) undoStack.removeAt(0)
            redoStack.clear()
        }
    }

    fun updateBlocks(newBlocks: List<DocumentBlock>, recordUndo: Boolean = true) {
        if (recordUndo) pushUndoSnapshot()
        blocks = newBlocks.ifEmpty { listOf(TextBlock()) }
    }

    suspend fun saveImmediately() {
        if (!initialized) return
        repository.saveDocumentContent(
            documentId = documentId,
            title = title,
            blocks = blocks,
            folderId = folderId
        )
        saveStatus = "Saved"
    }

    // Debounced auto-save while editing
    LaunchedEffect(initialized, title, blocks, folderId) {
        if (!initialized) return@LaunchedEffect
        saveStatus = "Saving..."
        delay(600)
        saveImmediately()
    }

    DisposableEffect(documentId) {
        onDispose {
            if (initialized) {
                kotlinx.coroutines.MainScope().launch {
                    repository.saveDocumentContent(
                        documentId = documentId,
                        title = title,
                        blocks = blocks,
                        folderId = folderId
                    )
                }
            }
        }
    }

    fun insertImageAfterActive(att: AttachmentEntity) {
        val imgBlock = ImageBlock(
            attachmentId = att.id,
            localPath = att.localPath,
            remotePath = att.remotePath,
            caption = ""
        )
        val idx = blocks.indexOfFirst { it.id == activeBlockId }.let { if (it < 0) blocks.lastIndex else it }
        val mutable = blocks.toMutableList()
        mutable.add(idx + 1, imgBlock)
        if (idx + 2 >= mutable.size || mutable[idx + 2] !is TextBlock) {
            val nextPara = TextBlock()
            mutable.add(idx + 2, nextPara)
            activeBlockId = nextPara.id
            requestedFocusBlockId = nextPara.id
        }
        updateBlocks(mutable)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                for (uri in uris) {
                    val att = repository.attachUriToDocument(documentId, uri, isInlineImage = true)
                    if (att != null) insertImageAfterActive(att)
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            scope.launch {
                val att = repository.attachFileToDocument(
                    documentId = documentId,
                    file = file,
                    originalName = "photo_${System.currentTimeMillis()}.jpg",
                    mimeType = "image/jpeg",
                    isInlineImage = true
                )
                if (att != null) insertImageAfterActive(att)
                file.delete()
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val (uri, file) = fileStorage.createCameraImageUri()
            pendingCameraFile = file
            cameraLauncher.launch(uri)
        } else {
            Toast.makeText(context, "Camera permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val (uri, file) = fileStorage.createCameraImageUri()
            pendingCameraFile = file
            cameraLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val att = repository.attachUriToDocument(documentId, uri, isInlineImage = false)
                if (att != null) {
                    Toast.makeText(context, "Attached ${att.fileName}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun applySpanToActiveBlock(style: SpanStyleType, url: String? = null) {
        val idx = blocks.indexOfFirst { it.id == activeBlockId }
        val block = blocks.getOrNull(idx) as? TextBlock ?: return
        val start = minOf(activeSelection.start, activeSelection.end).coerceIn(0, block.text.length)
        val end = maxOf(activeSelection.start, activeSelection.end).coerceIn(0, block.text.length)
        val rangeStart = if (start == end) 0 else start
        val rangeEnd = if (start == end) block.text.length else end
        if (rangeStart >= rangeEnd) return

        val existing = block.spans.find {
            it.style == style && it.start == rangeStart && it.end == rangeEnd
        }
        val updatedSpans = if (existing != null) {
            block.spans - existing
        } else {
            block.spans + FormatSpan(rangeStart, rangeEnd, style, url)
        }
        val mutable = blocks.toMutableList()
        mutable[idx] = block.copy(spans = updatedSpans)
        updateBlocks(mutable)
    }

    fun setActiveBlockType(type: BlockType) {
        val idx = blocks.indexOfFirst { it.id == activeBlockId }
        val block = blocks.getOrNull(idx) as? TextBlock ?: return
        if (block.type == type) return
        val mutable = blocks.toMutableList()
        mutable[idx] = block.copy(type = type)
        updateBlocks(mutable)
    }

    fun setActiveBlockAlignment(alignment: TextAlignType) {
        val idx = blocks.indexOfFirst { it.id == activeBlockId }
        val block = blocks.getOrNull(idx) as? TextBlock ?: return
        val mutable = blocks.toMutableList()
        mutable[idx] = block.copy(alignment = alignment)
        updateBlocks(mutable)
    }

    val currentFolderName = remember(folders, folderId) {
        folders.find { it.id == folderId }?.name
    }
    val nonInlineAttachments = remember(attachments) {
        attachments.filter { !it.isInlineImage }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            // Compact 48.dp Header
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 4.dp)
                ) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                saveImmediately()
                                onBack()
                            }
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }

                    Text(
                        text = if (isEditMode) saveStatus else title.ifBlank { "Untitled Document" },
                        style = if (isEditMode) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                        color = if (isEditMode) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    )

                    if (isEditMode) {
                        IconButton(
                            enabled = undoStack.isNotEmpty(),
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    redoStack.add(EditorSnapshot(title, blocks))
                                    val prev = undoStack.removeAt(undoStack.lastIndex)
                                    title = prev.title
                                    blocks = prev.blocks
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            enabled = redoStack.isNotEmpty(),
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    undoStack.add(EditorSnapshot(title, blocks))
                                    val next = redoStack.removeAt(redoStack.lastIndex)
                                    title = next.title
                                    blocks = next.blocks
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo", modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    saveImmediately()
                                    isEditMode = false
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = "Done Editing",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { isEditMode = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = "Edit Document",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { scope.launch { repository.toggleFavorite(documentId) } },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (document?.isFavorite == true) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Favorite",
                            tint = if (document?.isFavorite == true) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More", modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Export as PDF") },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                                onClick = {
                                    showMoreMenu = false
                                    val doc = document ?: return@DropdownMenuItem
                                    scope.launch {
                                        val pdf = pdfExporter.exportDocumentToPdf(
                                            doc.copy(title = title, contentJson = RichContentCodec.encode(blocks)),
                                            currentFolderName ?: "Root",
                                            tags
                                        )
                                        val share = fileStorage.shareFileIntent(pdf, "application/pdf", title.ifBlank { "Research PDF" })
                                        context.startActivity(Intent.createChooser(share, "Share PDF"))
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to Folder") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                                onClick = { showMoreMenu = false; showFolderPicker = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Add Tag") },
                                leadingIcon = { Icon(Icons.Outlined.Tag, null) },
                                onClick = { showMoreMenu = false; showAddTagDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete Document", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { showMoreMenu = false; showDeleteConfirm = true }
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (isEditMode) {
                CompactFormattingBar(
                    onBold = { applySpanToActiveBlock(SpanStyleType.BOLD) },
                    onItalic = { applySpanToActiveBlock(SpanStyleType.ITALIC) },
                    onUnderline = { applySpanToActiveBlock(SpanStyleType.UNDERLINE) },
                    onHeading1 = { setActiveBlockType(BlockType.HEADING_1) },
                    onHeading2 = { setActiveBlockType(BlockType.HEADING_2) },
                    onParagraph = { setActiveBlockType(BlockType.PARAGRAPH) },
                    onBulletList = { setActiveBlockType(BlockType.BULLET_LIST) },
                    onNumberedList = { setActiveBlockType(BlockType.NUMBERED_LIST) },
                    onHighlight = { applySpanToActiveBlock(SpanStyleType.HIGHLIGHT) },
                    onLink = { showLinkDialog = true },
                    onInsertGalleryImage = { galleryLauncher.launch("image/*") },
                    onInsertCameraPhoto = { launchCamera() },
                    onAttachFile = { filePickerLauncher.launch(arrayOf("application/pdf", "image/*", "*/*")) },
                    onAlignStart = { setActiveBlockAlignment(TextAlignType.START) },
                    onAlignCenter = { setActiveBlockAlignment(TextAlignType.CENTER) },
                    onAlignEnd = { setActiveBlockAlignment(TextAlignType.END) }
                )
            }
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 12.dp,
                bottom = if (isEditMode) 72.dp else 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (document?.syncStatus == SyncStatus.CONFLICT) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Sync conflict: Edited elsewhere.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { scope.launch { repository.resolveConflictKeepLocal(documentId) } }) {
                                Text("Keep Mine")
                            }
                        }
                    }
                }
            }

            // Document Title
            item {
                if (isEditMode) {
                    BasicTextField(
                        value = title,
                        onValueChange = {
                            pushUndoSnapshot()
                            title = it
                        },
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            Box {
                                if (title.isEmpty()) {
                                    Text(
                                        text = "Document title...",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = title.ifBlank { "Untitled Document" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            // Compact Metadata & Tags
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!currentFolderName.isNullOrBlank()) {
                            Text(
                                text = currentFolderName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (document != null) {
                            Text(
                                text = "Updated ${formatShortDate(document.updatedAt)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (tags.isNotEmpty() || isEditMode) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tags.forEach { tag ->
                                if (isEditMode) {
                                    InputChip(
                                        selected = false,
                                        onClick = { scope.launch { repository.removeTagFromDocument(documentId, tag.id) } },
                                        label = { Text("#${tag.name}") },
                                        trailingIcon = { Icon(Icons.Outlined.Close, "Remove tag", Modifier.size(14.dp)) }
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = "#${tag.name}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            if (isEditMode) {
                                AssistChip(
                                    onClick = { showAddTagDialog = true },
                                    label = { Text("Add Tag") },
                                    leadingIcon = { Icon(Icons.Outlined.Tag, null, Modifier.size(14.dp)) }
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                }
            }

            // Content Blocks (Read Mode vs Edit Mode)
            itemsIndexed(blocks, key = { _, b -> b.id }) { index, block ->
                when (block) {
                    is TextBlock -> {
                        val numberedPos = if (block.type == BlockType.NUMBERED_LIST) {
                            var count = 1
                            for (i in (index - 1) downTo 0) {
                                val prev = blocks[i] as? TextBlock
                                if (prev?.type == BlockType.NUMBERED_LIST) count++ else break
                            }
                            count
                        } else 0

                        if (isEditMode) {
                            EditableTextBlockItem(
                                block = block,
                                numberedIndex = numberedPos,
                                isOnlyBlock = blocks.size == 1,
                                shouldRequestFocus = requestedFocusBlockId == block.id,
                                onFocusConsumed = {
                                    if (requestedFocusBlockId == block.id) requestedFocusBlockId = null
                                },
                                onFocus = { activeBlockId = block.id },
                                onTextOrSelectionChange = { newText, newSel ->
                                    activeSelection = newSel
                                    if (newText.contains('\n')) {
                                        val nlIdx = newText.indexOf('\n')
                                        if ((block.type == BlockType.BULLET_LIST || block.type == BlockType.NUMBERED_LIST) &&
                                            block.text.isEmpty()
                                        ) {
                                            val mutable = blocks.toMutableList()
                                            mutable[index] = block.copy(type = BlockType.PARAGRAPH, text = "")
                                            updateBlocks(mutable)
                                        } else {
                                            val cleaned = newText.replace("\n", "")
                                            val updatedSpans = RichContentCodec.adjustSpansOnTextChange(block.text, cleaned, block.spans)
                                            val (first, second) = RichContentCodec.splitBlockAtCursor(
                                                block.copy(text = cleaned, spans = updatedSpans),
                                                nlIdx
                                            )
                                            val mutable = blocks.toMutableList()
                                            mutable[index] = first
                                            mutable.add(index + 1, second)
                                            activeBlockId = second.id
                                            requestedFocusBlockId = second.id
                                            updateBlocks(mutable)
                                        }
                                    } else if (newText != block.text) {
                                        val updatedSpans = RichContentCodec.adjustSpansOnTextChange(block.text, newText, block.spans)
                                        val mutable = blocks.toMutableList()
                                        mutable[index] = block.copy(text = newText, spans = updatedSpans)
                                        blocks = mutable
                                    }
                                },
                                onDeleteEmptyOrMergePrev = {
                                    if (index > 0) {
                                        val prev = blocks[index - 1]
                                        if (prev is TextBlock) {
                                            val merged = RichContentCodec.mergeBlocks(prev, block)
                                            val mutable = blocks.toMutableList()
                                            mutable[index - 1] = merged
                                            mutable.removeAt(index)
                                            activeBlockId = merged.id
                                            requestedFocusBlockId = merged.id
                                            updateBlocks(mutable)
                                        } else if (block.text.isEmpty() && blocks.size > 1) {
                                            val mutable = blocks.toMutableList()
                                            mutable.removeAt(index)
                                            updateBlocks(mutable)
                                        }
                                    }
                                }
                            )
                        } else {
                            ReadOnlyTextBlockItem(block = block, numberedIndex = numberedPos)
                        }
                    }

                    is ImageBlock -> {
                        val resolvedPath = attachments.find { it.id == block.attachmentId }
                            ?.localPath?.takeIf { it.isNotBlank() } ?: block.localPath
                        InlineImageBlockItem(
                            block = block.copy(localPath = resolvedPath),
                            isEditMode = isEditMode,
                            onResize = { newFrac ->
                                val mutable = blocks.toMutableList()
                                mutable[index] = block.copy(widthFraction = newFrac)
                                updateBlocks(mutable)
                            },
                            onEditCaption = { captionEditingBlock = block },
                            onRemove = {
                                val mutable = blocks.toMutableList()
                                mutable.removeAt(index)
                                updateBlocks(mutable)
                                scope.launch { repository.deleteAttachment(block.attachmentId) }
                            }
                        )
                    }
                }
            }

            // Attachments Section
            if (nonInlineAttachments.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Spacer(Modifier.height(6.dp))
                    Text("Attachments", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        nonInlineAttachments.forEach { att ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (att.mimeType.contains("pdf")) Icons.Outlined.PictureAsPdf else Icons.Outlined.AttachFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(att.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${(att.fileSize / 1024).coerceAtLeast(1)} KB",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        val file = File(att.localPath)
                                        if (file.exists()) {
                                            runCatching {
                                                context.startActivity(fileStorage.openFileIntent(file, att.mimeType))
                                            }.onFailure {
                                                Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }) {
                                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        val file = File(att.localPath)
                                        if (file.exists()) {
                                            val share = fileStorage.shareFileIntent(file, att.mimeType, att.fileName)
                                            context.startActivity(Intent.createChooser(share, "Share Attachment"))
                                        }
                                    }) {
                                        Icon(Icons.Outlined.Download, contentDescription = "Share/Save", modifier = Modifier.size(18.dp))
                                    }
                                    if (isEditMode) {
                                        IconButton(onClick = { scope.launch { repository.deleteAttachment(att.id) } }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            title = "Move to Folder",
            folders = folders,
            onSelect = { selected ->
                folderId = selected
                showFolderPicker = false
            },
            onDismiss = { showFolderPicker = false }
        )
    }

    if (showAddTagDialog) {
        var tagInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTagDialog = false },
            title = { Text("Add Tag") },
            text = {
                OutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it },
                    label = { Text("Tag name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch { repository.addTagToDocument(documentId, tagInput) }
                        showAddTagDialog = false
                    },
                    enabled = tagInput.isNotBlank()
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTagDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showLinkDialog) {
        var urlInput by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title = { Text("Add Link") },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        applySpanToActiveBlock(SpanStyleType.LINK, url = urlInput.trim())
                        showLinkDialog = false
                    },
                    enabled = urlInput.isNotBlank()
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false }) { Text("Cancel") }
            }
        )
    }

    captionEditingBlock?.let { imgBlock ->
        var cap by remember { mutableStateOf(imgBlock.caption) }
        AlertDialog(
            onDismissRequest = { captionEditingBlock = null },
            title = { Text("Image Caption") },
            text = {
                OutlinedTextField(
                    value = cap,
                    onValueChange = { cap = it },
                    label = { Text("Caption") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val idx = blocks.indexOfFirst { it.id == imgBlock.id }
                    if (idx >= 0) {
                        val mutable = blocks.toMutableList()
                        mutable[idx] = imgBlock.copy(caption = cap)
                        updateBlocks(mutable)
                    }
                    captionEditingBlock = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { captionEditingBlock = null }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Document?") },
            text = { Text("Are you sure you want to delete this document?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repository.deleteDocument(documentId)
                        showDeleteConfirm = false
                        onBack()
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

private fun buildStyledText(text: String, spans: List<FormatSpan>): AnnotatedString {
    return buildAnnotatedString {
        append(text)
        for (span in spans) {
            val s = span.start.coerceIn(0, text.length)
            val e = span.end.coerceIn(0, text.length)
            if (s < e) {
                val style = when (span.style) {
                    SpanStyleType.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    SpanStyleType.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    SpanStyleType.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
                    SpanStyleType.HIGHLIGHT -> SpanStyle(background = Color(0xFFFFE58F), color = Color.Black)
                    SpanStyleType.LINK -> SpanStyle(
                        color = Color(0xFF2563EB),
                        textDecoration = TextDecoration.Underline
                    )
                }
                addStyle(style, s, e)
            }
        }
    }
}

@Composable
private fun blockTextStyle(block: TextBlock) = when (block.type) {
    BlockType.HEADING_1 -> MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold)
    BlockType.HEADING_2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    else -> MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp)
}.copy(
    color = MaterialTheme.colorScheme.onBackground,
    textAlign = when (block.alignment) {
        TextAlignType.CENTER -> TextAlign.Center
        TextAlignType.END -> TextAlign.End
        else -> TextAlign.Start
    }
)

@Composable
private fun ReadOnlyTextBlockItem(
    block: TextBlock,
    numberedIndex: Int
) {
    if (block.text.isBlank()) {
        Spacer(Modifier.height(4.dp))
        return
    }
    val style = blockTextStyle(block)
    val styled = remember(block.text, block.spans) { buildStyledText(block.text, block.spans) }

    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (block.type == BlockType.BULLET_LIST) {
            Text("•  ", style = style)
        } else if (block.type == BlockType.NUMBERED_LIST) {
            Text("$numberedIndex. ", style = style)
        }
        Text(
            text = styled,
            style = style,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditableTextBlockItem(
    block: TextBlock,
    numberedIndex: Int,
    isOnlyBlock: Boolean,
    shouldRequestFocus: Boolean,
    onFocusConsumed: () -> Unit,
    onFocus: () -> Unit,
    onTextOrSelectionChange: (String, TextRange) -> Unit,
    onDeleteEmptyOrMergePrev: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    var tfv by remember(block.id) {
        mutableStateOf(TextFieldValue(block.text, TextRange(block.text.length)))
    }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    LaunchedEffect(block.text) {
        if (tfv.text != block.text) {
            tfv = tfv.copy(
                text = block.text,
                selection = TextRange(tfv.selection.end.coerceIn(0, block.text.length))
            )
        }
    }

    LaunchedEffect(shouldRequestFocus) {
        if (shouldRequestFocus) {
            focusRequester.requestFocus()
            onFocusConsumed()
        }
    }

    // Bring cursor rect into view whenever cursor or text changes while focused
    fun bringCursorIntoView(selection: TextRange) {
        val layout = textLayoutResult ?: return
        val offset = selection.end.coerceIn(0, layout.layoutInput.text.length)
        val cursorRect = layout.getCursorRect(offset)
        val padded = Rect(
            left = cursorRect.left,
            top = (cursorRect.top - 24f).coerceAtLeast(0f),
            right = cursorRect.right,
            bottom = cursorRect.bottom + 80f
        )
        scope.launch {
            bringIntoViewRequester.bringIntoView(padded)
        }
    }

    val textStyle = blockTextStyle(block)
    val spanVisual = remember(block.spans) {
        VisualTransformation { text ->
            TransformedText(buildStyledText(text.text, block.spans), OffsetMapping.Identity)
        }
    }

    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
    ) {
        if (block.type == BlockType.BULLET_LIST) {
            Text("•  ", style = textStyle, modifier = Modifier.padding(top = 2.dp))
        } else if (block.type == BlockType.NUMBERED_LIST) {
            Text("$numberedIndex. ", style = textStyle, modifier = Modifier.padding(top = 2.dp))
        }

        BasicTextField(
            value = tfv,
            onValueChange = { updated ->
                tfv = updated
                onTextOrSelectionChange(updated.text, updated.selection)
                bringCursorIntoView(updated.selection)
            },
            onTextLayout = { layout ->
                textLayoutResult = layout
            },
            textStyle = textStyle,
            visualTransformation = spanVisual,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { inner ->
                Box(modifier = Modifier.padding(vertical = 2.dp)) {
                    if (tfv.text.isEmpty()) {
                        Text(
                            text = when (block.type) {
                                BlockType.HEADING_1 -> "Heading 1"
                                BlockType.HEADING_2 -> "Heading 2"
                                else -> "Write research notes..."
                            },
                            style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f))
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        onFocus()
                        bringCursorIntoView(tfv.selection)
                    }
                }
        )

        if (!isOnlyBlock && block.text.isEmpty()) {
            IconButton(onClick = onDeleteEmptyOrMergePrev, modifier = Modifier.size(26.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Remove empty block",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun InlineImageBlockItem(
    block: ImageBlock,
    isEditMode: Boolean,
    onResize: (Float) -> Unit,
    onEditCaption: () -> Unit,
    onRemove: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        val file = File(block.localPath)
        Surface(
            shape = RoundedCornerShape(8.dp),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(block.widthFraction.coerceIn(0.45f, 1.0f))
        ) {
            if (file.exists()) {
                AsyncImage(
                    model = file,
                    contentDescription = block.caption,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Text("Image pending download", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (block.caption.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = block.caption,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isEditMode) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    val next = when {
                        block.widthFraction > 0.9f -> 0.75f
                        block.widthFraction > 0.65f -> 0.5f
                        else -> 1.0f
                    }
                    onResize(next)
                }) {
                    Text("${(block.widthFraction * 100).toInt()}%")
                }
                TextButton(onClick = onEditCaption) {
                    Text(if (block.caption.isBlank()) "Caption" else "Edit Caption")
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove image", modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun CompactFormattingBar(
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onUnderline: () -> Unit,
    onHeading1: () -> Unit,
    onHeading2: () -> Unit,
    onParagraph: () -> Unit,
    onBulletList: () -> Unit,
    onNumberedList: () -> Unit,
    onHighlight: () -> Unit,
    onLink: () -> Unit,
    onInsertGalleryImage: () -> Unit,
    onInsertCameraPhoto: () -> Unit,
    onAttachFile: () -> Unit,
    onAlignStart: () -> Unit,
    onAlignCenter: () -> Unit,
    onAlignEnd: () -> Unit
) {
    var headingMenu by remember { mutableStateOf(false) }
    var imageMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }

    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 4.dp)
        ) {
            IconButton(onClick = onBold, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.FormatBold, "Bold", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onItalic, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.FormatItalic, "Italic", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onUnderline, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.FormatUnderlined, "Underline", modifier = Modifier.size(20.dp))
            }
            Box {
                IconButton(onClick = { headingMenu = true }, modifier = Modifier.size(36.dp)) {
                    Text("H", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                DropdownMenu(expanded = headingMenu, onDismissRequest = { headingMenu = false }) {
                    DropdownMenuItem(text = { Text("Heading 1") }, onClick = { headingMenu = false; onHeading1() })
                    DropdownMenuItem(text = { Text("Heading 2") }, onClick = { headingMenu = false; onHeading2() })
                    DropdownMenuItem(text = { Text("Paragraph") }, onClick = { headingMenu = false; onParagraph() })
                }
            }
            IconButton(onClick = onBulletList, modifier = Modifier.size(36.dp)) {
                Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bullet List", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onNumberedList, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.FormatListNumbered, "Numbered List", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onHighlight, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Highlight, "Highlight", modifier = Modifier.size(20.dp))
            }
            Box {
                IconButton(onClick = { imageMenu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Image, "Insert Image", modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = imageMenu, onDismissRequest = { imageMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("From Gallery") },
                        leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) },
                        onClick = { imageMenu = false; onInsertGalleryImage() }
                    )
                    DropdownMenuItem(
                        text = { Text("Take Photo") },
                        leadingIcon = { Icon(Icons.Outlined.CameraAlt, null) },
                        onClick = { imageMenu = false; onInsertCameraPhoto() }
                    )
                }
            }
            IconButton(onClick = onAttachFile, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.AttachFile, "Attach File", modifier = Modifier.size(20.dp))
            }
            Box {
                IconButton(onClick = { moreMenu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.MoreHoriz, "More Tools", modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Add Link") },
                        leadingIcon = { Icon(Icons.Outlined.Link, null) },
                        onClick = { moreMenu = false; onLink() }
                    )
                    DropdownMenuItem(
                        text = { Text("Align Left") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.FormatAlignLeft, null) },
                        onClick = { moreMenu = false; onAlignStart() }
                    )
                    DropdownMenuItem(
                        text = { Text("Align Center") },
                        leadingIcon = { Icon(Icons.Outlined.FormatAlignCenter, null) },
                        onClick = { moreMenu = false; onAlignCenter() }
                    )
                    DropdownMenuItem(
                        text = { Text("Align Right") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.FormatAlignRight, null) },
                        onClick = { moreMenu = false; onAlignEnd() }
                    )
                }
            }
        }
    }
}
