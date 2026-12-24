package cz.kuclab.hertzchat.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBlocksTest {
    @Test
    fun `table becomes normalized rows while surrounding prose stays intact`() {
        val blocks = parseMarkdownBlocks(
            "Before\n\n| Name | Value |\n| :--- | ---: |\n| A | 1 |\n| B |\n\nAfter",
        )

        assertEquals(3, blocks.size)
        assertEquals("Before", (blocks[0] as MarkdownBlock.Prose).lines.first())
        val table = blocks[1] as MarkdownBlock.Table
        assertEquals(listOf("Name", "Value"), table.rows[0])
        assertEquals(listOf("A", "1"), table.rows[1])
        assertEquals(listOf("B", ""), table.rows[2])
        assertEquals("After", (blocks[2] as MarkdownBlock.Prose).lines.last())
    }

    @Test
    fun `escaped pipes and code span pipes do not create columns`() {
        assertEquals(
            listOf("a|b", "`c|d`", "plain"),
            splitMarkdownTableRow("| a\\|b | `c|d` | plain |"),
        )
        val table = parseMarkdownBlocks(
            "| A | B |\n|---|---|\n| a\\|b | `c|d` |",
        ).single() as MarkdownBlock.Table
        assertEquals(listOf("a|b", "`c|d`"), table.rows[1])
    }

    @Test
    fun `extra body cells are ignored like GFM`() {
        val table = parseMarkdownBlocks(
            "| A | B |\n|---|---|\n| 1 | 2 | 3 |",
        ).single() as MarkdownBlock.Table
        assertEquals(listOf("1", "2"), table.rows[1])
    }

    @Test
    fun `fenced table examples remain code blocks for backticks and tildes`() {
        listOf("```md", "~~~md").forEach { fence ->
            val blocks = parseMarkdownBlocks(
                "$fence\n| A | B |\n|---|---|\n| 1 | 2 |\n${fence.take(3)}",
            )
            assertEquals(1, blocks.size)
            val code = blocks.single() as MarkdownBlock.Code
            assertEquals("md", code.language)
            assertTrue(code.code.contains("| 1 | 2 |"))
        }
    }

    @Test
    fun `plain fenced code keeps language and body for the copy control`() {
        val code = parseMarkdownBlocks("```js\nconst x = 1;\n```").single() as MarkdownBlock.Code
        assertEquals("js", code.language)
        assertEquals("const x = 1;", code.code)
    }

    @Test
    fun `standalone markdown image and details become their own blocks`() {
        val blocks = parseMarkdownBlocks(
            "Intro\n![Chart](https://heygerin.com/chart.png)\n<details open>\n<summary>More</summary>\nHidden\n</details>",
        )
        assertEquals("Intro", (blocks[0] as MarkdownBlock.Prose).lines.first())
        val image = blocks[1] as MarkdownBlock.Image
        assertEquals("Chart", image.alt)
        assertEquals("https://heygerin.com/chart.png", image.url)
        val details = blocks[2] as MarkdownBlock.Details
        assertEquals("More", details.summary)
        assertEquals("Hidden", details.body)
        assertTrue(details.open)
    }

    @Test
    fun `table after a large prose prefix is still discovered linearly`() {
        val source = buildString {
            repeat(3_000) { append("long agent answer line $it\n") }
            append("| A | B |\n|---|---|\n| 1 | 2 |")
        }
        val blocks = parseMarkdownBlocks(source)
        assertEquals(MarkdownBlock.Table::class, blocks.last()::class)
        assertEquals(listOf("1", "2"), (blocks.last() as MarkdownBlock.Table).rows.last())
    }

    @Test
    fun `pipe text without a matching separator is not a table`() {
        val blocks = parseMarkdownBlocks("a | b\nnot a separator\nc | d")
        assertTrue(blocks.single() is MarkdownBlock.Prose)
        val mismatched = parseMarkdownBlocks("| A | B |\n|---|\n| 1 | 2 |")
        assertTrue(mismatched.single() is MarkdownBlock.Prose)
    }

    @Test
    fun `delimiter alignment is preserved for every column`() {
        val table = parseMarkdownBlocks(
            "| L | C | R | D |\n|:---|:---:|---:|---|\n| a | b | c | d |",
        ).single() as MarkdownBlock.Table
        assertEquals(
            listOf(
                MarkdownColumnAlignment.LEFT,
                MarkdownColumnAlignment.CENTER,
                MarkdownColumnAlignment.RIGHT,
                MarkdownColumnAlignment.DEFAULT,
            ),
            table.alignments,
        )
    }

    @Test
    fun `one column pipe table and CRLF are supported`() {
        val table = parseMarkdownBlocks("| A |\r\n| --- |\r\n| B |").single() as MarkdownBlock.Table
        assertEquals(listOf(listOf("A"), listOf("B")), table.rows)
        assertEquals(listOf(MarkdownColumnAlignment.DEFAULT), table.alignments)
    }

    @Test
    fun `escaped pipe inside a code span remains literal`() {
        assertEquals(
            listOf("`a\\|b`", "c"),
            splitMarkdownTableRow("| `a\\|b` | c |"),
        )
    }

    @Test
    fun `unmatched backtick does not hide later structural pipes`() {
        val table = parseMarkdownBlocks(
            "| A | B |\n|---|---|\n| `unclosed | value |",
        ).single() as MarkdownBlock.Table
        assertEquals(listOf("`unclosed", "value"), table.rows[1])
    }
}
