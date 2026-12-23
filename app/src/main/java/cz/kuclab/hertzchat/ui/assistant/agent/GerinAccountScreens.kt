package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.account.AccountAgentDocuments
import cz.kuclab.hertzchat.network.agent.account.AccountBrainNode
import cz.kuclab.hertzchat.network.agent.account.AccountConnectorProvider
import cz.kuclab.hertzchat.network.agent.account.AccountDreamFile
import cz.kuclab.hertzchat.network.agent.account.AccountSchedule
import cz.kuclab.hertzchat.network.agent.account.AccountScheduleTask
import cz.kuclab.hertzchat.network.agent.account.AccountSkill
import cz.kuclab.hertzchat.network.agent.account.AccountWatch
import cz.kuclab.hertzchat.network.agent.account.GerinAccountContract
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarIcsUrl
import cz.kuclab.hertzchat.network.agent.account.isValidGmailAddress
import cz.kuclab.hertzchat.network.agent.account.isValidGmailAppPassword
import cz.kuclab.hertzchat.network.agent.account.isValidIanaTimeZone
import cz.kuclab.hertzchat.network.agent.account.isValidPublicWatchUrl
import cz.kuclab.hertzchat.network.agent.account.isValidWatchInterval
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSwitch
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import java.text.NumberFormat
import java.util.Locale

/**
 * Native account-management screens for the live Durry account contract.
 * Read-only sections (usage, brain, skills, dreams) never offer edits;
 * connector/calendar/gmail secret changes are gated by the shared Vault
 * unlock / re-pair flow. All screens reuse the shared glass components.
 */

@Composable
private fun AccountStatusLine(label: String?, value: String?) {
    if (value.isNullOrBlank()) return
    Text(
        text = if (label == null) value else "$label: $value",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = HertzDimensions.Grid),
    )
}

@Composable
private fun AccountErrorLine(error: String?) {
    if (error.isNullOrBlank()) return
    Text(
        text = stringResource(R.string.gerin_account_last_error, error),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = HertzDimensions.Grid),
    )
}

/**
 * Shared Vault gate for connector/calendar/gmail secret mutations. Offers the
 * existing re-pair-with-vault consent when the scope is missing and the
 * password/TOTP unlock when the vault is locked.
 */
@Composable
private fun AccountVaultGate(viewModel: GerinFeaturesViewModel) {
    val scopeRequired by viewModel.vaultScopeRequired.collectAsState()
    val locked by viewModel.vaultLocked.collectAsState()
    val busy by viewModel.vaultBusy.collectAsState()
    var consentOpen by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    if (!scopeRequired && !locked) return
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = stringResource(R.string.gerin_account_vault_gate_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (scopeRequired) {
                Text(
                    text = stringResource(R.string.gerin_vault_pairing_required),
                    style = MaterialTheme.typography.bodySmall,
                    color = HertzGlass.accentText(),
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                Text(
                    text = stringResource(R.string.gerin_vault_scope_missing_body),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
                GlassPillButton(
                    text = stringResource(R.string.gerin_vault_consent_title),
                    onClick = { consentOpen = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                )
            } else {
                Text(
                    text = stringResource(R.string.gerin_vault_unlock_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.gerin_vault_password_label)) },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = totp,
                    onValueChange = { totp = it },
                    label = { Text(stringResource(R.string.gerin_vault_totp_label)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                GlassPillButton(
                    text = stringResource(R.string.gerin_vault_unlock),
                    onClick = {
                        viewModel.unlockVault(password, totp) {
                            password = ""
                            totp = ""
                        }
                    },
                    enabled = !busy && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                )
            }
        }
    }
    if (consentOpen) {
        HertzAlertDialog(
            onDismissRequest = { consentOpen = false },
            title = { Text(stringResource(R.string.gerin_vault_consent_title)) },
            text = { Text(stringResource(R.string.gerin_vault_consent_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { consentOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_vault_consent_confirm),
                    onClick = {
                        consentOpen = false
                        viewModel.pairVault()
                    },
                )
            },
        )
    }
}

// ---------- usage ----------

@Composable
internal fun AccountUsageFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountUsage.collectAsState()
    val usage = state.data
    FeaturePage(
        title = stringResource(R.string.gerin_account_usage_title),
        subtitle = stringResource(R.string.gerin_account_usage_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        if (usage == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (usage != null) {
            item(key = "subscription") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = stringResource(R.string.gerin_account_subscription),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                if (usage.subscription.active) {
                                    R.string.gerin_account_subscription_active
                                } else {
                                    R.string.gerin_account_subscription_inactive
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (usage.subscription.active) {
                                HertzGlass.accentText()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(top = HertzDimensions.Grid),
                        )
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_subscription_state_label),
                            usage.subscription.state,
                        )
                        if (usage.subscription.lifetime) {
                            AccountStatusLine(
                                stringResource(R.string.gerin_account_lifetime_label),
                                stringResource(R.string.gerin_account_lifetime),
                            )
                        } else {
                            usage.subscription.expiresAtEpochMs?.let {
                                AccountStatusLine(
                                    stringResource(R.string.gerin_account_subscription_expires_label),
                                    formatTimestamp(it),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "allowance") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = stringResource(R.string.gerin_account_allowance),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val remaining = usage.allowance.remainingPercent
                        if (remaining != null) {
                            val fraction = (remaining / 100.0).toFloat().coerceIn(0f, 1f)
                            Text(
                                text = NumberFormat.getPercentInstance(Locale.getDefault()).format(fraction),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = HertzDimensions.Grid),
                            )
                            HertzLinearProgressIndicator(
                                progress = fraction,
                                trackColor = HertzGlass.stroke(),
                                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                            )
                        }
                        usage.allowance.resetAtEpochMs?.let {
                            AccountStatusLine(
                                stringResource(R.string.gerin_account_allowance_reset_label),
                                formatTimestamp(it),
                            )
                        }
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_allowance_active_label),
                            stringResource(
                                if (usage.allowance.active) {
                                    R.string.gerin_account_subscription_active
                                } else {
                                    R.string.gerin_account_subscription_inactive
                                },
                            ),
                        )
                    }
                }
            }
            item(key = "totals") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(
                            R.string.gerin_account_usage_totals,
                            usage.usage.messages,
                            usage.usage.inputTokens,
                            usage.usage.outputTokens,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(HertzDimensions.CardPadding),
                    )
                }
            }
            if (usage.usage.days.isNotEmpty()) {
                item(key = "days-header") {
                    Text(
                        text = stringResource(R.string.gerin_account_usage_days),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(usage.usage.days.size, key = { index -> "day-$index" }) { index ->
                    val day = usage.usage.days[index]
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(
                                R.string.gerin_account_usage_day,
                                day.date,
                                day.messages,
                                day.inputTokens,
                                day.outputTokens,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(HertzDimensions.CardPadding),
                        )
                    }
                }
            }
        }
    }
}

