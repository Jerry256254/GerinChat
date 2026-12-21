package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.io.File

/** The one avatar treatment: glass circle, hairline edge and a readable initial fallback. */
@Composable
fun GlassAvatar(
    nickname: String,
    avatarPath: String?,
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.AvatarSize,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
) {
    val initial = nickname.trim().take(1).uppercase().ifEmpty { "?" }
    val description = contentDescription
    GlassSurface(
        modifier = modifier
            .semantics {
                if (description != null) this.contentDescription = description
            }
            .size(size),
        shape = HertzShapes.Pill,
        fill = HertzGlass.fillRaised(),
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
    ) {
        Text(
            text = initial,
            style = if (size >= HertzDimensions.AvatarTextLargeThreshold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall,
            color = HertzGlass.contentOnGlass(),
            modifier = Modifier.align(Alignment.Center),
        )
        if (!avatarPath.isNullOrBlank()) {
            AsyncImage(
                model = File(avatarPath),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(HertzShapes.Pill),
            )
        }
    }
}
