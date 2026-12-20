package cz.kuclab.hertzchat.ui.onboarding

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.IdentityStatus
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.common.LanguagePickerRow

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    onRestoreFromQr: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var showLegalText by remember { mutableStateOf<String?>(null) }
    val status = state.identityStatus
    val fresh = status == IdentityStatus.MISSING
    val unreadable = status == IdentityStatus.UNREADABLE

    LaunchedEffect(status) {
        if (status == IdentityStatus.READY) onFinished()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GlassAmbientBackground()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.onboarding_welcome_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.onboarding_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AppCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    LanguagePickerRow(
                        label = stringResource(R.string.onboarding_language_label),
                        currentCode = state.languageCode,
                        onChange = viewModel::onLanguageChange,
                    )
                }
            }

            if (status == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AtomSpinner(color = MaterialTheme.colorScheme.primary, size = 20.dp)
                    Text("  Kontroluji uloženou identitu…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (unreadable) {
                AppCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Uložená identita je nečitelná nebo nekonzistentní", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Novou identitu teď nevytvoříme, aby se nepřepsala ta původní. Obnov ji QR kódem na čisté instalaci. " +
                                "Pokud jsou v appce stará data, nejdřív je vymaž v systémovém nastavení úložiště.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GlassPillButton(
                            text = "Otevřít nastavení appky",
                            onClick = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            AppCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HertzTextField(
                        value = state.nickname,
                        onValueChange = viewModel::onNicknameChange,
                        label = { Text(stringResource(R.string.onboarding_nickname_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = fresh && !state.creating,
                    )
                    Text(
                        stringResource(R.string.onboarding_nickname_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = state.acceptedTerms,
                        onCheckedChange = viewModel::onAcceptTermsChange,
                        enabled = fresh && !state.creating,
                    )
                    Text(stringResource(R.string.onboarding_accept_terms), style = MaterialTheme.typography.bodyMedium)
                }
                Row {
                    GlassTextButton(text = stringResource(R.string.onboarding_show_terms), onClick = { showLegalText = TERMS_TEXT })
                    GlassTextButton(text = stringResource(R.string.onboarding_show_privacy), onClick = { showLegalText = PRIVACY_TEXT })
                }
            }

            state.creationError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            if (!unreadable) {
                GlassPillButton(
                    text = stringResource(R.string.onboarding_create_identity),
                    onClick = viewModel::createIdentity,
                    enabled = fresh && state.acceptedTerms && !state.creating,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (fresh) {
                GlassTextButton(
                    text = stringResource(R.string.onboarding_restore_qr),
                    onClick = onRestoreFromQr,
                    enabled = !state.creating,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    showLegalText?.let { text ->
        HertzAlertDialog(
            onDismissRequest = { showLegalText = null },
            confirmButton = { GlassTextButton(text = stringResource(R.string.common_close), onClick = { showLegalText = null }) },
            text = {
                Text(
                    text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
        )
    }
}
