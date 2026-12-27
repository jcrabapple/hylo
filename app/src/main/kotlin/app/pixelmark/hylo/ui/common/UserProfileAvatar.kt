package app.pixelmark.hylo.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.UserProfile

/**
 * Provides the user's customized display name and local profile photo across chat messages,
 * group rooms, previews, and settings without threading parameters through intermediate layers.
 */
val LocalUserProfile: ProvidableCompositionLocal<UserProfile> =
    staticCompositionLocalOf { UserProfile.DEFAULT }

/**
 * Circular avatar showing the user's custom profile picture when set, or falling back cleanly to
 * the standard Material `Person` badge when unset or if the file is unavailable.
 */
@Composable
fun UserProfileAvatar(
    avatarFilePath: String?,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    contentDescription: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val context = LocalContext.current
    var loadedBitmap by remember(context, avatarFilePath) {
        mutableStateOf(UserAvatarStorage.getCachedImageBitmap(context, avatarFilePath))
    }

    LaunchedEffect(context, avatarFilePath) {
        if (avatarFilePath.isNullOrBlank()) {
            loadedBitmap = null
        } else if (loadedBitmap == null) {
            loadedBitmap = UserAvatarStorage.loadImageBitmap(context, avatarFilePath)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = loadedBitmap
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(size * 0.65f),
            )
        }
    }
}
