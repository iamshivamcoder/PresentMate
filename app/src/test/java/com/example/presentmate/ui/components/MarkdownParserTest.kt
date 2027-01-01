package com.example.presentmate.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parseMarkdownBlocks_emptyAndBlank_returnsEmptyList() {
        assertTrue(parseMarkdownBlocks("").isEmpty())
        assertTrue(parseMarkdownBlocks("   \n\t\n  ").isEmpty())
    }

    @Test
    fun parseMarkdownBlocks_headingsH1ToH6() {
        val md = """
            # Heading 1
            ## Heading 2 ##
            ### Heading 3
            #### Heading 4
            ##### Heading 5
            ###### Heading 6
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(6, blocks.size)
        for (level in 1..6) {
            val heading = blocks[level - 1] as MarkdownBlock.Heading
            assertEquals(level, heading.level)
            assertEquals("Heading $level", heading.text)
        }
    }

    @Test
    fun parseMarkdownBlocks_paragraphsMergeConsecutiveLinesAndSplitOnBlank() {
        val md = """
            First line
            Second line

            Another paragraph
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(2, blocks.size)
        assertEquals(MarkdownBlock.Paragraph("First line\nSecond line"), blocks[0])
        assertEquals(MarkdownBlock.Paragraph("Another paragraph"), blocks[1])
    }

    @Test
    fun parseMarkdownBlocks_fencedCodeBlock_withAndWithoutLanguage() {
        val md = """
            ```kotlin
            fun greet() {
                println("hi")
            }
            ```

            ```
            plain text
            ```
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(2, blocks.size)
        assertEquals(
            MarkdownBlock.CodeBlock(
                language = "kotlin",
                code = "fun greet() {\n    println(\"hi\")\n}"
            ),
            blocks[0]
        )
        assertEquals(
            MarkdownBlock.CodeBlock(
                language = "",
                code = "plain text"
            ),
            blocks[1]
        )
    }

    @Test
    fun parseMarkdownBlocks_unclosedTrailingFence_isHandledGracefully() {
        val md = "```python\nprint('hello')\nx = 1"
        val blocks = parseMarkdownBlocks(md)
        assertEquals(1, blocks.size)
        assertEquals(
            MarkdownBlock.CodeBlock(
                language = "python",
                code = "print('hello')\nx = 1"
            ),
            blocks[0]
        )
    }

    @Test
    fun parseMarkdownBlocks_longerFenceDoesNotCloseOnShorterFence() {
        val md = """
            ````markdown
            ```kotlin
            val x = 1
            ```
            ````
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(1, blocks.size)
        assertEquals(
            MarkdownBlock.CodeBlock(
                language = "markdown",
                code = "```kotlin\nval x = 1\n```"
            ),
            blocks[0]
        )
    }

    @Test
    fun parseMarkdownBlocks_unorderedAndNestedLists() {
        val md = """
            - Item 1
              * Nested 1a
                + Deep 1ai
            • Bullet item
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(4, blocks.size)
        assertEquals(MarkdownBlock.UnorderedListItem(0, "Item 1"), blocks[0])
        assertEquals(MarkdownBlock.UnorderedListItem(1, "Nested 1a"), blocks[1])
        assertEquals(MarkdownBlock.UnorderedListItem(2, "Deep 1ai"), blocks[2])
        assertEquals(MarkdownBlock.UnorderedListItem(0, "Bullet item"), blocks[3])
    }

    @Test
    fun parseMarkdownBlocks_unorderedList_tabIndentation() {
        val md = "- Root\n\t- Child"
        val blocks = parseMarkdownBlocks(md)
        assertEquals(2, blocks.size)
        assertEquals(MarkdownBlock.UnorderedListItem(0, "Root"), blocks[0])
        assertEquals(MarkdownBlock.UnorderedListItem(1, "Child"), blocks[1])
    }

    @Test
    fun parseMarkdownBlocks_orderedLists_withIndentationAndNumbers() {
        val md = """
            1. First
            2. Second
              10. Nested ten
            3) Third
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(4, blocks.size)
        assertEquals(MarkdownBlock.OrderedListItem(0, 1, "First"), blocks[0])
        assertEquals(MarkdownBlock.OrderedListItem(0, 2, "Second"), blocks[1])
        assertEquals(MarkdownBlock.OrderedListItem(1, 10, "Nested ten"), blocks[2])
        assertEquals(MarkdownBlock.OrderedListItem(0, 3, "Third"), blocks[3])
    }

    @Test
    fun parseMarkdownBlocks_blockquotes_mergeConsecutiveLines() {
        val md = """
            > Line one
            > Line two

            > Separate quote
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(2, blocks.size)
        assertEquals(MarkdownBlock.BlockQuote("Line one\nLine two"), blocks[0])
        assertEquals(MarkdownBlock.BlockQuote("Separate quote"), blocks[1])
    }

    @Test
    fun parseMarkdownBlocks_horizontalRules_notConfusedWithLists() {
        val md = """
            ---

            ***

            ___

            - - -
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(4, blocks.size)
        blocks.forEach { assertEquals(MarkdownBlock.HorizontalRule, it) }
    }

    @Test
    fun parseMarkdownBlocks_table_withAlignmentsAndEscapedPipe() {
        val md = """
            | Name | Score | Status |
            | :--- | :---: | ---: |
            | Alice | 95 | A\|B |
            | Bob | 80 |
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(1, blocks.size)
        val table = blocks[0] as MarkdownBlock.Table
        assertEquals(listOf("Name", "Score", "Status"), table.headers)
        assertEquals(
            listOf(TableAlignment.LEFT, TableAlignment.CENTER, TableAlignment.RIGHT),
            table.alignments
        )
        assertEquals(2, table.rows.size)
        assertEquals(listOf("Alice", "95", "A|B"), table.rows[0])
        assertEquals(listOf("Bob", "80", ""), table.rows[1])
    }

    @Test
    fun parseMarkdownBlocks_mixedDocument_andCRLFLineEndings() {
        val md = "# Summary\r\nIntro text\r\n- Point A\r\n1. Step 1\r\n> Note\r\n---\r\n```sh\r\necho ok\r\n```\r\n| K | V |\r\n| --- | --- |\r\n| a | 1 |"
        val blocks = parseMarkdownBlocks(md)

        assertEquals(8, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks[2] is MarkdownBlock.UnorderedListItem)
        assertTrue(blocks[3] is MarkdownBlock.OrderedListItem)
        assertTrue(blocks[4] is MarkdownBlock.BlockQuote)
        assertTrue(blocks[5] is MarkdownBlock.HorizontalRule)
        assertTrue(blocks[6] is MarkdownBlock.CodeBlock)
        assertTrue(blocks[7] is MarkdownBlock.Table)
    }

    @Test
    fun splitTableRow_handlesNoOuterPipesAndEscapedPipes() {
        assertEquals(listOf("A", "B|C", "D"), splitTableRow("""A | B\|C | D"""))
    }

    @Test
    fun isValidHttpUrl_validatesSchemesStrictly() {
        assertTrue(isValidHttpUrl("https://example.com"))
        assertTrue(isValidHttpUrl("http://example.com/path?a=1"))
        assertTrue(isValidHttpUrl("  HTTPS://EXAMPLE.COM  "))
        assertFalse(isValidHttpUrl("javascript:alert(1)"))
        assertFalse(isValidHttpUrl("file:///etc/passwd"))
        assertFalse(isValidHttpUrl("ftp://example.com"))
        assertFalse(isValidHttpUrl(""))
    }
}