// ---------- connectors ----------

@Composable
internal fun AccountConnectorsFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountConnectors.collectAsState()
    val providers = state.data.orEmpty()
    var connectTarget by remember { mutableStateOf<AccountConnectorProvider?>(null) }
    var disconnectTarget by remember { mutableStateOf<AccountConnectorProvider?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_connectors_title),
        subtitle = stringResource(R.string.gerin_account_connectors_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "vault-gate") { AccountVaultGate(viewModel) }
        if (providers.isEmpty() && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_account_connectors_empty)) }
        }
        items(providers.size, key = { index -> providers[index].id }) { index ->
            val provider = providers[index]
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(
                                if (provider.connected) {
                                    R.string.gerin_account_status_connected
                                } else {
                                    R.string.gerin_account_status_not_connected
                                },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (provider.connected) {
                                HertzGlass.accentText()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    AccountStatusLine(null, provider.description)
                    AccountStatusLine(null, provider.hint)
                    AccountStatusLine(
                        stringResource(R.string.gerin_account_connector_account_label),
                        provider.account,
                    )
                    provider.connectedAtEpochMs?.let {
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_connector_connected_at_label),
                            formatTimestamp(it),
                        )
                    }
                    GlassTextButton(
                        text = stringResource(
                            if (provider.connected) {
                                R.string.gerin_account_connector_disconnect
                            } else {
                                R.string.gerin_account_connector_connect
                            },
                        ),
                        onClick = {
                            if (provider.connected) {
                                disconnectTarget = provider
                            } else {
                                connectTarget = provider
                            }
                        },
                        enabled = !state.busy,
                        destructive = provider.connected,
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                    )
                }
            }
        }
    }
    val connect = connectTarget
    if (connect != null) {
        ConnectorConnectDialog(
            provider = connect,
            busy = state.busy,
            onDismiss = { connectTarget = null },
            onConnect = { credentials ->
                viewModel.connectConnector(connect.id, credentials) { success ->
                    if (success) connectTarget = null
                }
            },
        )
    }
    val disconnect = disconnectTarget
    if (disconnect != null) {
        HertzAlertDialog(
            onDismissRequest = { disconnectTarget = null },
            title = { Text(stringResource(R.string.gerin_account_connector_disconnect_title)) },
            text = { Text(stringResource(R.string.gerin_account_connector_disconnect_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { disconnectTarget = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_connector_disconnect),
                    onClick = {
                        viewModel.disconnectConnector(disconnect.id) { disconnectTarget = null }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

@Composable
private fun ConnectorConnectDialog(
    provider: AccountConnectorProvider,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConnect: (Map<String, String>) -> Unit,
) {
    var values by remember(provider.id) {
        mutableStateOf(provider.fields.associate { it.key to "" })
    }
    val allFilled = provider.fields.all { field ->
        val value = values[field.key].orEmpty()
        value.isNotEmpty() &&
            value.length <= GerinAccountContract.MAX_CONNECTOR_CREDENTIAL_VALUE_CHARS
    }
    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gerin_account_connector_connect)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                provider.fields.forEachIndexed { index, field ->
                    HertzTextField(
                        value = values[field.key].orEmpty(),
                        onValueChange = { new ->
                            values = values.toMutableMap().apply { this[field.key] = new }
                        },
                        label = { Text(field.label) },
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = if (field.secret) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        modifier = if (index == 0) Modifier else {
                            Modifier.padding(top = HertzDimensions.GridMedium)
                        },
                    )
                }
            }
        },
        dismissButton = {
            GlassTextButton(stringResource(R.string.common_cancel), onClick = onDismiss)
        },
        confirmButton = {
            GlassPillButton(
                text = stringResource(R.string.gerin_account_connector_connect),
                onClick = { onConnect(values.filterValues { it.isNotEmpty() }) },
                enabled = !busy && allFilled,
            )
        },
    )
}

// ---------- calendar ----------

@Composable
internal fun AccountCalendarFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountConnections.collectAsState()
    val calendar = state.data?.calendar
    var connectOpen by remember { mutableStateOf(false) }
    var disconnectOpen by remember { mutableStateOf(false) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_calendar_title),
        subtitle = stringResource(R.string.gerin_account_calendar_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "vault-gate") { AccountVaultGate(viewModel) }
        if (calendar == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (calendar != null) {
            item(key = "status") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = stringResource(
                                if (calendar.connected) {
                                    R.string.gerin_account_status_connected
                                } else {
                                    R.string.gerin_account_status_not_connected
                                },
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (calendar.connected) {
                                HertzGlass.accentText()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_timezone_value_label),
                            calendar.timeZone,
                        )
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_calendar_host_label),
                            calendar.host,
                        )
                        calendar.lastSyncAtEpochMs?.let {
                            AccountStatusLine(
                                stringResource(R.string.gerin_account_calendar_last_sync_label),
                                formatTimestamp(it),
                            )
                        }
                        calendar.imported?.let {
                            AccountStatusLine(
                                stringResource(R.string.gerin_account_calendar_imported_label),
                                it.toString(),
                            )
                        }
                        AccountErrorLine(calendar.lastError)
                    }
                }
            }
            item(key = "actions") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (calendar.connected) {
                        GlassPillButton(
                            text = stringResource(R.string.gerin_account_calendar_sync),
                            onClick = { viewModel.syncCalendar() },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        GlassTextButton(
                            text = stringResource(R.string.gerin_account_calendar_disconnect),
                            onClick = { disconnectOpen = true },
                            enabled = !state.busy,
                            destructive = true,
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                        )
                    } else {
                        GlassPillButton(
                            text = stringResource(R.string.gerin_account_calendar_connect),
                            onClick = { connectOpen = true },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
    if (connectOpen) {
        var icsUrl by remember { mutableStateOf("") }
        var timeZone by remember { mutableStateOf("Europe/Prague") }
        val urlValid = isValidCalendarIcsUrl(icsUrl.trim())
        val zoneValid = isValidIanaTimeZone(timeZone.trim())
        HertzAlertDialog(
            onDismissRequest = { connectOpen = false },
            title = { Text(stringResource(R.string.gerin_account_calendar_connect)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                        .verticalScroll(rememberScrollState()),
                ) {
                    HertzTextField(
                        value = icsUrl,
                        onValueChange = { icsUrl = it },
                        label = { Text(stringResource(R.string.gerin_account_calendar_ics_url_label)) },
                        singleLine = true,
                        enabled = !state.busy,
                        isError = icsUrl.isNotBlank() && !urlValid,
                        supportingText = if (icsUrl.isNotBlank() && !urlValid) {
                            { Text(stringResource(R.string.gerin_account_calendar_ics_url_invalid)) }
                        } else {
                            null
                        },
                    )
                    HertzTextField(
                        value = timeZone,
                        onValueChange = { timeZone = it },
                        label = { Text(stringResource(R.string.gerin_account_calendar_timezone_label)) },
                        singleLine = true,
                        enabled = !state.busy,
                        isError = timeZone.isNotBlank() && !zoneValid,
                        supportingText = if (timeZone.isNotBlank() && !zoneValid) {
                            { Text(stringResource(R.string.gerin_account_timezone_invalid)) }
                        } else {
                            null
                        },
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { connectOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_calendar_connect),
                    onClick = {
                        viewModel.connectCalendar(icsUrl, timeZone) { success ->
                            if (success) connectOpen = false
                        }
                    },
                    enabled = !state.busy && urlValid && zoneValid,
                )
            },
        )
    }
    if (disconnectOpen) {
        HertzAlertDialog(
            onDismissRequest = { disconnectOpen = false },
            title = { Text(stringResource(R.string.gerin_account_calendar_disconnect_title)) },
            text = { Text(stringResource(R.string.gerin_account_calendar_disconnect_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { disconnectOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_calendar_disconnect),
                    onClick = { viewModel.disconnectCalendar { disconnectOpen = false } },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

// ---------- gmail ----------

@Composable
internal fun AccountGmailFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountConnections.collectAsState()
    val connections = state.data
    val gmail = connections?.gmail
    var connectOpen by remember { mutableStateOf(false) }
    var disconnectAddress by remember { mutableStateOf<String?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_gmail_title),
        subtitle = stringResource(R.string.gerin_account_gmail_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "vault-gate") { AccountVaultGate(viewModel) }
        if (connections == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (gmail != null) {
            item(key = "status") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = stringResource(
                                if (gmail.connected) {
                                    R.string.gerin_account_status_connected
                                } else {
                                    R.string.gerin_account_status_not_connected
                                },
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (gmail.connected) {
                                HertzGlass.accentText()
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_gmail_address_label),
                            gmail.address,
                        )
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_gmail_accounts_label),
                            gmail.accounts.size.toString(),
                        )
                        gmail.lastCheckAtEpochMs?.let {
                            AccountStatusLine(
                                stringResource(R.string.gerin_account_gmail_last_check_label),
                                formatTimestamp(it),
                            )
                        }
                        AccountErrorLine(gmail.lastError)
                    }
                }
            }
            if (gmail.accounts.isNotEmpty()) {
                items(
                    gmail.accounts.size,
                    key = { index -> "gmail-${gmail.accounts[index].address}-[$index]" },
                ) { index ->
                    val account = gmail.accounts[index]
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                            Text(
                                text = account.label?.takeIf { it.isNotBlank() }
                                    ?: account.address
                                    ?: stringResource(R.string.gerin_account_gmail_unknown_account),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (account.label != null && account.address != null) {
                                AccountStatusLine(null, account.address)
                            }
                            if (account.address != null) {
                                GlassTextButton(
                                    text = stringResource(R.string.gerin_account_gmail_disconnect),
                                    onClick = { disconnectAddress = account.address },
                                    enabled = !state.busy,
                                    destructive = true,
                                    modifier = Modifier.fillMaxWidth()
                                        .padding(top = HertzDimensions.GridMedium),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "email-status") {
                val email = connections?.email
                if (email != null) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                            Text(
                                text = stringResource(R.string.gerin_account_email_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            AccountStatusLine(
                                stringResource(R.string.gerin_account_gmail_accounts_label),
                                email.accounts.size.toString(),
                            )
                            AccountErrorLine(email.lastError)
                        }
                    }
                }
            }
            item(key = "connect") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    GlassPillButton(
                        text = stringResource(R.string.gerin_account_gmail_connect),
                        onClick = { connectOpen = true },
                        enabled = !state.busy &&
                            gmail.accounts.size < GerinAccountContract.MAX_GMAIL_ACCOUNTS,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (gmail.accounts.size >= GerinAccountContract.MAX_GMAIL_ACCOUNTS) {
                        Text(
                            text = stringResource(R.string.gerin_account_gmail_limit),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = HertzDimensions.Grid),
                        )
                    }
                }
            }
        }
    }
    if (connectOpen) {
        var address by remember { mutableStateOf("") }
        var appPassword by remember { mutableStateOf("") }
        var label by remember { mutableStateOf("") }
        val addressValid = isValidGmailAddress(address.trim())
        val passwordValid = isValidGmailAppPassword(appPassword)
        HertzAlertDialog(
            onDismissRequest = { connectOpen = false },
            title = { Text(stringResource(R.string.gerin_account_gmail_connect)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                        .verticalScroll(rememberScrollState()),
                ) {
                    HertzTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(stringResource(R.string.gerin_account_gmail_address_input_label)) },
                        singleLine = true,
                        enabled = !state.busy,
                        isError = address.isNotBlank() && !addressValid,
                        supportingText = if (address.isNotBlank() && !addressValid) {
                            { Text(stringResource(R.string.gerin_account_gmail_address_invalid)) }
                        } else {
                            null
                        },
                    )
                    HertzTextField(
                        value = appPassword,
                        onValueChange = { appPassword = it },
                        label = { Text(stringResource(R.string.gerin_account_gmail_password_label)) },
                        singleLine = true,
                        enabled = !state.busy,
                        visualTransformation = PasswordVisualTransformation(),
                        isError = appPassword.isNotBlank() && !passwordValid,
                        supportingText = if (appPassword.isNotBlank() && !passwordValid) {
                            { Text(stringResource(R.string.gerin_account_gmail_password_invalid)) }
                        } else {
                            null
                        },
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    HertzTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(stringResource(R.string.gerin_account_gmail_label_input_label)) },
                        singleLine = true,
                        enabled = !state.busy,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { connectOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_gmail_connect),
                    onClick = {
                        viewModel.connectGmail(address, appPassword, label) { success ->
                            appPassword = ""
                            if (success) connectOpen = false
                        }
                    },
                    enabled = !state.busy && addressValid && passwordValid,
                )
            },
        )
    }
    val pendingDisconnect = disconnectAddress
    if (pendingDisconnect != null) {
        HertzAlertDialog(
            onDismissRequest = { disconnectAddress = null },
            title = { Text(stringResource(R.string.gerin_account_gmail_disconnect_title)) },
            text = {
                Text(stringResource(R.string.gerin_account_gmail_disconnect_body, pendingDisconnect))
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { disconnectAddress = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_gmail_disconnect),
                    onClick = {
                        viewModel.disconnectGmail(pendingDisconnect) { disconnectAddress = null }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

// ---------- schedules ----------

@Composable
internal fun AccountSchedulesFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountSchedules.collectAsState()
    val tasks = state.data.orEmpty()
    var deleteTarget by remember { mutableStateOf<AccountScheduleTask?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_schedules_title),
        subtitle = stringResource(R.string.gerin_account_schedules_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        if (tasks.isEmpty() && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_account_schedules_empty)) }
        }
        items(tasks.size, key = { index -> tasks[index].id }) { index ->
            val task = tasks[index]
            ScheduleTaskCard(
                task = task,
                busy = state.busy,
                onPause = { viewModel.scheduleAction("pause", task.id) {} },
                onResume = { viewModel.scheduleAction("resume", task.id) {} },
                onDelete = { deleteTarget = task },
            )
        }
    }
    val pendingDelete = deleteTarget
    if (pendingDelete != null) {
        HertzAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.gerin_account_schedule_delete_title)) },
            text = { Text(stringResource(R.string.gerin_account_schedule_delete_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { deleteTarget = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = {
                        viewModel.scheduleAction("delete", pendingDelete.id) { deleteTarget = null }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

private fun formatSchedule(schedule: AccountSchedule): String = buildList {
    schedule.type?.let(::add)
    schedule.minutes?.let { add("$it min") }
    schedule.time?.let(::add)
    schedule.timezone?.let(::add)
    if (schedule.days.isNotEmpty()) add(schedule.days.joinToString(","))
    schedule.at?.let(::add)
}.joinToString(" · ").ifBlank { "—" }

@Composable
private fun ScheduleTaskCard(
    task: AccountScheduleTask,
    busy: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = task.title?.takeIf { it.isNotBlank() } ?: task.id,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            AccountStatusLine(
                stringResource(R.string.gerin_account_schedule_status_label),
                task.status,
            )
            AccountStatusLine(null, task.schedule?.let(::formatSchedule))
            task.nextRunAtEpochMs?.let {
                AccountStatusLine(
                    stringResource(R.string.gerin_account_schedule_next_run_label),
                    formatTimestamp(it),
                )
            }
            task.lastRunAtEpochMs?.let {
                AccountStatusLine(
                    stringResource(R.string.gerin_account_schedule_last_run_label),
                    formatTimestamp(it),
                )
            }
            AccountStatusLine(
                stringResource(R.string.gerin_account_schedule_run_count_label),
                task.runCount.toString(),
            )
            AccountStatusLine(
                stringResource(R.string.gerin_account_schedule_last_outcome_label),
                task.lastOutcome,
            )
            if (task.pending != null) {
                Text(
                    text = stringResource(R.string.gerin_account_schedule_pending),
                    style = MaterialTheme.typography.labelSmall,
                    color = HertzGlass.accentText(),
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            AccountErrorLine(task.lastError)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                GlassTextButton(
                    text = stringResource(R.string.gerin_account_schedule_pause),
                    onClick = onPause,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    text = stringResource(R.string.gerin_account_schedule_resume),
                    onClick = onResume,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    text = stringResource(R.string.common_delete),
                    onClick = onDelete,
                    enabled = !busy,
                    destructive = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ---------- watches ----------

@Composable
internal fun AccountWatchesFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountWatches.collectAsState()
    val watches = state.data.orEmpty()
    var createOpen by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<AccountWatch?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_watches_title),
        subtitle = stringResource(R.string.gerin_account_watches_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "create") {
            Column(modifier = Modifier.fillMaxWidth()) {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_watch_create),
                    onClick = { createOpen = true },
                    enabled = !state.busy && watches.size < GerinAccountContract.MAX_WATCHES,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (watches.size >= GerinAccountContract.MAX_WATCHES) {
                    Text(
                        text = stringResource(R.string.gerin_account_watches_limit),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                }
            }
        }
        if (watches.isEmpty() && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_account_watches_empty)) }
        }
        items(watches.size, key = { index -> watches[index].id }) { index ->
            val watch = watches[index]
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        Text(
                            text = watch.title?.takeIf { it.isNotBlank() }
                                ?: watch.url
                                ?: watch.id,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        GlassSwitch(
                            checked = watch.active,
                            onCheckedChange = { active ->
                                viewModel.setWatchActive(watch.id, active)
                            },
                            contentDescription = stringResource(R.string.gerin_account_watch_active),
                            enabled = !state.busy,
                        )
                    }
                    AccountStatusLine(null, watch.url)
                    AccountStatusLine(
                        stringResource(R.string.gerin_account_watch_mode_label),
                        watch.mode,
                    )
                    AccountStatusLine(null, watch.expression)
                    watch.intervalMinutes?.let {
                        AccountStatusLine(
                            stringResource(R.string.gerin_account_watch_interval_value_label),
                            it.toString(),
                        )
                    }
                    AccountErrorLine(watch.lastError)
                    GlassTextButton(
                        text = stringResource(R.string.common_delete),
                        onClick = { deleteTarget = watch },
                        enabled = !state.busy,
                        destructive = true,
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                    )
                }
            }
        }
    }
    if (createOpen) {
        WatchCreateDialog(
            busy = state.busy,
            onDismiss = { createOpen = false },
            onCreate = { url, title, mode, expression, interval ->
                viewModel.createWatch(url, title, mode, expression, interval) { success ->
                    if (success) createOpen = false
                }
            },
        )
    }
    val pendingDelete = deleteTarget
    if (pendingDelete != null) {
        HertzAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.gerin_account_watch_delete_title)) },
            text = { Text(stringResource(R.string.gerin_account_watch_delete_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { deleteTarget = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = {
                        viewModel.deleteWatch(pendingDelete.id) { deleteTarget = null }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

@Composable
private fun WatchCreateDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (url: String, title: String?, mode: String, expression: String?, interval: Int) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("zmena") }
    var expression by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf("60") }
    val urlValid = isValidPublicWatchUrl(url.trim())
    val intervalValue = interval.toIntOrNull()
    val intervalValid = intervalValue != null && isValidWatchInterval(intervalValue)
    val modes = listOf("zmena", "obsahuje", "neobsahuje")
    val modeLabels = listOf(
        stringResource(R.string.gerin_account_watch_mode_zmena),
        stringResource(R.string.gerin_account_watch_mode_obsahuje),
        stringResource(R.string.gerin_account_watch_mode_neobsahuje),
    )
    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gerin_account_watch_create)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                HertzTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.gerin_account_watch_url_label)) },
                    singleLine = true,
                    enabled = !busy,
                    isError = url.isNotBlank() && !urlValid,
                    supportingText = if (url.isNotBlank() && !urlValid) {
                        { Text(stringResource(R.string.gerin_account_watch_url_invalid)) }
                    } else {
                        null
                    },
                )
                HertzTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.gerin_account_watch_title_label)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                Text(
                    text = stringResource(R.string.gerin_account_watch_mode_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.Grid),
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                ) {
                    modes.forEachIndexed { index, value ->
                        GlassPillButton(
                            text = modeLabels[index],
                            onClick = { mode = value },
                            enabled = !busy,
                            filled = mode == value,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                HertzTextField(
                    value = expression,
                    onValueChange = { expression = it },
                    label = { Text(stringResource(R.string.gerin_account_watch_expression_label)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = interval,
                    onValueChange = { interval = it },
                    label = { Text(stringResource(R.string.gerin_account_watch_interval_label)) },
                    singleLine = true,
                    enabled = !busy,
                    isError = interval.isNotBlank() && !intervalValid,
                    supportingText = if (interval.isNotBlank() && !intervalValid) {
                        { Text(stringResource(R.string.gerin_account_watch_interval_invalid)) }
                    } else {
                        null
                    },
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
            }
        },
        dismissButton = {
            GlassTextButton(stringResource(R.string.common_cancel), onClick = onDismiss)
        },
        confirmButton = {
            GlassPillButton(
                text = stringResource(R.string.common_add),
                onClick = {
                    onCreate(
                        url.trim(),
                        title.trim().ifBlank { null },
                        mode,
                        expression.trim().ifBlank { null },
                        intervalValue ?: 0,
                    )
                },
                enabled = !busy && urlValid && intervalValid,
            )
        },
    )
}

// ---------- brain (read-only) ----------

@Composable
internal fun AccountBrainFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountBrain.collectAsState()
    val nodeState by viewModel.accountBrainNode.collectAsState()
    val brain = state.data
    FeaturePage(
        title = stringResource(R.string.gerin_account_brain_title),
        subtitle = stringResource(R.string.gerin_account_brain_subtitle),
        onBack = onBack,
        busy = state.busy || nodeState.busy,
        errorCode = state.errorCode ?: nodeState.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "read-only") {
            FeatureMessage(text = stringResource(R.string.gerin_account_read_only), error = false)
        }
        val detail = nodeState.data
        if (detail != null) {
            item(key = "node-detail") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = detail.id,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SelectionContainer {
                            Text(
                                text = detail.content,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                            )
                        }
                        GlassTextButton(
                            text = stringResource(R.string.gerin_feature_back_to_profile),
                            onClick = viewModel::closeBrainNode,
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                        )
                    }
                }
            }
        }
        if (brain == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (brain != null) {
            item(key = "counts") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(
                            R.string.gerin_account_brain_counts,
                            brain.nodes.size,
                            brain.edges.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (brain.brokenLinks.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.gerin_account_brain_broken,
                                brain.brokenLinks.size,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = HertzDimensions.Grid),
                        )
                    }
                }
            }
            if (brain.nodes.isEmpty()) {
                item(key = "no-nodes") {
                    FeatureEmpty(stringResource(R.string.gerin_account_brain_empty))
                }
            }
            items(brain.nodes.size, key = { index -> brain.nodes[index].id }) { index ->
                BrainNodeCard(
                    node = brain.nodes[index],
                    onOpen = { viewModel.loadBrainNode(brain.nodes[index].id) },
                )
            }
        }
    }
}

