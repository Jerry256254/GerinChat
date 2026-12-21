package cz.kuclab.hertzchat.locale

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LocaleResourceParityTest {
    private val resRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
        .map { File(it, "app/src/main/res") }
        .first { it.isDirectory }

    @Test
    fun `every shipped locale has exactly the default string keys without duplicates`() {
        val defaultKeys = stringFiles(File(resRoot, "values")).flatMap(::readStrings).map { it.name }.toSet()
        val localeDirs = resRoot.listFiles { file ->
            file.isDirectory && file.name.startsWith("values") && stringFiles(file).isNotEmpty()
        }.orEmpty()
        assertTrue(localeDirs.size >= 7)
        localeDirs.forEach { dir ->
            val entries = stringFiles(dir).flatMap(::readStrings)
            val names = entries.map { it.name }
            assertEquals("Duplicate string key in ${dir.name}", names.size, names.toSet().size)
            assertEquals("String key mismatch in ${dir.name}", defaultKeys, names.toSet())
        }
    }

    @Test
    fun `translations preserve positional formatting arguments`() {
        val defaultArgs = stringFiles(File(resRoot, "values")).flatMap(::readStrings)
            .associate { it.name to placeholders(it.value) }
        val localeDirs = resRoot.listFiles { file ->
            file.isDirectory && file.name.startsWith("values-") && stringFiles(file).isNotEmpty()
        }.orEmpty()
        localeDirs.forEach { dir ->
            stringFiles(dir).flatMap(::readStrings).forEach { entry ->
                val expected = defaultArgs[entry.name]
                if (expected != null) {
                    assertEquals(
                        "Formatting mismatch for ${entry.name} in ${dir.name}",
                        expected,
                        placeholders(entry.value),
                    )
                }
            }
        }
    }

    private fun stringFiles(dir: File): List<File> = dir.listFiles { _, name ->
        name.startsWith("strings") && name.endsWith(".xml")
    }?.sortedBy { it.name }?.toList().orEmpty()

    private fun readStrings(file: File): List<StringEntry> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length).map { index ->
            val element = nodes.item(index) as Element
            StringEntry(element.getAttribute("name"), element.textContent)
        }
    }

    private fun placeholders(value: String): Set<String> =
        Regex("%\\d+\\$(?:\\.\\d+)?[a-zA-Z%]").findAll(value).map { it.value }.toSet()

    private data class StringEntry(val name: String, val value: String)
}
