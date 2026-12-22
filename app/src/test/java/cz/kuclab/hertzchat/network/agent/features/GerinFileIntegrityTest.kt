package cz.kuclab.hertzchat.network.agent.features

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinFileIntegrityTest {
    private val abcDigest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val emptyDigest = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test
    fun `sha256 hex matches the known digest for abc`() {
        val file = File.createTempFile("integrity", ".txt")
        try {
            file.writeText("abc")
            assertEquals(abcDigest, sha256Hex(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `sha256 hex of an empty file matches the known digest`() {
        val file = File.createTempFile("integrity-empty", ".txt")
        try {
            file.writeText("")
            assertEquals(emptyDigest, sha256Hex(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `sha256 hex validation is strict`() {
        assertTrue(isValidSha256Hex(abcDigest))
        assertTrue(isValidSha256Hex(abcDigest.uppercase()))
        assertFalse(isValidSha256Hex(abcDigest.dropLast(1)))
        assertFalse(isValidSha256Hex(abcDigest + "00"))
        assertFalse(isValidSha256Hex("z" + abcDigest.drop(1)))
        assertFalse(isValidSha256Hex(""))
    }

    @Test
    fun `checksum verification accepts matching content in any case`() {
        val file = File.createTempFile("integrity-verify", ".txt")
        try {
            file.writeText("abc")
            assertTrue(verifyFileChecksum(file, abcDigest))
            assertTrue(verifyFileChecksum(file, abcDigest.uppercase()))
            assertFalse(verifyFileChecksum(file, emptyDigest))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `checksum verification rejects a malformed expected digest`() {
        val file = File.createTempFile("integrity-bad", ".txt")
        try {
            file.writeText("abc")
            try {
                verifyFileChecksum(file, "not-hex")
                throw AssertionError("accepted malformed expected checksum")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        } finally {
            file.delete()
        }
    }
}
