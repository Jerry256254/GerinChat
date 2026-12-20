package cz.kuclab.hertzchat.crypto

import java.security.SecureRandom
import java.util.Random

/** Generates the default display name without changing the existing QR/mention format. */
internal object AnonymousNicknameGenerator {
    private val adjectives = listOf(
        "Quick", "Silent", "Blue", "Shadow", "Wild", "Free", "Bright", "Cold",
        "Swift", "Calm", "Bold", "Gray", "Rapid", "Soft", "Keen", "Dark",
    )
    private val animals = listOf(
        "Falcon", "Wolf", "Lynx", "Hawk", "Fox", "Eagle", "Tiger", "Dolphin",
        "Raven", "Otter", "Badger", "Heron", "Viper", "Bison", "Crane", "Mole",
    )

    fun generate(random: Random = SecureRandom()): String {
        val adjective = adjectives[random.nextInt(adjectives.size)]
        val animal = animals[random.nextInt(animals.size)]
        return "$adjective$animal${random.nextInt(10000)}"
    }
}
