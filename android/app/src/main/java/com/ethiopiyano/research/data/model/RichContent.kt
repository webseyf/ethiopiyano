package com.ethiopiyano.research.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class BlockType {
    PARAGRAPH,
    HEADING_1,
    HEADING_2,
    BULLET_LIST,
    NUMBERED_LIST
}

@Serializable
enum class TextAlignType {
    START,
    CENTER,
    END
}

@Serializable
enum class SpanStyleType {
    BOLD,
    ITALIC,
    UNDERLINE,
    HIGHLIGHT,
    LINK
}

@Serializable
data class FormatSpan(
    val start: Int,
    val end: Int,
    val style: SpanStyleType,
    val url: String? = null
)

@Serializable
sealed class DocumentBlock {
    abstract val id: String
}

@Serializable
@SerialName("text")
data class TextBlock(
    override val id: String = UUID.randomUUID().toString(),
    val type: BlockType = BlockType.PARAGRAPH,
    val alignment: TextAlignType = TextAlignType.START,
    val text: String = "",
    val spans: List<FormatSpan> = emptyList()
) : DocumentBlock()

@Serializable
@SerialName("image")
data class ImageBlock(
    override val id: String = UUID.randomUUID().toString(),
    val attachmentId: String,
    val localPath: String,
    val remotePath: String? = null,
    val caption: String = "",
    val widthFraction: Float = 1.0f
) : DocumentBlock()

object RichContentCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "kind"
    }

    fun encode(blocks: List<DocumentBlock>): String {
        val safeBlocks = blocks.ifEmpty { listOf(TextBlock()) }
        return json.encodeToString(safeBlocks)
    }

    fun decode(raw: String?): List<DocumentBlock> {
        if (raw.isNullOrBlank()) return listOf(TextBlock())
        val parsed = runCatching {
            json.decodeFromString<List<DocumentBlock>>(raw)
        }.getOrElse {
            raw.split("\n").map { line -> TextBlock(text = line) }
        }
        return normalizeBlocks(parsed).ifEmpty { listOf(TextBlock()) }
    }

    fun extractPlainText(blocks: List<DocumentBlock>): String {
        return blocks.mapNotNull { block ->
            when (block) {
                is TextBlock -> block.text.takeIf { it.isNotBlank() }
                is ImageBlock -> block.caption.takeIf { it.isNotBlank() }
            }
        }.joinToString("\n")
    }

    /**
     * Ensures every newline inside a TextBlock becomes its own independent block
     * so heading, paragraph, and list formatting always targets a single paragraph.
     */
    fun normalizeBlocks(blocks: List<DocumentBlock>): List<DocumentBlock> {
        val result = mutableListOf<DocumentBlock>()
        for (block in blocks) {
            if (block is TextBlock && block.text.contains('\n')) {
                var remaining: TextBlock = block
                while (remaining.text.contains('\n')) {
                    val nl = remaining.text.indexOf('\n')
                    val (head, tail) = splitBlockAtCursor(remaining, nl, removeNewline = true)
                    result.add(head)
                    remaining = tail.copy(type = remaining.type, alignment = remaining.alignment)
                }
                result.add(remaining)
            } else {
                result.add(block)
            }
        }
        return result
    }

    fun splitBlockAtCursor(
        block: TextBlock,
        cursor: Int,
        removeNewline: Boolean = false
    ): Pair<TextBlock, TextBlock> {
        val safeCursor = cursor.coerceIn(0, block.text.length)
        val afterStart = if (removeNewline && safeCursor < block.text.length && block.text[safeCursor] == '\n') {
            safeCursor + 1
        } else {
            safeCursor
        }
        val firstText = block.text.substring(0, safeCursor)
        val secondText = block.text.substring(afterStart)

        val firstSpans = mutableListOf<FormatSpan>()
        val secondSpans = mutableListOf<FormatSpan>()

        for (span in block.spans) {
            if (span.end <= safeCursor) {
                if (span.start < span.end) firstSpans.add(span)
            } else if (span.start >= afterStart) {
                val ns = span.start - afterStart
                val ne = span.end - afterStart
                if (ns < ne) secondSpans.add(span.copy(start = ns, end = ne))
            } else {
                if (span.start < safeCursor) {
                    firstSpans.add(span.copy(end = safeCursor))
                }
                val ne = span.end - afterStart
                if (ne > 0) {
                    secondSpans.add(span.copy(start = 0, end = ne))
                }
            }
        }

        val nextType = when (block.type) {
            BlockType.BULLET_LIST, BlockType.NUMBERED_LIST -> block.type
            else -> BlockType.PARAGRAPH
        }

        val firstBlock = block.copy(text = firstText, spans = firstSpans)
        val secondBlock = TextBlock(
            type = nextType,
            alignment = block.alignment,
            text = secondText,
            spans = secondSpans
        )
        return firstBlock to secondBlock
    }

    fun mergeBlocks(first: TextBlock, second: TextBlock): TextBlock {
        val offset = first.text.length
        val shifted = second.spans.map {
            it.copy(start = it.start + offset, end = it.end + offset)
        }
        return first.copy(
            text = first.text + second.text,
            spans = first.spans + shifted
        )
    }

    fun adjustSpansOnTextChange(
        oldText: String,
        newText: String,
        oldSpans: List<FormatSpan>
    ): List<FormatSpan> {
        if (oldText == newText || oldSpans.isEmpty()) return oldSpans

        var prefix = 0
        val minLen = minOf(oldText.length, newText.length)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) {
            prefix++
        }

        var oldSuffix = oldText.length
        var newSuffix = newText.length
        while (oldSuffix > prefix && newSuffix > prefix && oldText[oldSuffix - 1] == newText[newSuffix - 1]) {
            oldSuffix--
            newSuffix--
        }

        val deletedCount = oldSuffix - prefix
        val insertedCount = newSuffix - prefix
        val delta = insertedCount - deletedCount

        return oldSpans.mapNotNull { span ->
            var s = span.start
            var e = span.end
            if (e <= prefix) {
                // Completely before edit
                span
            } else if (s >= oldSuffix) {
                // Completely after edit
                s = (s + delta).coerceIn(0, newText.length)
                e = (e + delta).coerceIn(0, newText.length)
                if (s < e) span.copy(start = s, end = e) else null
            } else {
                // Overlaps edit
                if (s >= prefix) {
                    s = (prefix + insertedCount).coerceIn(0, newText.length)
                }
                e = if (e <= oldSuffix) {
                    prefix
                } else {
                    (e + delta).coerceIn(0, newText.length)
                }
                if (s < e) span.copy(start = s, end = e) else null
            }
        }
    }
}
