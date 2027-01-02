@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens

@Composable
internal fun SaveTaskAsRoutineSheet(
    initialName: String,
    initialPrompt: String,
    defaultProfileName: String,
    availableProfiles: List<String>,
    onSaveTemplate: (SavedRoutineTemplate) -> Unit,
    onScheduleAsCron: (name: String, prompt: String, profileName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scrubbed = remember(initialPrompt) {
        RoutineTemplateEngine.scrubPromptForRoutine(initialPrompt)
    }
    var name by rememberSaveable(initialName) { mutableStateOf(initialName.trim().ifBlank { "Saved task" }) }
    var promptTemplate by rememberSaveable(initialPrompt) { mutableStateOf(scrubbed.scrubbedText) }
    var selectedProfile by rememberSaveable(defaultProfileName) {
        mutableStateOf(defaultProfileName.trim().ifBlank { "default" })
    }
    val requiredOverrides = remember { mutableStateMapOf<String, Boolean>() }
    val defaultOverrides = remember { mutableStateMapOf<String, String>() }

    val parsedSpecs = remember(promptTemplate) {
        RoutineTemplateEngine.extractVariables(promptTemplate)
    }
    val suggestedBlanks = remember(promptTemplate) {
        RoutineTemplateEngine.detectSuggestedBlanks(promptTemplate)
    }
    val profileOptions = remember(availableProfiles, defaultProfileName) {
        (listOf(defaultProfileName.ifBlank { "default" }) + availableProfiles)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
    val canSubmit = name.isNotBlank() && promptTemplate.isNotBlank()

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(RoutinesTestTags.SAVE_TASK_ROUTINE_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Save Task as Routine",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            if (scrubbed.redactionCount > 0) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(RoutinesTestTags.SAVE_TASK_REDACTION_BANNER),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Scrubbed ${scrubbed.redactionCount} sensitive value(s) into protected vault tokens.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Routine Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.SAVE_TASK_NAME_INPUT),
            )

            if (profileOptions.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Target agent profile",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        profileOptions.forEach { profile ->
                            FilterChip(
                                selected = selectedProfile.equals(profile, ignoreCase = true),
                                onClick = { selectedProfile = profile },
                                label = { Text("@$profile", maxLines = 1, softWrap = false) },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = promptTemplate,
                onValueChange = { promptTemplate = it },
                label = { Text("Prompt Template") },
                supportingText = {
                    Text("Use {{variable}} or {{variable:default}}. {{vault:...}} and {{ask_user:...}} stay protected.")
                },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.SAVE_TASK_PROMPT_INPUT),
            )

            if (suggestedBlanks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Turn concrete values into blanks",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        suggestedBlanks.forEach { candidate ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    promptTemplate = RoutineTemplateEngine.replaceCandidateWithPlaceholder(
                                        promptTemplate,
                                        candidate,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = "${candidate.kind}: ${candidate.literalValue.take(28)}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("${RoutinesTestTags.SAVE_TASK_SUGGESTION_PREFIX}${candidate.suggestedVariableName}"),
                            )
                        }
                    }
                }
            }

            if (parsedSpecs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Fill-in-the-blank variables",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HyloSegmentedListGroup {
                        parsedSpecs.forEachIndexed { index, spec ->
                            val currentDefault = defaultOverrides[spec.name] ?: spec.defaultValue
                            val isRequired = requiredOverrides[spec.name] ?: spec.required
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(
                                    index = index,
                                    count = parsedSpecs.size,
                                ),
                                colors = HyloSegmentedListDefaults.colors(),
                                modifier = Modifier.hyloSegmentedListItem(
                                    index = index,
                                    count = parsedSpecs.size,
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "{{${spec.name}}}",
                                            style = MaterialTheme.typography.titleSmallEmphasized,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text("Required", style = MaterialTheme.typography.labelSmall)
                                            Switch(
                                                checked = isRequired,
                                                onCheckedChange = { requiredOverrides[spec.name] = it },
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = currentDefault,
                                        onValueChange = { defaultOverrides[spec.name] = it },
                                        label = { Text("Default for ${spec.label}") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onScheduleAsCron(
                            name.trim(),
                            promptTemplate.trim(),
                            selectedProfile,
                        )
                    },
                    enabled = canSubmit,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.SAVE_TASK_SCHEDULE_CRON_BUTTON),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Schedule Cron", maxLines = 1)
                }
                Button(
                    onClick = {
                        val savedVars = parsedSpecs.map { spec ->
                            spec.copy(
                                defaultValue = (defaultOverrides[spec.name] ?: spec.defaultValue).trim(),
                                required = requiredOverrides[spec.name] ?: spec.required,
                            ).toSavedVariable()
                        }
                        onSaveTemplate(
                            SavedRoutineTemplate(
                                name = name.trim(),
                                promptTemplate = promptTemplate.trim(),
                                defaultProfileName = selectedProfile,
                                variables = savedVars,
                            ),
                        )
                    },
                    enabled = canSubmit,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.SAVE_TASK_SAVE_TEMPLATE_BUTTON),
                ) {
                    Text("Save template", maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun RunRoutineTemplateSheet(
    template: SavedRoutineTemplate,
    onEditInComposer: (profileName: String, prompt: String) -> Unit,
    onSendNow: (profileName: String, prompt: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val specs = remember(template) {
        if (template.variables.isNotEmpty()) {
            template.variables.map {
                TemplateVariableSpec(
                    name = it.name,
                    label = it.label.ifBlank { RoutineTemplateEngine.humanizeVariableName(it.name) },
                    defaultValue = it.defaultValue,
                    required = it.required,
                )
            }
        } else {
            RoutineTemplateEngine.extractVariables(template.promptTemplate)
        }
    }
    val values = remember(template.id) {
        mutableStateMapOf<String, String>().apply {
            specs.forEach { put(it.name, it.defaultValue) }
        }
    }
    val previewResult = RoutineTemplateEngine.substitute(
        template = template.promptTemplate,
        specs = specs,
        values = values,
    )

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(RoutinesTestTags.RUN_TEMPLATE_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = template.name,
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                text = "Runs in a new chat with @${template.defaultProfileName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            specs.forEach { spec ->
                val isMissing = spec.name in previewResult.missingRequired
                OutlinedTextField(
                    value = values[spec.name].orEmpty(),
                    onValueChange = { values[spec.name] = it },
                    label = { Text(if (spec.required) "${spec.label} *" else spec.label) },
                    isError = isMissing,
                    supportingText = if (isMissing) {
                        { Text("Required") }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${RoutinesTestTags.RUN_TEMPLATE_VAR_PREFIX}${spec.name}"),
                )
            }

            Surface(
                shape = HyloShapeTokens.Medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = previewResult.renderedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { onEditInComposer(template.defaultProfileName, previewResult.renderedText) },
                    enabled = previewResult.isValid,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.RUN_TEMPLATE_EDIT_BUTTON),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Edit first", maxLines = 1)
                }
                Button(
                    onClick = { onSendNow(template.defaultProfileName, previewResult.renderedText) },
                    enabled = previewResult.isValid,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(RoutinesTestTags.RUN_TEMPLATE_SEND_BUTTON),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Send now", maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
