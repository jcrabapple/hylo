@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.settings

import app.pixelmark.hylo.ui.host.HostControlTestTags

import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val HYLO_PRIVACY_POLICY_URL = "https://github.com/jcrabapple/hylo/blob/main/PRIVACY.md"
internal const val HYLO_SOURCE_REPO_URL = "https://github.com/jcrabapple/hylo"
internal const val ABOUT_DIAGNOSTIC_LOGS_ROW = "about_diagnostic_logs_row"
internal const val DIAGNOSTIC_EXPORT_SHEET = "diagnostic_export_sheet"
internal const val DIAGNOSTIC_EXPORT_CONFIRM_BUTTON = "diagnostic_export_confirm_button"

private val HYLO_FULL_LICENSE_TEXTS: List<Pair<String, String>> = listOf(
    "CommonMark Java — BSD 2-Clause License" to """
        Copyright (c) 2015, Robin Stocker
        All rights reserved.

        Redistribution and use in source and binary forms, with or without
        modification, are permitted provided that the following conditions are met:

        * Redistributions of source code must retain the above copyright notice, this
          list of conditions and the following disclaimer.

        * Redistributions in binary form must reproduce the above copyright notice,
          this list of conditions and the following disclaimer in the documentation
          and/or other materials provided with the distribution.

        THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
        AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
        IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
        DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
        FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
        DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
        SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
        CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
        OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
        OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
    """.trimIndent(),
    "MaterialKolor — MIT License" to """
        MIT License

        Copyright (c) 2026 Jordon de Hoog

        Permission is hereby granted, free of charge, to any person obtaining a copy
        of this software and associated documentation files (the "Software"), to deal
        in the Software without restriction, including without limitation the rights
        to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
        copies of the Software, and to permit persons to whom the Software is
        furnished to do so, subject to the following conditions:

        The above copyright notice and this permission notice shall be included in all
        copies or substantial portions of the Software.

        THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
        IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
        FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
        AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
        LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
        OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
        SOFTWARE.
    """.trimIndent(),
    "Apache License 2.0 Components" to """
                                         Apache License
                                   Version 2.0, January 2004
                                http://www.apache.org/licenses/

           TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

           1. Definitions.

              "License" shall mean the terms and conditions for use, reproduction,
              and distribution as defined by Sections 1 through 9 of this document.

              "Licensor" shall mean the copyright owner or entity authorized by
              the copyright owner that is granting the License.

              "Legal Entity" shall mean the union of the acting entity and all
              other entities that control, are controlled by, or are under common
              control with that entity. For the purposes of this definition,
              "control" means (i) the power, direct or indirect, to cause the
              direction or management of such entity, whether by contract or
              otherwise, or (ii) ownership of fifty percent (50%) or more of the
              outstanding shares, or (iii) beneficial ownership of such entity.

              "You" (or "Your") shall mean an individual or Legal Entity
              exercising permissions granted by this License.

              "Source" form shall mean the preferred form for making modifications,
              including but not limited to software source code, documentation
              source, and configuration files.

              "Object" form shall mean any form resulting from mechanical
              transformation or translation of a Source form, including but
              not limited to compiled object code, generated documentation,
              and conversions to other media types.

              "Work" shall mean the work of authorship, whether in Source or
              Object form, made available under the License, as indicated by a
              copyright notice that is included in or attached to the work
              (an example is provided in the Appendix below).

              "Derivative Works" shall mean any work, whether in Source or Object
              form, that is based on (or derived from) the Work and for which the
              editorial revisions, annotations, elaborations, or other modifications
              represent, as a whole, an original work of authorship. For the purposes
              of this License, Derivative Works shall not include works that remain
              separable from, or merely link (or bind by name) to the interfaces of,
              the Work and Derivative Works thereof.

              "Contribution" shall mean any work of authorship, including
              the original version of the Work and any modifications or additions
              to that Work or Derivative Works thereof, that is intentionally
              submitted to Licensor for inclusion in the Work by the copyright owner
              or by an individual or Legal Entity authorized to submit on behalf of
              the copyright owner. For the purposes of this definition, "submitted"
              means any form of electronic, verbal, or written communication sent
              to the Licensor or its representatives, including but not limited to
              communication on electronic mailing lists, source code control systems,
              and issue tracking systems that are managed by, or on behalf of, the
              Licensor for the purpose of discussing and improving the Work, but
              excluding communication that is conspicuously marked or otherwise
              designated in writing by the copyright owner as "Not a Contribution."

              "Contributor" shall mean Licensor and any individual or Legal Entity
              on behalf of whom a Contribution has been received by Licensor and
              subsequently incorporated within the Work.

           2. Grant of Copyright License. Subject to the terms and conditions of
              this License, each Contributor hereby grants to You a perpetual,
              worldwide, non-exclusive, no-charge, royalty-free, irrevocable
              copyright license to reproduce, prepare Derivative Works of,
              publicly display, publicly perform, sublicense, and distribute the
              Work and such Derivative Works in Source or Object form.

           3. Grant of Patent License. Subject to the terms and conditions of
              this License, each Contributor hereby grants to You a perpetual,
              worldwide, non-exclusive, no-charge, royalty-free, irrevocable
              (except as stated in this section) patent license to make, have made,
              use, offer to sell, sell, import, and otherwise transfer the Work,
              where such license applies only to those patent claims licensable
              by such Contributor that are necessarily infringed by their
              Contribution(s) alone or by combination of their Contribution(s)
              with the Work to which such Contribution(s) was submitted. If You
              institute patent litigation against any entity (including a
              cross-claim or counterclaim in a lawsuit) alleging that the Work
              or a Contribution incorporated within the Work constitutes direct
              or contributory patent infringement, then any patent licenses
              granted to You under this License for that Work shall terminate
              as of the date such litigation is filed.

           4. Redistribution. You may reproduce and distribute copies of the
              Work or Derivative Works thereof in any medium, with or without
              modifications, and in Source or Object form, provided that You
              meet the following conditions:

              (a) You must give any other recipients of the Work or
                  Derivative Works a copy of this License; and

              (b) You must cause any modified files to carry prominent notices
                  stating that You changed the files; and

              (c) You must retain, in the Source form of any Derivative Works
                  that You distribute, all copyright, patent, trademark, and
                  attribution notices from the Source form of the Work,
                  excluding those notices that do not pertain to any part of
                  the Derivative Works; and

              (d) If the Work includes a "NOTICE" text file as part of its
                  distribution, then any Derivative Works that You distribute must
                  include a readable copy of the attribution notices contained
                  within such NOTICE file, excluding those notices that do not
                  pertain to any part of the Derivative Works, in at least one
                  of the following places: within a NOTICE text file distributed
                  as part of the Derivative Works; within the Source form or
                  documentation, if provided along with the Derivative Works; or,
                  within a display generated by the Derivative Works, if and
                  wherever such third-party notices normally appear. The contents
                  of the NOTICE file are for informational purposes only and
                  do not modify the License. You may add Your own attribution
                  notices within Derivative Works that You distribute, alongside
                  or as an addendum to the NOTICE text from the Work, provided
                  that such additional attribution notices cannot be construed
                  as modifying the License.

              You may add Your own copyright statement to Your modifications and
              may provide additional or different license terms and conditions
              for use, reproduction, or distribution of Your modifications, or
              for any such Derivative Works as a whole, provided Your use,
              reproduction, and distribution of the Work otherwise complies with
              the conditions stated in this License.

           5. Submission of Contributions. Unless You explicitly state otherwise,
              any Contribution intentionally submitted for inclusion in the Work
              by You to the Licensor shall be under the terms and conditions of
              this License, without any additional terms or conditions.
              Notwithstanding the above, nothing herein shall supersede or modify
              the terms of any separate license agreement you may have executed
              with Licensor regarding such Contributions.

           6. Trademarks. This License does not grant permission to use the trade
              names, trademarks, service marks, or product names of the Licensor,
              except as required for reasonable and customary use in describing the
              origin of the Work and reproducing the content of the NOTICE file.

           7. Disclaimer of Warranty. Unless required by applicable law or
              agreed to in writing, Licensor provides the Work (and each
              Contributor provides its Contributions) on an "AS IS" BASIS,
              WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
              implied, including, without limitation, any warranties or conditions
              of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
              PARTICULAR PURPOSE. You are solely responsible for determining the
              appropriateness of using or redistributing the Work and assume any
              risks associated with Your exercise of permissions under this License.

           8. Limitation of Liability. In no event and under no legal theory,
              whether in tort (including negligence), contract, or otherwise,
              unless required by applicable law (such as deliberate and grossly
              negligent acts) or agreed to in writing, shall any Contributor be
              liable to You for damages, including any direct, indirect, special,
              incidental, or consequential damages of any character arising as a
              result of this License or out of the use or inability to use the
              Work (including but not limited to damages for loss of goodwill,
              work stoppage, computer failure or malfunction, or any and all
              other commercial damages or losses), even if such Contributor
              has been advised of the possibility of such damages.

           9. Accepting Warranty or Additional Liability. While redistributing
              the Work or Derivative Works thereof, You may choose to offer,
              and charge a fee for, acceptance of support, warranty, indemnity,
              or other liability obligations and/or rights consistent with this
              License. However, in accepting such obligations, You may act only
              on Your own behalf and on Your sole responsibility, not on behalf
              of any other Contributor, and only if You agree to indemnify,
              defend, and hold each Contributor harmless for any liability
              incurred by, or claims asserted against, such Contributor by reason
              of your accepting any such warranty or additional liability.

           END OF TERMS AND CONDITIONS

           APPENDIX: How to apply the Apache License to your work.

              To apply the Apache License to your work, attach the following
              boilerplate notice, with the fields enclosed by brackets "[]"
              replaced with your own identifying information. (Don't include
              the brackets!)  The text should be enclosed in the appropriate
              comment syntax for the file format. We also recommend that a
              file or class name and description of purpose be included on the
              same "printed page" as the copyright notice for easier
              identification within third-party archives.

           Copyright [yyyy] [name of copyright owner]

           Licensed under the Apache License, Version 2.0 (the "License");
           you may not use this file except in compliance with the License.
           You may obtain a copy of the License at

               http://www.apache.org/licenses/LICENSE-2.0

           Unless required by applicable law or agreed to in writing, software
           distributed under the License is distributed on an "AS IS" BASIS,
           WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
           See the License for the specific language governing permissions and
           limitations under the License.
    """.trimIndent(),
)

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
        detail = "Copyright (c) 2026 Jordon de Hoog · Dynamic HCT palette generation",
    ),
    OpenSourceNotice(
        name = "CommonMark Java",
        license = "BSD 2-Clause License",
        detail = "Copyright (c) 2015, Robin Stocker · Markdown & GFM table/strikethrough parsing",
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
    val coroutineScope = rememberCoroutineScope()
    var showLicensesSheet by rememberSaveable { mutableStateOf(false) }
    var showDiagnosticsSheet by rememberSaveable { mutableStateOf(false) }
    var isExportingDiagnostics by rememberSaveable { mutableStateOf(false) }
    var diagnosticStatusMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var diagnosticStatusIsError by rememberSaveable { mutableStateOf(false) }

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
                HyloSegmentedListGroup {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                        colors = HyloSegmentedListDefaults.colors(),
                        modifier = Modifier.hyloSegmentedListItem(index = 0, count = 1),
                        leadingContent = {
                            HyloCategoryIconBadge(
                                categoryKey = "display",
                                icon = Icons.Rounded.Description,
                                size = 40.dp,
                            )
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        },
                    ) {
                        Text(
                            text = "Hylo",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = colorScheme.onSurface,
                        )
                    }
                }
            }

            item(key = "about_diagnostics") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "SUPPORT & DIAGNOSTICS",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    HyloSegmentedListGroup {
                        AboutLinkRow(
                            index = 0,
                            count = 1,
                            categoryKey = "diagnostics",
                            icon = Icons.Rounded.BugReport,
                            title = "Diagnostic logs",
                            subtitle = "Export a redacted ZIP bundle for troubleshooting",
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                diagnosticStatusMessage = null
                                diagnosticStatusIsError = false
                                showDiagnosticsSheet = true
                            },
                            modifier = Modifier.testTag(ABOUT_DIAGNOSTIC_LOGS_ROW),
                        )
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
                    HyloSegmentedListGroup {
                        AboutLinkRow(
                            index = 0,
                            count = 3,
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
                        AboutLinkRow(
                            index = 1,
                            count = 3,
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
                        AboutLinkRow(
                            index = 2,
                            count = 3,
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
                HyloSegmentedListGroup {
                    HYLO_OPEN_SOURCE_NOTICES.forEachIndexed { index, notice ->
                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(
                                index = index,
                                count = HYLO_OPEN_SOURCE_NOTICES.size,
                            ),
                            colors = HyloSegmentedListDefaults.colors(),
                            modifier = Modifier.hyloSegmentedListItem(
                                index = index,
                                count = HYLO_OPEN_SOURCE_NOTICES.size,
                            ),
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                            },
                        ) {
                            Text(
                                text = notice.name,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = colorScheme.onSurface,
                            )
                        }
                    }
                }
                Text(
                    text = "FULL LICENSE TEXTS",
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                HYLO_FULL_LICENSE_TEXTS.forEach { (heading, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showDiagnosticsSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        HyloBottomSheet(
            onDismissRequest = {
                if (!isExportingDiagnostics) {
                    showDiagnosticsSheet = false
                    diagnosticStatusMessage = null
                    diagnosticStatusIsError = false
                }
            },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag(DIAGNOSTIC_EXPORT_SHEET),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HyloCategoryIconBadge(
                        categoryKey = "diagnostics",
                        icon = Icons.Rounded.BugReport,
                        size = 40.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Export diagnostic logs",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = "Create a redacted ZIP archive you can share for bug reports.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HyloSegmentedListGroup {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = HyloSegmentedListDefaults.colors(),
                        modifier = Modifier.hyloSegmentedListItem(index = 0, count = 2),
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "• App version, build number, and flavor",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "• Android version, device model, locale, and timezone",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "• Recent app-scoped logs with automated redaction (up to 256 KB)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    ) {
                        Text(
                            text = "INCLUDED IN THIS ZIP",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = colorScheme.primary,
                        )
                    }
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = HyloSegmentedListDefaults.colors(),
                        modifier = Modifier.hyloSegmentedListItem(index = 1, count = 2),
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "• No chat messages, conversations, or prompts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "• No gateway tokens, API keys, cookies, passwords, or private keys",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    ) {
                        Text(
                            text = "NOT INCLUDED",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = colorScheme.secondary,
                        )
                    }
                }

                val statusText = diagnosticStatusMessage
                if (!statusText.isNullOrBlank()) {
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = if (diagnosticStatusIsError) {
                            colorScheme.errorContainer
                        } else {
                            colorScheme.secondaryContainer
                        },
                        contentColor = if (diagnosticStatusIsError) {
                            colorScheme.onErrorContainer
                        } else {
                            colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            showDiagnosticsSheet = false
                            diagnosticStatusMessage = null
                            diagnosticStatusIsError = false
                        },
                        enabled = !isExportingDiagnostics,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            isExportingDiagnostics = true
                            diagnosticStatusMessage = null
                            diagnosticStatusIsError = false
                            coroutineScope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    exportRedactedDiagnosticsZip(context)
                                }
                                isExportingDiagnostics = false
                                result.onSuccess { zipFile ->
                                    val shared = shareDiagnosticZip(context, zipFile)
                                    if (shared) {
                                        showDiagnosticsSheet = false
                                    } else {
                                        diagnosticStatusIsError = true
                                        diagnosticStatusMessage =
                                            "Diagnostic ZIP created (${zipFile.name}), but no compatible share target was found."
                                    }
                                }.onFailure { err ->
                                    val safeDetail = GatewayErrorMapper.sanitizeTechnicalDetail(err.message)
                                    diagnosticStatusIsError = true
                                    diagnosticStatusMessage = if (safeDetail != null) {
                                        "Couldn't create diagnostic logs ($safeDetail)."
                                    } else {
                                        "Couldn't create diagnostic logs. Please try again."
                                    }
                                }
                            }
                        },
                        enabled = !isExportingDiagnostics,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(DIAGNOSTIC_EXPORT_CONFIRM_BUTTON),
                    ) {
                        if (isExportingDiagnostics) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(18.dp),
                                color = colorScheme.onPrimary,
                                contentDescription = "Preparing diagnostic ZIP",
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Preparing ZIP…",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = "Export & share ZIP",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun AboutLinkRow(
    index: Int,
    count: Int,
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        modifier = modifier.hyloSegmentedListItem(index = index, count = count, minHeight = 60.dp),
        leadingContent = {
            HyloCategoryIconBadge(
                categoryKey = categoryKey,
                icon = icon,
                size = 36.dp,
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
