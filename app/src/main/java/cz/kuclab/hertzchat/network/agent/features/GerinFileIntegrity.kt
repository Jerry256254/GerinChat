package cz.kuclab.hertzchat.network.agent.features

import java.io.File
import java.security.MessageDigest

/** True when [value] is exactly a sha256 hex digest (64 hex characters, any case). */
fun isValidSha256Hex(value: String): Boolean = value.matches(Regex("[0-9a-fA-F]{64}"))

/** Lowercase sha256 hex of the whole file, used to verify downloads against server metadata. */
fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { byte ->
        (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
    }
}

/** Verifies [file] against an expected sha256 hex digest (any case). */
fun verifyFileChecksum(file: File, expectedSha256Hex: String): Boolean {
    require(isValidSha256Hex(expectedSha256Hex)) { "Expected checksum is not sha256 hex" }
    return sha256Hex(file).equals(expectedSha256Hex.lowercase(), ignoreCase = true)
}
