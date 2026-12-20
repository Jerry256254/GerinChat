package cz.kuclab.hertzchat.crypto

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnonymousNicknameGeneratorTest {
    @Test
    fun generatedNamesAreEnglishAsciiAndKeepTheLegacyShape() {
        val random = Random(20260928L)
        repeat(1_000) {
            val name = AnonymousNicknameGenerator.generate(random)
            assertTrue(name, name.matches(Regex("[A-Z][a-z]+[A-Z][a-z]+([0-9]|[1-9][0-9]{1,3})")))
            assertTrue(name, name.all { it.code in 0..127 })
        }
    }

    @Test
    fun seededRandomIsReproducibleForTests() {
        val first = AnonymousNicknameGenerator.generate(Random(42L))
        val second = AnonymousNicknameGenerator.generate(Random(42L))
        assertEquals(first, second)
    }
}
