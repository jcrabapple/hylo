@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.host

import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl

internal const val HYLO_PRIVACY_POLICY_URL = "https://github.com/jcrabapple/hylo/blob/main/PRIVACY.md"
internal const val HYLO_SOURCE_REPO_URL = "https://github.com/jcrabapple/hylo"

private data class OpenSourceNotice(
    val name: String,
    val license: String,
    val detail: String,
)

private val HYLO_OPEN_SOURCE_NOTICES = listOf(
    OpenSourceNotice(
        name = "Hylo",
        license = "MIT License",
        detail = "Copyright (c) 2026 Jason Crabtree · ${BuildConfig.APPLICATION_ID}",
    ),
    OpenSourceNotice(
        name = "Google Sans Flex",
        license = "SIL Open Font License 1.1",
        detail = "Copyright 2015 Google LLC. All Rights Reserved.",
    ),
    OpenSourceNotice(
        name = "JetBrains Mono",
        license = "SIL Open Font License 1.1",
        detail = "Copyright 2020 The JetBrains Mono Project Authors.",
    ),
    OpenSourceNotice(
        name = "AndroidX (Compose, Material 3, Room, WorkManager, DataStore, Browser, Core)",
        license = "Apache License 2.0",
        detail = "Android Open Source Project",
    ),
    OpenSourceNotice(
        name = "Kotlin, Kotlinx Coroutines & Kotlinx Serialization",
        license = "Apache License 2.0",
        detail = "JetBrains s.r.o. & contributors",
    ),
    OpenSourceNotice(
        name = "Dagger Hilt",
        license = "Apache License 2.0",
        detail = "The Dagger Authors",
    ),
    OpenSourceNotice(
        name = "OkHttp & Coil",
        license = "Apache License 2.0",
        detail = "Square, Inc. / Coil Contributors",
    ),
    OpenSourceNotice(
        name = "MaterialKolor",
        license = "MIT License",
        detail = "Dynamic HCT palette generation",
    ),
    OpenSourceNotice(
        name = "CommonMark Java",
        license = "BSD 2-Clause License",
        detail = "Markdown & GFM table/strikethrough parsing",
    ),
)

@Composable
internal fun AboutHyloSubScreen(
    openLinksInApp: Boolean,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
) {
    val haptics = rememberHyloHaptics()
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var showLicensesSheet by rememberSaveable { mutableStateOf(false) }

    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!calmerMotion && categoryBackProgress > 0f) {
                    val direction = if (categoryBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    translationX = direction * size.width * 0.08f * categoryBackProgress
                    scaleX = detailScale
                    scaleY = detailScale
                    shape = RoundedCornerShape(detailCornerDp)
                    clip = true
                }
            },
    ) {
        Surface(
            color = colorScheme.surface,
            contentColor = colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(HostControlTestTags.CONFIG_CATEGORY_BACK),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to settings categories",
                        tint = colorScheme.onSurface,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(HyloShapeTokens.Medium)
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "About Hylo",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Version, privacy policy & open-source notices",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.ABOUT_HYLO_SCREEN),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = 16.dp + LocalHyloFloatingBarInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "about_summary") {
                HyloSegmentedCardGroup {
                    HyloSegmentedCardItem {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HyloCategoryIconBadge(
                                categoryKey = "display",
                                icon = Icons.Rounded.Description,
                                size = 40.dp,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Hylo",
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${BuildConfig.APPLICATION_ID} · MIT License",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "about_legal") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "LEGAL & OPEN SOURCE",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem {
                            AboutLinkRow(
                                categoryKey = "security",
                                icon = Icons.Rounded.PrivacyTip,
                                title = "Privacy Policy",
                                subtitle = "Zero tracking, Keystore encryption, local data controls",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    openSafeHyloUrl(
                                        context = context,
                                        rawUrl = HYLO_PRIVACY_POLICY_URL,
                                        openInApp = openLinksInApp,
                                    )
                                },
                                modifier = Modifier.testTag(HostControlTestTags.ABOUT_PRIVACY_POLICY_ROW),
                            )
                        }
                        HyloSegmentedCardItem {
                            AboutLinkRow(
                                categoryKey = "general",
                                icon = Icons.Rounded.Code,
                                title = "Source Code & Support",
                                subtitle = "github.com/jcrabapple/hylo",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    openSafeHyloUrl(
                                        context = context,
                                        rawUrl = HYLO_SOURCE_REPO_URL,
                                        openInApp = openLinksInApp,
                                    )
                                },
                                modifier = Modifier.testTag(HostControlTestTags.ABOUT_SOURCE_REPO_ROW),
                            )
                        }
                        HyloSegmentedCardItem {
                            AboutLinkRow(
                                categoryKey = "display",
                                icon = Icons.Rounded.Gavel,
                                title = "Open-Source Licenses & Font Notices",
                                subtitle = "MIT, SIL OFL 1.1 (Google Sans Flex & JetBrains Mono), Apache 2.0",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    showLicensesSheet = true
                                },
                                modifier = Modifier.testTag(HostControlTestTags.ABOUT_LICENSES_ROW),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showLicensesSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        HyloBottomSheet(
            onDismissRequest = { showLicensesSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag(HostControlTestTags.ABOUT_LICENSES_SHEET),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Open-Source Licenses & Fonts",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = "Third-party libraries and typefaces bundled with Hylo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
                HyloSegmentedCardGroup {
                    HYLO_OPEN_SOURCE_NOTICES.forEach { notice ->
                        HyloSegmentedCardItem {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = notice.name,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = notice.license,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.primary,
                                )
                                Text(
                                    text = notice.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutLinkRow(
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 60.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HyloCategoryIconBadge(
            categoryKey = categoryKey,
            icon = icon,
            size = 36.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