@Composable
private fun BrainNodeCard(node: AccountBrainNode, onOpen: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = node.title?.takeIf { it.isNotBlank() } ?: node.id,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            AccountStatusLine(null, node.id)
            AccountStatusLine(null, node.type)
            val linkCount = node.links?.size?.toLong() ?: node.linkCount
            if (node.words != null || linkCount != null) {
                Text(
                    text = stringResource(
                        R.string.gerin_account_brain_node_stats,
                        node.words ?: 0L,
                        linkCount ?: 0L,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            GlassTextButton(
                text = stringResource(R.string.gerin_feature_open),
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}

// ---------- skills (read-only) ----------

@Composable
internal fun AccountSkillsFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountSkills.collectAsState()
    val detailState by viewModel.accountSkillDetail.collectAsState()
    val skills = state.data
    FeaturePage(
        title = stringResource(R.string.gerin_account_skills_title),
        subtitle = stringResource(R.string.gerin_account_skills_subtitle),
        onBack = onBack,
        busy = state.busy || detailState.busy,
        errorCode = state.errorCode ?: detailState.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "read-only") {
            FeatureMessage(text = stringResource(R.string.gerin_account_read_only), error = false)
        }
        val detail = detailState.data
        if (detail != null) {
            item(key = "skill-detail") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = detail.name?.takeIf { it.isNotBlank() } ?: detail.path,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SelectionContainer {
                            Text(
                                text = detail.content,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                            )
                        }
                        GlassTextButton(
                            text = stringResource(R.string.gerin_feature_back_to_profile),
                            onClick = viewModel::closeSkillDetail,
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                        )
                    }
                }
            }
        }
        if (skills == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (skills != null) {
            if (!skills.ready) {
                item(key = "not-ready") {
                    FeatureEmpty(stringResource(R.string.gerin_account_skills_not_ready))
                }
            }
            if (skills.truncated) {
                item(key = "truncated") {
                    FeatureMessage(
                        text = stringResource(R.string.gerin_account_skills_truncated),
                        error = false,
                    )
                }
            }
            if (skills.skills.isEmpty() && skills.ready) {
                item(key = "no-skills") {
                    FeatureEmpty(stringResource(R.string.gerin_account_skills_empty))
                }
            }
            items(skills.skills.size, key = { index -> skills.skills[index].path }) { index ->
                SkillCard(
                    skill = skills.skills[index],
                    onOpen = { viewModel.loadSkillDetail(skills.skills[index].path) },
                )
            }
        }
    }
}

