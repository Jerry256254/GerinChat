package cz.kuclab.hertzchat.network.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinStructuredContentJsonTest {

    private fun spaces(body: String): List<AgentSpaceAttachment> =
        GerinStructuredContentJson.parseSpaces(GerinStructuredContentJson.parseElement(body))

    private fun content(body: String): AgentStructuredContent? =
        GerinStructuredContentJson.parseContent(GerinStructuredContentJson.parseElement(body))

    private fun spaceJson(
        id: String = "space-1",
        name: String = "My Space",
        url: String = "https://heygerin.com/app/spaces/space-1",
        public: String = "true",
    ): String = """{"id":"$id","name":"$name","url":"$url","public":$public}"""

    // --- Space validation ---

    @Test
    fun `valid public space parses with canonical url`() {
        val parsed = spaces("[${spaceJson()}]")
        assertEquals(1, parsed.size)
        val space = parsed.single()
        assertEquals("space-1", space.id)
        assertEquals("My Space", space.name)
        assertTrue(space.isPublic)
        assertTrue(space.canOpen)
    }

    @Test
    fun `private space parses but cannot be opened`() {
        val parsed = spaces("[${spaceJson(public = "false")}]")
        assertEquals(1, parsed.size)
        assertFalse(parsed.single().isPublic)
        assertFalse(parsed.single().canOpen)
    }

    @Test
    fun `missing or non-boolean public flag fails closed`() {
        assertTrue(spaces("""[{"id":"space-1","name":"S","url":"https://heygerin.com/app/spaces/space-1"}]""").isEmpty())
        assertTrue(spaces("[${spaceJson(public = "\"true\"")}]").isEmpty())
        assertTrue(spaces("[${spaceJson(public = "1")}]").isEmpty())
        assertTrue(spaces("[${spaceJson(public = "null")}]").isEmpty())
    }

    @Test
    fun `non-canonical space urls are rejected`() {
        val badUrls = listOf(
            "http://heygerin.com/app/spaces/space-1",           // wrong scheme
            "https://evil.com/app/spaces/space-1",              // wrong host
            "https://sub.heygerin.com/app/spaces/space-1",      // subdomain
            "https://heygerin.com/app/spaces/other-id",         // id mismatch
            "https://heygerin.com/app/spaces/space-1?x=1",      // query
            "https://heygerin.com/app/spaces/space-1#frag",     // fragment
            "https://heygerin.com:8443/app/spaces/space-1",     // port
            "https://user@heygerin.com/app/spaces/space-1",     // userinfo
            "https://heygerin.com/app/other/space-1",           // wrong path
            "https://heygerin.com.evil.com/app/spaces/space-1", // lookalike host
        )
        for (url in badUrls) {
            assertTrue("accepted $url", spaces("[${spaceJson(url = url)}]").isEmpty())
        }
    }

    @Test
    fun `canonical url accepts default port and trailing slash`() {
        assertEquals(1, spaces("[${spaceJson(url = "https://heygerin.com:443/app/spaces/space-1")}]").size)
        assertEquals(1, spaces("[${spaceJson(url = "https://heygerin.com/app/spaces/space-1/")}]").size)
    }

    @Test
    fun `invalid space ids and names are dropped individually`() {
        assertTrue(spaces("[${spaceJson(id = "../etc")}]").isEmpty())
        assertTrue(spaces("[${spaceJson(id = ".")}]").isEmpty())
        assertTrue(spaces("[${spaceJson(id = "a b")}]").isEmpty())
        assertTrue(spaces("[${spaceJson(id = "x".repeat(129))}]").isEmpty())
        assertTrue(spaces("[${spaceJson(name = "   ")}]").isEmpty())
        // One bad apple does not blank the valid siblings.
        val parsed = spaces("[${spaceJson(id = "bad id")},${spaceJson(id = "space-2", url = "https://heygerin.com/app/spaces/space-2")}]")
        assertEquals(listOf("space-2"), parsed.map { it.id })
    }

    @Test
    fun `duplicate space ids are deduplicated and the list is capped`() {
        val duplicates = spaces("[${spaceJson()},${spaceJson()}]")
        assertEquals(1, duplicates.size)
        val many = (1..30).joinToString(",") { index ->
            spaceJson(id = "space-$index", url = "https://heygerin.com/app/spaces/space-$index")
        }
        assertEquals(GerinStructuredContentContract.MAX_SPACES, spaces("[$many]").size)
    }

    @Test
    fun `non-array spaces payload parses to empty`() {
        assertTrue(spaces("""{"id":"space-1"}""").isEmpty())
        assertTrue(spaces("null").isEmpty())
        assertTrue(spaces("not json at all").isEmpty())
    }

    // --- Content block validation ---

    @Test
    fun `wrong or missing format fails closed to null`() {
        assertNull(content("""{"format":"html","blocks":[{"type":"markdown","text":"hi"}]}"""))
        assertNull(content("""{"blocks":[{"type":"markdown","text":"hi"}]}"""))
        assertNull(content("null"))
        assertNull(content("not json"))
    }

    @Test
    fun `missing, malformed or empty blocks fail closed to null`() {
        assertNull(content("""{"format":"github-flavored-markdown"}"""))
        assertNull(content("""{"format":"github-flavored-markdown","blocks":{}}"""))
        assertNull(content("""{"format":"github-flavored-markdown","blocks":[]}"""))
        assertNull(content("""{"format":"github-flavored-markdown","blocks":[{"type":"unknown"}]}"""))
        assertNull(content("""{"format":"github-flavored-markdown","blocks":[42,null]}"""))
    }

    @Test
    fun `markdown block keeps raw text and optional sanitized html`() {
        val parsed = content(
            """{"format":"github-flavored-markdown","blocks":[
                {"type":"markdown","text":"# Hello","html":"<h1>Hello</h1>"}
            ]}""",
        )
        assertNotNull(parsed)
        val block = parsed!!.blocks.single() as AgentContentBlock.Markdown
        assertEquals("# Hello", block.text)
        assertEquals("<h1>Hello</h1>", block.html)
    }

    @Test
    fun `markdown block without text is dropped but siblings survive`() {
        val parsed = content(
            """{"format":"github-flavored-markdown","blocks":[
                {"type":"markdown","html":"<p>x</p>"},
                {"type":"markdown","text":"kept"}
            ]}""",
        )
        assertNotNull(parsed)
        assertEquals(1, parsed!!.blocks.size)
        assertEquals("kept", (parsed.blocks.single() as AgentContentBlock.Markdown).text)
    }

    @Test
    fun `oversized html degrades to absent while raw text survives`() {
        val hugeHtml = "x".repeat(GerinStructuredContentContract.MAX_HTML_CHARS + 1)
        val parsed = content(
            """{"format":"github-flavored-markdown","blocks":[
                {"type":"markdown","text":"kept","html":"$hugeHtml"}
            ]}""",
        )
        val block = parsed!!.blocks.single() as AgentContentBlock.Markdown
        assertEquals("kept", block.text)
        assertNull(block.html)
    }

    @Test
    fun `blocks are capped at the local maximum`() {
        val blocks = (1..60).joinToString(",") { """{"type":"markdown","text":"line $it"}""" }
        val parsed = content("""{"format":"github-flavored-markdown","blocks":[$blocks]}""")
        assertEquals(GerinStructuredContentContract.MAX_BLOCKS, parsed!!.blocks.size)
    }

    // --- Widget validation ---

    private fun contentWithWidget(widgetJson: String): AgentStructuredContent? =
        content(
            """{"format":"github-flavored-markdown","blocks":[
                {"type":"widget","widget":$widgetJson}
            ]}""",
        )

    private fun widgetOf(widgetJson: String): AgentWidget? =
        contentWithWidget(widgetJson)?.blocks?.singleOrNull()?.let {
            (it as? AgentContentBlock.Widget)?.widget
        }

    @Test
    fun `unknown widget version or type fails closed`() {
        assertNull(widgetOf("""{"version":2,"type":"card","facts":[]}"""))
        assertNull(widgetOf("""{"version":"1","type":"card","facts":[]}"""))
        assertNull(widgetOf("""{"version":1,"type":"unknown"}"""))
        assertNull(widgetOf("""{"type":"card","facts":[]}"""))
        assertNull(content("""{"format":"github-flavored-markdown","blocks":[{"type":"widget"}]}"""))
    }

    @Test
    fun `widget json over 16000 chars is dropped`() {
        val hugeTitle = "t".repeat(GerinStructuredContentContract.MAX_WIDGET_JSON_CHARS)
        assertNull(widgetOf("""{"version":1,"type":"card","title":"$hugeTitle","facts":[]}"""))
    }

    @Test
    fun `card widget parses facts within limits`() {
        val widget = widgetOf(
            """{"version":1,"type":"card","title":"Summary","description":"Q3",
                "facts":[{"label":"Revenue","value":"1200"},{"label":"Cost","value":"300"}]}""",
        ) as? AgentWidget.Card
        assertNotNull(widget)
        assertEquals("Summary", widget!!.title)
        assertEquals("Q3", widget.description)
        assertEquals(2, widget.facts.size)
        assertEquals("Revenue", widget.facts[0].label)
        assertEquals("1200", widget.facts[0].value)
    }

    @Test
    fun `card widget allows at most 6 facts`() {
        val six = (1..6).joinToString(",") { """{"label":"l$it","value":"v$it"}""" }
        val seven = (1..7).joinToString(",") { """{"label":"l$it","value":"v$it"}""" }
        assertNotNull(widgetOf("""{"version":1,"type":"card","title":"T","facts":[$six]}"""))
        assertNull(widgetOf("""{"version":1,"type":"card","title":"T","facts":[$seven]}"""))
    }

    @Test
    fun `card fact label boundary is exactly 80 chars`() {
        val label80 = "l".repeat(80)
        val label81 = "l".repeat(81)
        val at80 = widgetOf("""{"version":1,"type":"card","title":"T","facts":[{"label":"$label80","value":"v"}]}""") as? AgentWidget.Card
        assertNotNull("80-char label must be accepted", at80)
        assertEquals(label80, at80!!.facts.single().label)
        assertNull("81-char label must fail closed",
            widgetOf("""{"version":1,"type":"card","title":"T","facts":[{"label":"$label81","value":"v"}]}"""))
    }

    @Test
    fun `card fact value boundary is exactly 300 chars`() {
        val value300 = "v".repeat(300)
        val value301 = "v".repeat(301)
        val at300 = widgetOf("""{"version":1,"type":"card","title":"T","facts":[{"label":"l","value":"$value300"}]}""") as? AgentWidget.Card
        assertNotNull("300-char value must be accepted", at300)
        assertEquals(value300, at300!!.facts.single().value)
        assertNull("301-char value must fail closed",
            widgetOf("""{"version":1,"type":"card","title":"T","facts":[{"label":"l","value":"$value301"}]}"""))
    }

    @Test
    fun `card fact validators reject blank and control characters`() {
        assertNull(validCardFactLabel(""))
        assertNull(validCardFactLabel("   "))
        assertNull(validCardFactLabel("a\nb"))
        assertNull(validCardFactValue(""))
        assertNull(validCardFactValue("a\tb"))
        assertEquals("ok", validCardFactLabel("ok"))
        assertEquals("ok", validCardFactValue("ok"))
        // The shared default stays 240 for other widget text fields.
        assertNull(validWidgetText("x".repeat(241)))
        assertNotNull(validWidgetText("x".repeat(240)))
    }

    @Test
    fun `tasks widget validates items and done flags`() {
        val widget = widgetOf(
            """{"version":1,"type":"tasks","title":"Plan","items":[
                {"label":"one","done":true,"note":"ok"},{"label":"two","done":false}
            ]}""",
        ) as? AgentWidget.Tasks
        assertNotNull(widget)
        assertEquals(2, widget!!.items.size)
        assertTrue(widget.items[0].done)
        assertFalse(widget.items[1].done)

        // done must be a real boolean literal.
        assertNull(widgetOf("""{"version":1,"type":"tasks","title":"Plan","items":[{"label":"one"}]}"""))
        assertNull(widgetOf("""{"version":1,"type":"tasks","title":"Plan","items":[{"label":"one","done":"true"}]}"""))
        assertNull(widgetOf("""{"version":1,"type":"tasks","title":"Plan","items":[{"done":true}]}"""))
    }

    @Test
    fun `tasks widget allows at most 12 items`() {
        val twelve = (1..12).joinToString(",") { """{"label":"t$it","done":false}""" }
        val thirteen = (1..13).joinToString(",") { """{"label":"t$it","done":false}""" }
        assertNotNull(widgetOf("""{"version":1,"type":"tasks","title":"Plan","items":[$twelve]}"""))
        assertNull(widgetOf("""{"version":1,"type":"tasks","title":"Plan","items":[$thirteen]}"""))
    }

    @Test
    fun `bar chart widget validates points and values`() {
        val widget = widgetOf(
            """{"version":1,"type":"bar-chart","title":"Months","unit":"Kc","points":[
                {"label":"Jan","value":10},{"label":"Feb","value":2.5}
            ]}""",
        ) as? AgentWidget.BarChart
        assertNotNull(widget)
        assertEquals(2, widget!!.points.size)
        assertEquals(10.0, widget.points[0].value, 0.0001)
        assertEquals(2.5, widget.points[1].value, 0.0001)

        assertNull(widgetOf("""{"version":1,"type":"bar-chart","title":"M","points":[{"label":"Jan","value":-1}]}"""))
        assertNull(widgetOf("""{"version":1,"type":"bar-chart","title":"M","points":[{"label":"Jan","value":"10"}]}"""))
        assertNull(widgetOf("""{"version":1,"type":"bar-chart","title":"M","points":[{"value":10}]}"""))
        assertNull(widgetOf("""{"version":1,"type":"bar-chart","title":"M","points":[{"label":"Jan"}]}"""))
    }

    @Test
    fun `bar chart widget allows at most 12 points`() {
        val twelve = (1..12).joinToString(",") { """{"label":"p$it","value":$it}""" }
        val thirteen = (1..13).joinToString(",") { """{"label":"p$it","value":$it}""" }
        assertNotNull(widgetOf("""{"version":1,"type":"bar-chart","title":"M","points":[$twelve]}"""))
        assertNull(widgetOf("""{"version":1,"type":"bar-chart","title":"M","points":[$thirteen]}"""))
    }

    @Test
    fun `proscons widget validates both lists`() {
        val widget = widgetOf(
            """{"version":1,"type":"proscons","title":"Tradeoff","pros":["fast","cheap"],"cons":["fragile"]}""",
        ) as? AgentWidget.ProsCons
        assertNotNull(widget)
        assertEquals(listOf("fast", "cheap"), widget!!.pros)
        assertEquals(listOf("fragile"), widget.cons)

        assertNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":["ok"]}"""))
        assertNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":[1],"cons":[]}"""))
        assertNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":[""],"cons":[]}"""))
    }

    @Test
    fun `proscons widget allows at most 8 entries per side`() {
        val eight = (1..8).joinToString(",") { "\"p$it\"" }
        val nine = (1..9).joinToString(",") { "\"p$it\"" }
        assertNotNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":[$eight],"cons":["c"]}"""))
        assertNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":[$nine],"cons":["c"]}"""))
        assertNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":["p"],"cons":[$nine]}"""))
    }

    @Test
    fun `empty widget collections and empty optional strings fail closed`() {
        assertNull(widgetOf("""{"version":1,"type":"card","title":"T","facts":[]}"""))
        assertNull(widgetOf("""{"version":1,"type":"tasks","title":"T","items":[]}"""))
        assertNull(widgetOf("""{"version":1,"type":"bar-chart","title":"T","points":[]}"""))
        assertNull(widgetOf("""{"version":1,"type":"proscons","title":"T","pros":[],"cons":[]}"""))
        assertNull(widgetOf("""{"version":1,"type":"card","title":"T","description":"","facts":[{"label":"a","value":"b"}]}"""))
    }

    @Test
    fun `missing or oversized title drops the widget`() {
        val hugeTitle = "t".repeat(GerinStructuredContentContract.MAX_TITLE_CHARS + 1)
        assertNull(widgetOf("""{"version":1,"type":"tasks","title":"$hugeTitle","items":[{"label":"a","done":false}]}"""))
        assertNull(widgetOf("""{"version":1,"type":"tasks","items":[{"label":"a","done":false}]}"""))
    }

    @Test
    fun `one malformed widget does not blank valid sibling blocks`() {
        val parsed = content(
            """{"format":"github-flavored-markdown","blocks":[
                {"type":"widget","widget":{"version":1,"type":"card","facts":[{"label":"l"}]}},
                {"type":"markdown","text":"still here"}
            ]}""",
        )
        assertNotNull(parsed)
        assertEquals(1, parsed!!.blocks.size)
        assertEquals("still here", (parsed.blocks.single() as AgentContentBlock.Markdown).text)
    }

    // --- Direct validator tests ---

    @Test
    fun `space id validator matches the path-safe alphabet`() {
        assertTrue(isValidStructuredSpaceId("space-1"))
        assertTrue(isValidStructuredSpaceId("a.b_c-d"))
        assertFalse(isValidStructuredSpaceId(""))
        assertFalse(isValidStructuredSpaceId("."))
        assertFalse(isValidStructuredSpaceId(".."))
        assertFalse(isValidStructuredSpaceId("a/b"))
        assertFalse(isValidStructuredSpaceId("x".repeat(129)))
    }

    @Test
    fun `canonical space url validator is exact`() {
        assertTrue(isCanonicalSpaceUrl("space-1", "https://heygerin.com/app/spaces/space-1"))
        assertFalse(isCanonicalSpaceUrl("space-1", null))
        assertFalse(isCanonicalSpaceUrl("space-1", "https://heygerin.com/app/spaces/space-2"))
        assertFalse(isCanonicalSpaceUrl("bad id", "https://heygerin.com/app/spaces/bad id"))
        assertFalse(isCanonicalSpaceUrl("space-1", "https://heygerin.com/app/spaces/space-1 "))
    }
}
