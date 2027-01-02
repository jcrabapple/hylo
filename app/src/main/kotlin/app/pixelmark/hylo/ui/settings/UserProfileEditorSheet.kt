@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.UserProfile
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.ui.common.UserAvatarStorage
import app.pixelmark.hylo.ui.common.UserProfileAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object UserProfileTestTags {
    const val PROFILE_CARD = "settings_user_profile_card"
    const val EDITOR_SHEET = "user_profile_editor_sheet"
    const val PREVIEW_CARD = "user_profile_preview_card"
    const val CHOOSE_PHOTO_BUTTON = "user_profile_choose_photo_button"
    const val REMOVE_PHOTO_BUTTON = "user_profile_remove_photo_button"
    const val NAME_INPUT = "user_profile_name_input"
    const val CLEAR_NAME_BUTTON = "user_profile_clear_name_button"
    const val SAVE_BUTTON = "user_profile_save_button"
    const val CANCEL_BUTTON = "user_profile_cancel_button"
    const val ERROR_TEXT = "user_profile_error_text"
}

@Composable
internal fun UserProfileSettingsCard(
    userProfile: UserProfile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val isCustomized = userProfile.hasCustomDisplayName || userProfile.hasCustomAvatar

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "YOUR PROFILE",
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        HyloSegmentedCardGroup {
            HyloSegmentedCardItem {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 68.dp)
                        .clickable(role = Role.Button) {
                            haptics(HyloHapticEvent.TICK)
                            onClick()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag(UserProfileTestTags.PROFILE_CARD),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    UserProfileAvatar(
                        avatarFilePath = userProfile.avatarFilePath,
                        size = 46.dp,
                        containerColor = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = userProfile.resolvedDisplayName,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isCustomized) {
                                "Shown on your messages in chat · Tap to edit"
                            } else {
                                "Customize your name and profile picture"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun UserProfileEditorSheet(
    userProfile: UserProfile,
    onSave: (displayName: String?, avatarFilePath: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Expanded)

    var draftName by rememberSaveable(userProfile.displayName) {
        mutableStateOf(userProfile.displayName.orEmpty())
    }
    var stagedAvatarPath by rememberSaveable(userProfile.avatarFilePath) {
        mutableStateOf(userProfile.avatarFilePath)
    }
    val newlyImportedPaths = remember { mutableStateListOf<String>() }
    var isImportingPhoto by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    val previewDisplayName = UserProfile.normalizeDisplayName(draftName)
        ?: UserProfile.DEFAULT_DISPLAY_NAME

    val cleanupUnusedImports = {
        val toDelete = newlyImportedPaths.toList()
        newlyImportedPaths.clear()
        if (toDelete.isNotEmpty()) {
            val appCtx = context.applicationContext
            scope.launch(Dispatchers.IO) {
                toDelete.forEach { path ->
                    UserAvatarStorage.deleteAvatarFile(appCtx, path)
                }
            }
        }
    }

    val handleCancel = {
        haptics(HyloHapticEvent.TICK)
        cleanupUnusedImports()
        onDismiss()
    }

    val handleSave = {
        haptics(HyloHapticEvent.CONFIRM)
        val finalName = UserProfile.normalizeDisplayName(draftName)
        val finalAvatar = stagedAvatarPath?.trim()?.takeIf { it.isNotEmpty() }
        newlyImportedPaths.clear()
        val appCtx = context.applicationContext
        scope.launch(Dispatchers.IO) {
            UserAvatarStorage.pruneAvatarsExcept(appCtx, finalAvatar)
        }
        onSave(finalName, finalAvatar)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { selectedUri ->
        if (selectedUri == null) return@rememberLauncherForActivityResult
        isImportingPhoto = true
        importError = null
        val appCtx = context.applicationContext
        scope.launch {
            runCatching {
                UserAvatarStorage.importAvatarFromUri(appCtx, selectedUri)
            }.onSuccess { savedFile ->
                val newPath = savedFile.absolutePath
                newlyImportedPaths += newPath
                stagedAvatarPath = newPath
                isImportingPhoto = false
                haptics(HyloHapticEvent.TOGGLE_ON)
            }.onFailure { err ->
                isImportingPhoto = false
                importError = err.message?.takeIf { it.isNotBlank() }
                    ?: "Couldn't load that image. Try another photo."
            }
        }
    }

    val launchPhotoPicker = {
        haptics(HyloHapticEvent.TICK)
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    HyloBottomSheet(
        onDismissRequest = handleCancel,
        sheetState = sheetState,
        modifier = Modifier.testTag(UserProfileTestTags.EDITOR_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Your Profile",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = "Choose how your name and photo appear on your messages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            // Live chat bubble preview matching ChatThreadScreen's user message styling
            val previewShape = RoundedCornerShape(
                topStart = 4.dp,
                topEnd = 16.dp,
                bottomEnd = 16.dp,
                bottomStart = 4.dp,
            )
            val accentRailColor = colorScheme.primary
            Surface(
                shape = previewShape,
                color = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer,
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.22f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UserProfileTestTags.PREVIEW_CARD),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithContent {
                            drawContent()
                            val railPx = 3.5.dp.toPx()
                            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - railPx else 0f
                            drawRect(
                                color = accentRailColor,
                                topLeft = Offset(x, 0f),
                                size = Size(railPx, size.height),
                            )
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            UserProfileAvatar(
                                avatarFilePath = stagedAvatarPath,
                                size = 20.dp,
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary,
                            )
                            Text(
                                text = previewDisplayName,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Looks good — let's ship it!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            // Avatar picker controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clickable(
                            enabled = !isImportingPhoto,
                            role = Role.Button,
                            onClickLabel = "Choose profile photo",
                            onClick = launchPhotoPicker,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    UserProfileAvatar(
                        avatarFilePath = stagedAvatarPath,
                        size = 72.dp,
                        containerColor = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                    )
                    if (isImportingPhoto) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(CircleShape)
                                .background(colorScheme.scrim.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(24.dp),
                                color = colorScheme.onPrimary,
                                contentDescription = "Importing profile photo",
                            )
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary,
                            contentColor = colorScheme.onPrimary,
                            border = BorderStroke(2.dp, colorScheme.surface),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(26.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoCamera,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = launchPhotoPicker,
                            enabled = !isImportingPhoto,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(UserProfileTestTags.CHOOSE_PHOTO_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (stagedAvatarPath.isNullOrBlank()) "Choose photo" else "Change photo")
                        }
                        if (!stagedAvatarPath.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    stagedAvatarPath = null
                                    importError = null
                                },
                                enabled = !isImportingPhoto,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(UserProfileTestTags.REMOVE_PHOTO_BUTTON),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remove")
                            }
                        }
                    }
                    Text(
                        text = "Stored locally on this device only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!importError.isNullOrBlank()) {
                Text(
                    text = importError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.error,
                    modifier = Modifier.testTag(UserProfileTestTags.ERROR_TEXT),
                )
            }

            // Display name text field
            OutlinedTextField(
                value = draftName,
                onValueChange = { raw ->
                    draftName = raw
                        .replace("\n", " ")
                        .replace("\r", " ")
                        .take(UserProfile.MAX_DISPLAY_NAME_LENGTH)
                },
                label = { Text("Display name") },
                placeholder = { Text(UserProfile.DEFAULT_DISPLAY_NAME) },
                singleLine = true,
                shape = HyloShapeTokens.Medium,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (!isImportingPhoto) handleSave()
                    },
                ),
                trailingIcon = if (draftName.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                draftName = ""
                            },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(UserProfileTestTags.CLEAR_NAME_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear display name",
                            )
                        }
                    }
                } else {
                    null
                },
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Leave blank to show \"${UserProfile.DEFAULT_DISPLAY_NAME}\"")
                        Text("${draftName.length}/${UserProfile.MAX_DISPLAY_NAME_LENGTH}")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UserProfileTestTags.NAME_INPUT),
            )

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = handleCancel,
                    enabled = !isImportingPhoto,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(UserProfileTestTags.CANCEL_BUTTON),
                ) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = handleSave,
                    enabled = !isImportingPhoto,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(UserProfileTestTags.SAVE_BUTTON),
                ) {
                    Text("Save")
                }
            }
        }
    }
}