@Composable
private fun SkillCard(skill: AccountSkill, onOpen: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = skill.name?.takeIf { it.isNotBlank() } ?: skill.path,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            AccountStatusLine(null, skill.path)
            AccountStatusLine(null, skill.description)
            GlassTextButton(
                text = stringResource(R.string.gerin_feature_open),
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}

// ---------- agent documents / profile ----------

@Composable
internal fun AccountAgentDocumentsFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountAgentDocuments.collectAsState()
    val documents = state.data
    var editOpen by remember { mutableStateOf(false) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_documents_title),
        subtitle = stringResource(R.string.gerin_account_documents_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        if (documents == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (documents != null) {
            if (!documents.ready) {
                item(key = "not-ready") {
                    FeatureEmpty(stringResource(R.string.gerin_account_documents_not_ready))
                }
            }
            item(key = "profile") {
                AgentProfileCard(documents)
            }
            item(key = "edit") {
                GlassPillButton(
                    text = stringResource(R.string.gerin_account_agent_edit),
                    onClick = { editOpen = true },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    val current = documents
    if (editOpen && current != null) {
        AgentProfileEditDialog(
            documents = current,
            busy = state.busy,
            onDismiss = { editOpen = false },
            onSave = { name, instructions, behavior, enabled, interval, prompt, conversationId ->
                viewModel.updateAgentProfile(
                    name,
                    instructions,
                    behavior,
                    enabled,
                    interval,
                    prompt,
                    conversationId,
                ) { success ->
                    if (success) editOpen = false
                }
            },
        )
    }
}

@Composable
private fun AgentProfileCard(documents: AccountAgentDocuments) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            AccountStatusLine(
                stringResource(R.string.gerin_account_agent_name_label),
                documents.name,
            )
            AccountStatusLine(
                stringResource(R.string.gerin_account_timezone_value_label),
                documents.timeZone,
            )
            AccountStatusLine(
                stringResource(R.string.gerin_agent_soul),
                if (documents.soulAvailable) {
                    documents.soulVersion
                        ?: stringResource(R.string.gerin_account_status_connected)
                } else {
                    null
                },
            )
            AccountStatusLine(
                stringResource(R.string.gerin_agent_memory),
                if (documents.memoryAvailable) {
                    documents.memoryVersion
                        ?: stringResource(R.string.gerin_account_status_connected)
                } else {
                    null
                },
            )
            Text(
                text = stringResource(R.string.gerin_account_agent_heartbeat),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            AccountStatusLine(
                stringResource(R.string.gerin_account_heartbeat_enabled_label),
                stringResource(
                    if (documents.heartbeat.enabled) {
                        R.string.gerin_account_subscription_active
                    } else {
                        R.string.gerin_account_subscription_inactive
                    },
                ),
            )
            documents.heartbeat.intervalMinutes?.let {
                AccountStatusLine(
                    stringResource(R.string.gerin_account_heartbeat_interval_value_label),
                    it.toString(),
                )
            }
            documents.heartbeat.lastRunEpochMs?.let {
                AccountStatusLine(
                    stringResource(R.string.gerin_account_heartbeat_last_run_label),
                    formatTimestamp(it),
                )
            }
        }
    }
}

@Composable
private fun AgentProfileEditDialog(
    documents: AccountAgentDocuments,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        instructions: String,
        behavior: String,
        heartbeatEnabled: Boolean,
        heartbeatInterval: Int?,
        heartbeatPrompt: String?,
        heartbeatConversationId: String?,
    ) -> Unit,
) {
    var name by remember { mutableStateOf(documents.name.orEmpty()) }
    var instructions by remember { mutableStateOf(documents.instructions.orEmpty()) }
    var behavior by remember { mutableStateOf(documents.behavior.orEmpty()) }
    var heartbeatEnabled by remember { mutableStateOf(documents.heartbeat.enabled) }
    var interval by remember { mutableStateOf(documents.heartbeat.intervalMinutes?.toString() ?: "60") }
    var prompt by remember { mutableStateOf(documents.heartbeat.prompt.orEmpty()) }
    var conversationId by remember { mutableStateOf(documents.heartbeat.conversationId.orEmpty()) }
    val nameValid = name.length <= GerinAccountContract.MAX_AGENT_NAME_CHARS
    val instructionsValid = instructions.length <= GerinAccountContract.MAX_AGENT_INSTRUCTIONS_CHARS
    val behaviorValid = behavior.length <= GerinAccountContract.MAX_AGENT_BEHAVIOR_CHARS
    val intervalValue = interval.toIntOrNull()
    val heartbeatValid = !heartbeatEnabled || (
        intervalValue != null &&
            intervalValue in GerinAccountContract.HEARTBEAT_INTERVAL_MIN_MINUTES..
            GerinAccountContract.HEARTBEAT_INTERVAL_MAX_MINUTES &&
            conversationId.isNotBlank() &&
            prompt.length <= GerinAccountContract.MAX_HEARTBEAT_PROMPT_CHARS
        )
    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gerin_account_agent_edit)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                HertzTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.gerin_account_agent_name_label)) },
                    singleLine = true,
                    enabled = !busy,
                    isError = !nameValid,
                    supportingText = if (!nameValid) {
                        { Text(stringResource(R.string.gerin_account_agent_name_invalid)) }
                    } else {
                        null
                    },
                )
                HertzTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(stringResource(R.string.gerin_account_agent_instructions_label)) },
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                    enabled = !busy,
                    isError = !instructionsValid,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = behavior,
                    onValueChange = { behavior = it },
                    label = { Text(stringResource(R.string.gerin_account_agent_behavior_label)) },
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                    enabled = !busy,
                    isError = !behaviorValid,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                ) {
                    Text(
                        text = stringResource(R.string.gerin_account_agent_heartbeat),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    GlassSwitch(
                        checked = heartbeatEnabled,
                        onCheckedChange = { heartbeatEnabled = it },
                        contentDescription = stringResource(R.string.gerin_account_agent_heartbeat),
                        enabled = !busy,
                    )
                }
                if (heartbeatEnabled) {
                    HertzTextField(
                        value = interval,
                        onValueChange = { interval = it },
                        label = { Text(stringResource(R.string.gerin_account_heartbeat_interval_label)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    HertzTextField(
                        value = conversationId,
                        onValueChange = { conversationId = it },
                        label = { Text(stringResource(R.string.gerin_account_heartbeat_conversation_label)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    HertzTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text(stringResource(R.string.gerin_account_heartbeat_prompt_label)) },
                        singleLine = false,
                        minLines = 2,
                        maxLines = 4,
                        enabled = !busy,
                        isError = prompt.length > GerinAccountContract.MAX_HEARTBEAT_PROMPT_CHARS,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    if (!heartbeatValid) {
                        Text(
                            text = stringResource(R.string.gerin_account_heartbeat_invalid),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = HertzDimensions.Grid),
                        )
                    }
                }
            }
        },
        dismissButton = {
            GlassTextButton(stringResource(R.string.common_cancel), onClick = onDismiss)
        },
        confirmButton = {
            GlassPillButton(
                text = stringResource(R.string.common_save),
                onClick = {
                    onSave(
                        name,
                        instructions,
                        behavior,
                        heartbeatEnabled,
                        intervalValue,
                        prompt.ifBlank { null },
                        conversationId.ifBlank { null },
                    )
                },
                enabled = !busy && nameValid && instructionsValid && behaviorValid && heartbeatValid,
            )
        },
    )
}

// ---------- dreams (read-only) ----------

@Composable
internal fun AccountDreamsFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountDreams.collectAsState()
    val fileState by viewModel.accountDreamFile.collectAsState()
    val dreams = state.data
    FeaturePage(
        title = stringResource(R.string.gerin_account_dreams_title),
        subtitle = stringResource(R.string.gerin_account_dreams_subtitle),
        onBack = onBack,
        busy = state.busy || fileState.busy,
        errorCode = state.errorCode ?: fileState.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "read-only") {
            FeatureMessage(text = stringResource(R.string.gerin_account_read_only), error = false)
        }
        val file = fileState.data
        if (file != null) {
            item(key = "file-content") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SelectionContainer {
                            Text(
                                text = file.content,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                            )
                        }
                        GlassTextButton(
                            text = stringResource(R.string.gerin_feature_back_to_profile),
                            onClick = viewModel::closeDreamFile,
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                        )
                    }
                }
            }
        }
        if (dreams == null && !state.busy) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_feature_empty)) }
        }
        if (dreams != null) {
            if (!dreams.available) {
                item(key = "unavailable") {
                    FeatureEmpty(stringResource(R.string.gerin_account_dreams_unavailable))
                }
            }
            if (dreams.available && dreams.files.isEmpty()) {
                item(key = "no-files") {
                    FeatureEmpty(stringResource(R.string.gerin_account_dreams_empty))
                }
            }
            items(dreams.files.size, key = { index -> dreams.files[index].name }) { index ->
                DreamFileCard(
                    file = dreams.files[index],
                    onOpen = { viewModel.loadDreamFile(dreams.files[index].name) },
                )
            }
        }
    }
}

