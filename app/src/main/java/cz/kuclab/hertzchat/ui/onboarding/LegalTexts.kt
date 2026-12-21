package cz.kuclab.hertzchat.ui.onboarding

import android.content.Context
import androidx.annotation.RawRes
import cz.kuclab.hertzchat.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Legal documents shown from the onboarding screen. The texts live in raw Markdown
 * resources (res/raw/terms.md, res/raw/privacy.md + locale-qualified raw-en, raw-de,
 * raw-es, raw-fr, raw-ru, raw-uk folders; the default raw/ folder is Czech, matching
 * the default values/ strings), so every locale gets a real translation instead of the
 * old hardcoded Czech constants.
 */
enum class LegalDocument(@RawRes val rawRes: Int) {
    TERMS(R.raw.terms),
    PRIVACY(R.raw.privacy),
}

/**
 * Reads [document] from raw resources on [Dispatchers.IO] - never on the main thread.
 * Android resolves the locale-qualified raw folder for the current configuration, so
 * the returned text is already localized. Legal documents are plain UTF-8 text with
 * numbered sections and bare URLs, displayed verbatim in a scrolling dialog.
 */
suspend fun loadLegalDocument(context: Context, document: LegalDocument): String =
    withContext(Dispatchers.IO) {
        context.resources.openRawResource(document.rawRes)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
    }
