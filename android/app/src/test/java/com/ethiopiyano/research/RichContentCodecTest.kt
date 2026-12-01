package com.ethiopiyano.research

import com.ethiopiyano.research.data.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RichContentCodecTest {

    @Test
    fun encodeAndDecode_preservesBlocksAndSpansAndImages() {
        val blocks = listOf(
            TextBlock(
                id = "b1",
                type = BlockType.HEADING_1,
                alignment = TextAlignType.START,
                text = "Jesus and the Father",
                spans = listOf(FormatSpan(0, 5, SpanStyleType.BOLD))
            ),
            ImageBlock(
                id = "img1",
                attachmentId = "att-123",
                localPath = "/tmp/screenshot.png",
                caption = "John 14:28 comparison"
            ),
            TextBlock(
                id = "b2",
                type = BlockType.BULLET_LIST,
                text = "Personal analysis point",
                spans = listOf(FormatSpan(0, 8, SpanStyleType.HIGHLIGHT))
            )
        )

        val encoded = RichContentCodec.encode(blocks)
        val decoded = RichContentCodec.decode(encoded)

        assertEquals(3, decoded.size)
        val first = decoded[0] as TextBlock
        assertEquals(BlockType.HEADING_1, first.type)
        assertEquals("Jesus and the Father", first.text)
        assertEquals(1, first.spans.size)

        val second = decoded[1] as ImageBlock
        assertEquals("att-123", second.attachmentId)
        assertEquals("John 14:28 comparison", second.caption)

        val plain = RichContentCodec.extractPlainText(decoded)
        assertTrue(plain.contains("Jesus and the Father"))
        assertTrue(plain.contains("John 14:28 comparison"))
        assertTrue(plain.contains("Personal analysis point"))
    }

    @Test
    fun splitBlockAtCursor_splitsParagraphAndPreservesSpans() {
        val block = TextBlock(
            id = "b1",
            type = BlockType.HEADING_1,
            text = "Hello World",
            spans = listOf(
                FormatSpan(0, 5, SpanStyleType.BOLD),
                FormatSpan(6, 11, SpanStyleType.ITALIC)
            )
        )

        val (first, second) = RichContentCodec.splitBlockAtCursor(block, 5)
        assertEquals("Hello", first.text)
        assertEquals(BlockType.HEADING_1, first.type)
        assertEquals(listOf(FormatSpan(0, 5, SpanStyleType.BOLD)), first.spans)

        assertEquals(" World", second.text)
        assertEquals(BlockType.PARAGRAPH, second.type)
        assertEquals(listOf(FormatSpan(1, 6, SpanStyleType.ITALIC)), second.spans)
    }

    @Test
    fun adjustSpansOnTextChange_shiftsSpansWhenTypingBefore() {
        val oldText = "Hello World"
        val newText = "Say Hello World"
        val oldSpans = listOf(FormatSpan(6, 11, SpanStyleType.BOLD))

        val adjusted = RichContentCodec.adjustSpansOnTextChange(oldText, newText, oldSpans)
        assertEquals(listOf(FormatSpan(10, 15, SpanStyleType.BOLD)), adjusted)
    }

    @Test
    fun normalizeBlocks_splitsLegacyNewlinesIntoSeparateParagraphs() {
        val legacy = listOf(TextBlock(text = "Line one\nLine two", type = BlockType.PARAGRAPH))
        val normalized = RichContentCodec.normalizeBlocks(legacy)
        assertEquals(2, normalized.size)
        assertEquals("Line one", (normalized[0] as TextBlock).text)
        assertEquals("Line two", (normalized[1] as TextBlock).text)
    }
}
