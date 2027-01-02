@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.ui.settings.formatRoutineAlertBadgeLabel
import app.pixelmark.hylo.ui.settings.routineAlertBadgeStyle
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloGroupedRowContainer
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveryItem
import app.pixelmark.hylo.core.protocol.EventTriggerFilter
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.EventTriggerTestResponse
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure

@Composable
internal fun EventTriggerCard(
    trigger: EventTriggerItem,
    profiles: List<AgentProfileEntity>,
    index: Int,
    count: Int,
    isBusy: Boolean,
    alertOverride: RoutineAlertOverride? = null,
    effectiveAlertBehavior: RoutineAlertOverride = RoutineAlertOverride.SILENT,
    globalAlertMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    onConfigureAlerts: () -> Unit = {},
    onTest: () -> Unit,
    onPauseOrResume: () -> Unit,
    onOpenDeliveries: () -> Unit,
    onEdit: () -> Unit,
    onRotateSecret: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val matchingProfile = remember(profiles, trigger.effectiveProfile) {
        profiles.firstOrNull { it.profileName.equals(trigger.effectiveProfile, ignoreCase = true) }
    }
    val shapeId = AgentShapeId.fromIdOrDefault(
        matchingProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(trigger.effectiveProfile),
    )
    val seedArgb = matchingProfile?.seedColorArgb
        ?: AgentIdentityDefaults.defaultSeedArgbForProfile(trigger.effectiveProfile)
    val badgeBg = if (trigger.enabled) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFg = if (trigger.enabled) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val formattedDelivery = remember(trigger.deliver) {
        formatDeliveryTargetLabel(trigger.deliver)
    }

    HyloGroupedRowContainer(
        index = index,
        count = count,
        outerRadius = HyloShapeTokens.LargeIncreasedRadius,
        innerRadius = HyloShapeTokens.ExtraSmallRadius,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpenDeliveries,
        modifier = Modifier.testTag("${RoutinesTestTags.TRIGGER_CARD_PREFIX}${trigger.id}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AgentPolygonAvatar(
                    shapeId = shapeId,
                    contentDescription = null,
                    monogram = trigger.effectiveProfile.take(1).uppercase(),
                    visualSize = 36.dp,
                    containerColor = Color(seedArgb).copy(alpha = 0.22f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = trigger.displayTitle,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = if (trigger.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "@${trigger.effectiveProfile} · $formattedDelivery · ${trigger.runsToday}/${trigger.maxRunsPerDay} today",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = HyloShapeTokens.Full,
                    color = badgeBg,
                    contentColor = badgeFg,
                ) {
                    Text(
                        text = if (trigger.enabled) trigger.sourceDisplayLabel else "Paused",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = trigger.filterExpr.summary(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (trigger.prompt.isNotBlank()) {
                Text(
                    text = trigger.prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!trigger.lastTriggeredAt.isNullOrBlank() || !trigger.lastStatus.isNullOrBlank()) {
                val timePart = trigger.lastTriggeredAt
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "Last: ${formatRoutineTimestamp(it)}" }
                val statusPart = trigger.lastStatus
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "Status: $it" }
                Text(
                    text = listOfNotNull(timePart, statusPart).joinToString("  •  "),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!trigger.lastError.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = "Last error: ${trigger.lastError}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onTest()
                    },
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Test", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onPauseOrResume()
                    },
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (trigger.enabled) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (trigger.enabled) "Pause" else "Resume", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onOpenDeliveries()
                    },
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Logs", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                val (alertBg, alertFg, alertIcon) = routineAlertBadgeStyle(effectiveAlertBehavior)
                val alertLabel = formatRoutineAlertBadgeLabel(
                    override = alertOverride,
                    effective = effectiveAlertBehavior,
                    globalMode = globalAlertMode,
                )
                val isAlertActive = globalAlertMode != RoutineNotificationMode.OFF &&
                    effectiveAlertBehavior != RoutineAlertOverride.SILENT
                if (isAlertActive) {
                    FilledTonalButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onConfigureAlerts()
                        },
                        shape = HyloShapeTokens.Full,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = alertBg,
                            contentColor = alertFg,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("${RoutinesTestTags.TRIGGER_ALERT_BUTTON_PREFIX}${trigger.id}"),
                    ) {
                        Icon(alertIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(alertLabel, style = MaterialTheme.typography.labelMediumEmphasized)
                    }
                } else {
                    IconButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onConfigureAlerts()
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag("${RoutinesTestTags.TRIGGER_ALERT_BUTTON_PREFIX}${trigger.id}"),
                    ) {
                        Icon(
                            imageVector = alertIcon,
                            contentDescription = "Alerts: $alertLabel",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                var overflowExpanded by rememberSaveable(trigger.id) { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { overflowExpanded = true },
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More actions for ${trigger.displayTitle}",
                        )
                    }
                    HyloSegmentedDropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                    ) {
                        HyloSegmentedMenuItem(
                            text = "Notifications",
                            icon = Icons.Rounded.Notifications,
                            onClick = {
                                overflowExpanded = false
                                onConfigureAlerts()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Edit",
                            icon = Icons.Rounded.Edit,
                            onClick = {
                                overflowExpanded = false
                                onEdit()
                            },
                        )
                        if (!trigger.webhookUrl.isNullOrBlank()) {
                            HyloSegmentedMenuItem(
                                text = "Copy webhook URL",
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    overflowExpanded = false
                                    copyToClipboard(
                                        context = context,
                                        label = "Webhook URL",
                                        text = trigger.webhookUrl.orEmpty(),
                                        sensitive = false,
                                    )
                                },
                            )
                        }
                        if (trigger.source.equals(EventTriggerItem.SOURCE_WEBHOOK, ignoreCase = true) ||
                            trigger.source.equals(EventTriggerItem.SOURCE_GITHUB, ignoreCase = true) ||
                            trigger.hasSigningSecret
                        ) {
                            HyloSegmentedMenuItem(
                                text = "Rotate secret",
                                icon = Icons.Rounded.Key,
                                enabled = !isBusy,
                                onClick = {
                                    overflowExpanded = false
                                    onRotateSecret()
                                },
                            )
                        }
                        HyloSegmentedMenuItem(
                            text = "Delete",
                            icon = Icons.Rounded.Delete,
                            isDestructive = true,
                            enabled = !isBusy,
                            onClick = {
                                overflowExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EventTriggerEditorSheet(
    existingTrigger: EventTriggerItem?,
    profiles: List<AgentProfileEntity>,
    activeProfileName: String,
    deliveryTargets: List<String>,
    isBusy: Boolean,
    onRotateSecret: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        source: String,
        profile: String,
        filterExpr: EventTriggerFilter,
        prompt: String,
        deliver: String,
        cooldownSeconds: Int,
        maxRunsPerDay: Int,
    ) -> Unit,
) {
    val context = LocalContext.current
    val formKey = existingTrigger?.id ?: "new_trigger"
    var name by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.name.orEmpty()) }
    var source by rememberSaveable(formKey) {
        mutableStateOf(existingTrigger?.source?.ifBlank { EventTriggerItem.SOURCE_WEBHOOK } ?: EventTriggerItem.SOURCE_WEBHOOK)
    }
    var profile by rememberSaveable(formKey) {
        mutableStateOf(existingTrigger?.effectiveProfile ?: activeProfileName.ifBlank { "default" })
    }
    var eventType by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.filterExpr?.eventType.orEmpty()) }
    var senderGlob by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.filterExpr?.senderGlob.orEmpty()) }
    var subjectContains by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.filterExpr?.subjectContains.orEmpty()) }
    var repo by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.filterExpr?.repo.orEmpty()) }
    var branch by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.filterExpr?.branch.orEmpty()) }
    var prompt by rememberSaveable(formKey) { mutableStateOf(existingTrigger?.prompt.orEmpty()) }
    var deliver by rememberSaveable(formKey) {
        mutableStateOf(existingTrigger?.deliver?.ifBlank { "teammate" } ?: "teammate")
    }
    var cooldownText by rememberSaveable(formKey) {
        mutableStateOf((existingTrigger?.cooldownSeconds ?: 60).toString())
    }
    var maxRunsText by rememberSaveable(formKey) {
        mutableStateOf((existingTrigger?.maxRunsPerDay ?: 25).toString())
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val allDeliverTargets = remember(deliveryTargets, deliver) {
        (listOf("teammate", "inbox", "local") + deliveryTargets + deliver)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
    val selectableProfiles = remember(profiles, profile, activeProfileName) {
        val names = profiles.map { it.profileName }.ifEmpty {
            listOf(activeProfileName.ifBlank { "default" })
        }
        (names + profile).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (existingTrigger == null) "New Event Trigger" else "Edit Event Trigger",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Trigger name") },
                placeholder = { Text("GitHub PR Mention Triage") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.TRIGGER_SHEET_NAME),
            )

            Text("Event source", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EventTriggerItem.SUPPORTED_SOURCES.forEach { src ->
                    FilterChip(
                        selected = source.equals(src, ignoreCase = true),
                        onClick = { source = src },
                        label = { Text(src.uppercase()) },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                }
            }

            Text("Target teammate", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selectableProfiles.forEach { profName ->
                    FilterChip(
                        selected = profile.equals(profName, ignoreCase = true),
                        onClick = { profile = profName },
                        label = { Text("@$profName") },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                }
            }

            Text("Structured filter rules", style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(
                value = eventType,
                onValueChange = { eventType = it },
                label = { Text("Event type (optional)") },
                placeholder = { Text("pull_request.opened / issues / release") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (source.equals(EventTriggerItem.SOURCE_EMAIL, ignoreCase = true) ||
                source.equals(EventTriggerItem.SOURCE_INBOX, ignoreCase = true)
            ) {
                OutlinedTextField(
                    value = senderGlob,
                    onValueChange = { senderGlob = it },
                    label = { Text("Sender pattern (optional)") },
                    placeholder = { Text("*@github.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subjectContains,
                    onValueChange = { subjectContains = it },
                    label = { Text("Subject contains (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (source.equals(EventTriggerItem.SOURCE_GITHUB, ignoreCase = true)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = repo,
                        onValueChange = { repo = it },
                        label = { Text("Repo (owner/repo)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = branch,
                        onValueChange = { branch = it },
                        label = { Text("Branch") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Teammate instructions") },
                placeholder = { Text("Inspect this event and summarize required next steps.") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.TRIGGER_SHEET_PROMPT),
            )

            Text("Deliver output to", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                allDeliverTargets.forEach { target ->
                    FilterChip(
                        selected = deliver.equals(target, ignoreCase = true),
                        onClick = { deliver = target },
                        label = { Text(target) },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = cooldownText,
                    onValueChange = { cooldownText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Cooldown (sec)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = maxRunsText,
                    onValueChange = { maxRunsText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Max runs / day") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }

            if (existingTrigger != null && !existingTrigger.webhookUrl.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Ingress webhook URL", style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = existingTrigger.webhookUrl.orEmpty(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    copyToClipboard(
                                        context = context,
                                        label = "Webhook URL",
                                        text = existingTrigger.webhookUrl.orEmpty(),
                                        sensitive = false,
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy URL")
                            }
                            if (onRotateSecret != null) {
                                OutlinedButton(
                                    onClick = onRotateSecret,
                                    enabled = !isBusy,
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rotate secret")
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onSave(
                            name,
                            source,
                            profile,
                            EventTriggerFilter(
                                senderGlob = senderGlob.trim().takeIf { it.isNotEmpty() },
                                subjectContains = subjectContains.trim().takeIf { it.isNotEmpty() },
                                eventType = eventType.trim().takeIf { it.isNotEmpty() },
                                repo = repo.trim().takeIf { it.isNotEmpty() },
                                branch = branch.trim().takeIf { it.isNotEmpty() },
                            ),
                            prompt,
                            deliver,
                            cooldownText.toIntOrNull() ?: 60,
                            maxRunsText.toIntOrNull() ?: 25,
                        )
                    },
                    enabled = !isBusy && name.isNotBlank(),
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.TRIGGER_SHEET_SUBMIT),
                ) {
                    Text(if (existingTrigger == null) "Create Trigger" else "Save Trigger")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

/**
 * Screenshot-protected (`FLAG_SECURE`) one-time reveal dialog for trigger HMAC signing secrets.
 */
@Composable
internal fun EventTriggerSecretDialog(
    secret: String,
    webhookUrl: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activityWindow = context.findRoutinesActivity()?.window
    EnforceWindowFlagSecure(activityWindow)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        EnforceWindowFlagSecure(dialogWindow)

        Surface(
            shape = HyloShapeTokens.ExtraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 440.dp)
                .testTag(RoutinesTestTags.TRIGGER_SECRET_DIALOG),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Webhook Signing Secret",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                }

                Text(
                    text = "Copy this HMAC-SHA256 signing secret now. Hylo only shows it once and blocks screenshots while this dialog is open.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = secret,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        modifier = Modifier.padding(12.dp),
                    )
                }

                if (!webhookUrl.isNullOrBlank()) {
                    Text(
                        text = "URL: $webhookUrl",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    FilledTonalButton(
                        onClick = {
                            copyToClipboard(
                                context = context,
                                label = "Trigger signing secret",
                                text = secret,
                                sensitive = true,
                            )
                        },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy secret")
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
internal fun EventTriggerDeliveriesSheet(
    trigger: EventTriggerItem,
    deliveries: List<EventTriggerDeliveryItem>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onOpenSession: (sessionId: String, title: String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(RoutinesTestTags.TRIGGER_DELIVERIES_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Deliveries · ${trigger.displayTitle}",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(contentDescription = "Loading trigger deliveries")
                    }
                }
                deliveries.isEmpty() -> {
                    Text(
                        text = "No inbound events recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            deliveries,
                            key = { idx, item -> eventTriggerDeliveryItemKey(trigger, item, idx) },
                        ) { _, item ->
                            val isRejected = item.status in setOf("signature_failed", "rate_limited", "failed")
                            Surface(
                                shape = HyloShapeTokens.Large,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isRejected) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                        ) {
                                            Text(
                                                text = item.status.ifBlank { "received" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isRejected) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                },
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                        if (!item.receivedAt.isNullOrBlank()) {
                                            Text(
                                                text = formatRoutineTimestamp(item.receivedAt.orEmpty()),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (item.summary.isNotBlank()) {
                                        Text(
                                            text = item.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (item.reason.isNotBlank()) {
                                        Text(
                                            text = item.reason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    val runSid = item.runSessionId?.trim().orEmpty()
                                    if (runSid.isNotEmpty()) {
                                        TextButton(
                                            onClick = { onOpenSession(runSid, trigger.displayTitle) },
                                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open in Chat")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun EventTriggerTestDialog(
    trigger: EventTriggerItem,
    lastResult: EventTriggerTestResponse?,
    isBusy: Boolean,
    onRunTest: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var payloadText by rememberSaveable(trigger.id) {
        mutableStateOf(
            when (trigger.source.lowercase()) {
                EventTriggerItem.SOURCE_EMAIL ->
                    """{"sender":"alerts@github.com","subject":"Build alert","body":"Check workflow status"}"""
                EventTriggerItem.SOURCE_GITHUB ->
                    """{"event_type":"pull_request.opened","repo":"owner/repo","branch":"main"}"""
                else ->
                    """{"event_type":"deploy.finished","status":"ok"}"""
            },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = HyloShapeTokens.ExtraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 460.dp)
                .testTag(RoutinesTestTags.TRIGGER_TEST_DIALOG),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Dry-run · ${trigger.displayTitle}",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = "Simulates filter matching and rendered teammate prompt without dispatching a run.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = payloadText,
                    onValueChange = { payloadText = it },
                    label = { Text("Sample JSON payload") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (lastResult != null) {
                    HorizontalDivider()
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = if (lastResult.matched) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (lastResult.matched) "Matched filter" else "Filtered out",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                            if (lastResult.reason.isNotBlank()) {
                                Text(lastResult.reason, style = MaterialTheme.typography.labelSmall)
                            }
                            if (lastResult.renderedPrompt.isNotBlank()) {
                                Text(
                                    text = lastResult.renderedPrompt,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = { onRunTest(payloadText) },
                        enabled = !isBusy,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Run dry test")
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(
    context: Context,
    label: String,
    text: String,
    sensitive: Boolean,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text).apply {
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    clipboard.setPrimaryClip(clip)
}

private tailrec fun Context.findRoutinesActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findRoutinesActivity()
    else -> null
}
