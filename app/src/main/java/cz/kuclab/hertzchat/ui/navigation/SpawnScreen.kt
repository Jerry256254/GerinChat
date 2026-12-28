package cz.kuclab.hertzchat.ui.navigation

/** Cold-start screens a signed-in user can choose. Default is Gerin chat. */
object SpawnScreen {
    const val GERIN = Routes.GERIN_AGENT
    const val CHAT_LIST = Routes.CHAT_LIST
    const val CONTACTS = Routes.CONTACTS
    const val PROFILE = Routes.PROFILE
    const val DEFAULT = GERIN

    val options: List<String> = listOf(GERIN, CHAT_LIST, CONTACTS, PROFILE)

    fun sanitize(value: String?): String =
        if (value != null && value in options) value else DEFAULT
}

/** Cold start with an identity opens the chosen spawn screen. Without identity, onboarding stays. */
internal fun signedInStartDestination(hasIdentity: Boolean, spawnScreen: String = SpawnScreen.DEFAULT): String =
    if (hasIdentity) SpawnScreen.sanitize(spawnScreen) else Routes.ONBOARDING