@Composable
private fun DreamFileCard(file: AccountDreamFile, onOpen: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatBytes(file.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
            GlassTextButton(
                text = stringResource(R.string.gerin_feature_open),
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}

// ---------- timezone ----------

@Composable
internal fun AccountTimeZoneFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountTimeZone.collectAsState()
    val timeZone = state.data
    var editOpen by remember { mutableStateOf(false) }
    FeaturePage(
        title = stringResource(R.string.gerin_account_timezone_title),
        subtitle = stringResource(R.string.gerin_account_timezone_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
        compact = true,
    ) {
        item(key = "current") {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                    Text(
                        text = stringResource(R.string.gerin_account_timezone_current_label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = timeZone?.timeZone
                            ?: stringResource(R.string.gerin_account_timezone_default),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HertzGlass.accentText(),
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                }
            }
        }
        item(key = "edit") {
            GlassPillButton(
                text = stringResource(R.string.gerin_feature_edit),
                onClick = { editOpen = true },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (editOpen) {
        var value by remember { mutableStateOf(timeZone?.timeZone.orEmpty()) }
        val trimmed = value.trim()
        val valid = trimmed.isEmpty() || isValidIanaTimeZone(trimmed)
        HertzAlertDialog(
            onDismissRequest = { editOpen = false },
            title = { Text(stringResource(R.string.gerin_account_timezone_title)) },
            text = {
                Column {
                    HertzTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text(stringResource(R.string.gerin_account_timezone_input_label)) },
                        placeholder = { Text(stringResource(R.string.gerin_account_timezone_default)) },
                        singleLine = true,
                        enabled = !state.busy,
                        isError = !valid,
                        supportingText = if (!valid) {
                            { Text(stringResource(R.string.gerin_account_timezone_invalid)) }
                        } else {
                            null
                        },
                    )
                    Text(
                        text = stringResource(R.string.gerin_account_timezone_clear_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { editOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_save),
                    onClick = {
                        viewModel.updateTimeZone(trimmed.ifBlank { null }) { success ->
                            if (success) editOpen = false
                        }
                    },
                    enabled = !state.busy && valid,
                )
            },
        )
    }
}
