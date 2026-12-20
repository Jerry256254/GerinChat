package cz.kuclab.hertzchat.ui.migration

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class QrMigrationViewModel @Inject constructor(
    private val identityKeyManager: IdentityKeyManager,
) : ViewModel() {

    fun exportPayload(): String? = runCatching { identityKeyManager.exportIdentityJson() }.getOrNull()

    fun importPayload(json: String): Boolean = runCatching {
        identityKeyManager.importIdentityJson(json)
    }.isSuccess

    fun restartApp(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        // The import is already synchronously committed. Let Android finish the old task
        // normally instead of exitProcess(), which could kill pending service/preference work.
        (context as? Activity)?.finishAffinity()
    }
}
