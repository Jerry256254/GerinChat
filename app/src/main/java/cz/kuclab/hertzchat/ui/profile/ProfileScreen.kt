package cz.kuclab.hertzchat.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.chat.PhotoSource
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.common.glassEdge
import cz.kuclab.hertzchat.ui.migration.rememberQrBitmapState
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

@Composable
fun ProfileScreen(onBack: () -> Unit, onOpenQrExport: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val nickname by viewModel.nickname.collectAsState()
    val committedNickname by viewModel.committedNickname.collectAsState()
    val avatarVersion by viewModel.avatarVersion.collectAsState()
    val myQrText by viewModel.myHertzIdQrText.collectAsState()
    val myQrLoading by viewModel.myHertzIdQrLoading.collectAsState()
    val i2pError by viewModel.i2pError.collectAsState()
    val canSave = nickname.trim().isNotEmpty() && nickname.trim() != committedNickname
    val clipboard = LocalClipboardManager.current

    var editingUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> editingUri = uri }
    val hazeState = remember { HazeState() }

    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
                GlassAmbientBackground()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = HertzDimensions.ScreenPadding)
                        .padding(
                            top = HertzDimensions.BarContentTop,
                            bottom = HertzDimensions.SectionSpace,
                        ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing),
                ) {
                    // Row 1: avatar, nickname and the save action share one baseline.
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(HertzDimensions.GridLarge),
                            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Box(modifier = Modifier.size(HertzDimensions.DetailsAvatarSize)) {
                                val avatarFile = remember(avatarVersion) { viewModel.avatarFile() }
                                GlassAvatar(
                                    nickname = nickname,
                                    avatarPath = avatarFile?.path,
                                    size = HertzDimensions.DetailsAvatarSize,
                                    onClick = { pickImage.launch("image/*") },
                                    contentDescription = stringResource(R.string.avatar_profile_photo),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(HertzDimensions.SectionSpaceLarge)
                                        .clip(HertzShapes.Pill)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .glassEdge(HertzShapes.Pill),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        HertzIcons.Camera,
                                        contentDescription = stringResource(R.string.profile_change_photo_desc),
                                        modifier = Modifier.size(HertzDimensions.GridXLarge),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                            HertzTextField(
                                value = nickname,
                                onValueChange = viewModel::onNicknameChange,
                                label = { Text(stringResource(R.string.profile_nickname_label)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            GlassCircleButton(
                                icon = HertzIcons.Check,
                                contentDescription = stringResource(R.string.common_save),
                                onClick = viewModel::saveNickname,
                                enabled = canSave,
                                accent = canSave,
                                iconSize = HertzDimensions.IconSize,
                            )
                        }
                    }

                    // Row 2: short public label, but copy shares the full HertzId
                    // payload with the QR so copy -> paste can actually add the peer.
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HertzDimensions.CardPadding, vertical = HertzDimensions.GridLarge),
                            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                            ) {
                                Text(
                                    stringResource(R.string.profile_my_id_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    viewModel.contactId,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            GlassCircleButton(
                                icon = HertzIcons.Copy,
                                contentDescription = stringResource(R.string.profile_copy_id),
                                onClick = {
                                    myQrText?.let { clipboard.setText(AnnotatedString(it)) }
                                },
                                enabled = myQrText != null,
                                iconSize = HertzDimensions.IconSize,
                            )
                        }
                    }

                    // Row 3: the same full JSON HertzId payload that Copy ID shares.
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(HertzDimensions.GridLarge),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                        ) {
                            Text(
                                stringResource(R.string.profile_my_qr_title),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HertzDimensions.QrCodeSizeSmall),
                                contentAlignment = Alignment.Center,
                            ) {
                                val qrText = myQrText
                                when {
                                    qrText != null -> {
                                        val qrState = rememberQrBitmapState(qrText)
                                        when {
                                            qrState.loading -> AtomSpinner(
                                                color = MaterialTheme.colorScheme.primary,
                                                size = HertzDimensions.SpinnerSizeMedium,
                                            )
                                            qrState.bitmap != null -> Image(
                                                bitmap = qrState.bitmap.asImageBitmap(),
                                                contentDescription = stringResource(R.string.profile_my_qr_title),
                                                modifier = Modifier.size(HertzDimensions.QrCodeSizeSmall),
                                            )
                                            else -> Text(
                                                stringResource(R.string.qr_unavailable),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                    i2pError != null -> {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                                        ) {
                                            Text(
                                                stringResource(R.string.profile_i2p_error),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                                textAlign = TextAlign.Center,
                                            )
                                            GlassPillButton(
                                                text = stringResource(R.string.profile_retry),
                                                onClick = viewModel::retryI2p,
                                                filled = false,
                                            )
                                        }
                                    }
                                    else -> {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                                        ) {
                                            if (myQrLoading) {
                                                AtomSpinner(
                                                    color = MaterialTheme.colorScheme.primary,
                                                    size = HertzDimensions.SpinnerSizeMedium,
                                                )
                                                Text(
                                                    stringResource(R.string.profile_i2p_preparing),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    textAlign = TextAlign.Center,
                                                )
                                            } else {
                                                Text(
                                                    stringResource(R.string.qr_unavailable),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center,
                                                )
                                                GlassPillButton(
                                                    text = stringResource(R.string.profile_retry),
                                                    onClick = viewModel::retryI2p,
                                                    filled = false,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                stringResource(R.string.profile_qr_explanation),
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    // Row 4: identity transfer remains a separate, explicit action.
                    GlassPillButton(
                        text = stringResource(R.string.profile_transfer_identity),
                        onClick = onOpenQrExport,
                        filled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            GlassBar(
                title = stringResource(R.string.profile_title),
                hazeState = hazeState,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }

    editingUri?.let { uri ->
        AvatarCropDialog(
            source = PhotoSource.UriSource(uri),
            onCancel = { editingUri = null },
            onConfirm = { bytes ->
                viewModel.onAvatarPicked(bytes)
                editingUri = null
            },
        )
    }
}
