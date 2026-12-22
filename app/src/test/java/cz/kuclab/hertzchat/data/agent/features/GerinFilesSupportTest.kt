package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.features.AgentFileMeta
import cz.kuclab.hertzchat.network.agent.features.GerinFilesContract
import cz.kuclab.hertzchat.network.agent.features.GerinFilesLocalException
import cz.kuclab.hertzchat.network.agent.features.GerinFilesScopeException
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinFilesSupportTest {
    private fun meta(id: String, size: Long = 1L) = AgentFileMeta(
        id = id,
        filename = "$id.txt",
        mime = "text/plain",
        sizeBytes = size,
        checksum = null,
        createdAtEpochMs = 0L,
    )

    private fun session(scopes: Set<String>) = AgentSession(
        accessToken = "access",
        refreshToken = "refresh",
        expiresAtEpochMs = 0L,
        linkId = "link",
        conversationId = "conversation",
        baselineSeq = 0L,
        scopes = scopes,
    )

    @Test
    fun `display names are sanitized`() {
        assertEquals("file", safeFileDisplayName(null))
        assertEquals("file", safeFileDisplayName("   "))
        assertEquals("file", safeFileDisplayName("/"))
        assertEquals("passwd", safeFileDisplayName("../../etc/passwd"))
        assertEquals("c.txt", safeFileDisplayName("a\\b\\c.txt"))
        assertEquals("a_b.txt", safeFileDisplayName("a\nb.txt"))
        assertEquals(160, safeFileDisplayName("x".repeat(200)).length)
    }

    @Test
    fun `copy within the cap lands completely`() {
        val directory = java.nio.file.Files.createTempDirectory("files-copy").toFile()
        try {
            val destination = File(directory, "nested/out.bin")
            copyStreamWithCap(ByteArrayInputStream(ByteArray(100) { it.toByte() }), destination, 100L)
            assertEquals(100L, destination.length())
            assertEquals(100, destination.readBytes().size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `copy at the exact cap boundary succeeds`() {
        val directory = java.nio.file.Files.createTempDirectory("files-boundary").toFile()
        try {
            val destination = File(directory, "out.bin")
            copyStreamWithCap(ByteArrayInputStream(ByteArray(100)), destination, 100L)
            assertEquals(100L, destination.length())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `copy over the cap fails with E_FILE_TOO_LARGE and deletes the partial file`() {
        val directory = java.nio.file.Files.createTempDirectory("files-overcap").toFile()
        try {
            val destination = File(directory, "out.bin")
            try {
                copyStreamWithCap(ByteArrayInputStream(ByteArray(101)), destination, 100L)
                throw AssertionError("accepted oversized copy")
            } catch (expected: GerinFilesLocalException) {
                assertEquals("E_FILE_TOO_LARGE", expected.code)
            }
            assertFalse(destination.exists())
            assertEquals(0, directory.listFiles()?.size ?: 0)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `appendUniqueFiles appends only unknown ids`() {
        val existing = listOf(meta("a"), meta("b"))
        val incoming = listOf(meta("b"), meta("c"), meta("c"))
        val merged = appendUniqueFiles(existing, incoming)
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test
    fun `appendUniqueFiles with an empty page keeps the list`() {
        val existing = listOf(meta("a"))
        assertEquals(existing, appendUniqueFiles(existing, emptyList()))
    }

    @Test
    fun `prependUniqueFiles puts new uploads first and ignores duplicates`() {
        val existing = listOf(meta("a"), meta("b"))
        assertEquals(listOf("c", "a", "b"), prependUniqueFiles(existing, meta("c")).map { it.id })
        assertEquals(listOf("a", "b"), prependUniqueFiles(existing, meta("a")).map { it.id })
    }

    @Test
    fun `read scope guard accepts readers and rejects write-only sessions`() {
        requireFilesScope(session(setOf(GerinFilesContract.SCOPE_READ)), GerinFilesContract.SCOPE_READ)
        requireFilesScope(
            session(setOf(GerinFilesContract.SCOPE_READ, GerinFilesContract.SCOPE_WRITE)),
            GerinFilesContract.SCOPE_READ,
        )
        try {
            requireFilesScope(session(setOf(GerinFilesContract.SCOPE_WRITE)), GerinFilesContract.SCOPE_READ)
            throw AssertionError("accepted missing read scope")
        } catch (expected: GerinFilesScopeException) {
            assertEquals(GerinFilesContract.SCOPE_READ, expected.requiredScope)
        }
    }

    @Test
    fun `write scope guard accepts writers and rejects read-only sessions`() {
        requireFilesScope(session(setOf(GerinFilesContract.SCOPE_WRITE)), GerinFilesContract.SCOPE_WRITE)
        try {
            requireFilesScope(session(setOf(GerinFilesContract.SCOPE_READ)), GerinFilesContract.SCOPE_WRITE)
            throw AssertionError("accepted missing write scope")
        } catch (expected: GerinFilesScopeException) {
            assertEquals(GerinFilesContract.SCOPE_WRITE, expected.requiredScope)
        }
    }

    @Test
    fun `scope guard rejects sessions without any scopes`() {
        try {
            requireFilesScope(session(emptySet()), GerinFilesContract.SCOPE_READ)
            throw AssertionError("accepted empty scopes")
        } catch (expected: GerinFilesScopeException) {
            // expected
        }
        try {
            requireFilesScope(session(emptySet()), GerinFilesContract.SCOPE_WRITE)
            throw AssertionError("accepted empty scopes")
        } catch (expected: GerinFilesScopeException) {
            // expected
        }
    }

    @Test
    fun `error codes map to stable UI values`() {
        assertEquals("E_FILE_NOT_FOUND", filesErrorCode(AgentApiException(404, "E_FILE_NOT_FOUND")))
        assertEquals("E_STORAGE_FULL", filesErrorCode(AgentApiException(413, "E_STORAGE_FULL")))
        assertEquals("E_INVALID_FILE", filesErrorCode(GerinFilesLocalException("E_INVALID_FILE", "empty")))
        assertEquals("E_FILE_TOO_LARGE", filesErrorCode(GerinFilesLocalException("E_FILE_TOO_LARGE", "big")))
        assertEquals(
            GerinFilesContract.ERROR_SCOPE_DENIED,
            filesErrorCode(GerinFilesScopeException(GerinFilesContract.SCOPE_WRITE)),
        )
        assertEquals("NOT_PAIRED", filesErrorCode(GerinFilesNotPairedException()))
        assertEquals("FILES_CONTRACT_ERROR", filesErrorCode(AgentContractException("bad")))
        assertEquals("FILES_NETWORK_ERROR", filesErrorCode(IOException("offline")))
    }

    @Test
    fun `local error codes match the server code family`() {
        assertTrue(GerinFilesContract.LOCAL_ERROR_CODES.contains("E_INVALID_FILE"))
        assertTrue(GerinFilesContract.LOCAL_ERROR_CODES.contains("E_FILE_TOO_LARGE"))
        assertTrue(GerinFilesContract.LOCAL_ERROR_CODES.contains(GerinFilesContract.ERROR_SCOPE_DENIED))
        assertTrue(GerinFilesContract.ERROR_CODES.contains("E_INVALID_FILE"))
        assertTrue(GerinFilesContract.ERROR_CODES.contains("E_FILE_TOO_LARGE"))
    }

    @Test
    fun `not paired exception carries a stable message`() {
        assertTrue(GerinFilesNotPairedException().message!!.contains("not paired"))
    }
}
