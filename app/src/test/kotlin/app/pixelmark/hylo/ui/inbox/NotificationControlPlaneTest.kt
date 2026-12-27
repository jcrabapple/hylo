package app.pixelmark.hylo.ui.inbox

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import app.pixelmark.hylo.system.notifications.LocalAlertSeverity
import app.pixelmark.hylo.system.notifications.LocalQuietHoursConfig
import app.pixelmark.hylo.system.notifications.evaluateLocalNotificationGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class NotificationControlPlaneTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun epochSec(year: Int, month: Int, day: Int, hour: Int, minute: Int, zone: ZoneId = utc): Double =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toEpochSecond().toDouble()

    // -------------------------------------------------------------------------
    // Pure Kotlin gate evaluator & schedule helper unit tests
    // -------------------------------------------------------------------------

    @Test
    fun evaluateLocalNotificationGate_daytimeOutsideQuietHours_allowsAll() {
        val config = LocalQuietHoursConfig(
            enabled = true,
            startMinute = 22 * 60,
            endMinute = 7 * 60,
            weekdayMask = 0b1111111,
            breakthrough = "none",
        )
        // 2026-06-15 is Monday; 14:30 UTC is outside 22:00-07:00
        val now = epochSec(2026, 6, 15, 14, 30)
        for (sev in LocalAlertSeverity.entries) {
            val decision = evaluateLocalNotificationGate(config, sev, now, utc)
            assertTrue("Expected daytime $sev to be allowed", decision.allowNow)
            assertEquals("allowed", decision.reason)
        }
    }

    @Test
    fun evaluateLocalNotificationGate_midnightWrappingQuietHours_beforeAndAfterMidnight() {
        val config = LocalQuietHoursConfig(
            enabled = true,
            startMinute = 22 * 60,
            endMinute = 7 * 60,
            weekdayMask = 0b1111111,
            breakthrough = "none",
        )
        // Monday 22:00 (inclusive start) -> blocked
        val atStart = evaluateLocalNotificationGate(config, LocalAlertSeverity.INFO, epochSec(2026, 6, 15, 22, 0), utc)
        assertFalse(atStart.allowNow)
        assertEquals("held_quiet", atStart.reason)

        // Monday 23:45 -> blocked
        val preMidnight = evaluateLocalNotificationGate(config, LocalAlertSeverity.INFO, epochSec(2026, 6, 15, 23, 45), utc)
        assertFalse(preMidnight.allowNow)

        // Tuesday 02:15 -> blocked
        val postMidnight = evaluateLocalNotificationGate(config, LocalAlertSeverity.INFO, epochSec(2026, 6, 16, 2, 15), utc)
        assertFalse(postMidnight.allowNow)

        // Tuesday 07:00 (exclusive end) -> allowed
        val atEnd = evaluateLocalNotificationGate(config, LocalAlertSeverity.INFO, epochSec(2026, 6, 16, 7, 0), utc)
        assertTrue(atEnd.allowNow)
    }

    @Test
    fun evaluateLocalNotificationGate_midnightWrap_checksYesterdayWeekdayBitOnPostMidnightHalf() {
        // Quiet hours 22:00-07:00 enabled ONLY on Monday (bit 0)
        val mondayOnlyConfig = LocalQuietHoursConfig(
            enabled = true,
            startMinute = 22 * 60,
            endMinute = 7 * 60,
            weekdayMask = 1 shl 0,
            breakthrough = "none",
        )
        // Monday 2026-06-15 02:00 -> yesterday was Sunday (bit 6 unset) -> allowed
        val mondayEarlyMorning = evaluateLocalNotificationGate(
            mondayOnlyConfig,
            LocalAlertSeverity.INFO,
            epochSec(2026, 6, 15, 2, 0),
            utc,
        )
        assertTrue("Monday 02:00 belongs to Sunday night and should be allowed", mondayEarlyMorning.allowNow)

        // Monday 2026-06-15 23:00 -> today is Monday (bit 0 set) -> blocked
        val mondayLateNight = evaluateLocalNotificationGate(
            mondayOnlyConfig,
            LocalAlertSeverity.INFO,
            epochSec(2026, 6, 15, 23, 0),
            utc,
        )
        assertFalse("Monday 23:00 should be blocked", mondayLateNight.allowNow)

        // Tuesday 2026-06-16 03:00 -> yesterday was Monday (bit 0 set) -> blocked
        val tuesdayEarlyMorning = evaluateLocalNotificationGate(
            mondayOnlyConfig,
            LocalAlertSeverity.INFO,
            epochSec(2026, 6, 16, 3, 0),
            utc,
        )
        assertFalse("Tuesday 03:00 belongs to Monday night and should be blocked", tuesdayEarlyMorning.allowNow)

        // Tuesday 2026-06-16 23:00 -> today is Tuesday (bit 1 unset) -> allowed
        val tuesdayLateNight = evaluateLocalNotificationGate(
            mondayOnlyConfig,
            LocalAlertSeverity.INFO,
            epochSec(2026, 6, 16, 23, 0),
            utc,
        )
        assertTrue("Tuesday 23:00 should be allowed", tuesdayLateNight.allowNow)
    }

    @Test
    fun evaluateLocalNotificationGate_breakthroughPolicies_criticalVsFailuresVsNone() {
        val quietTime = epochSec(2026, 6, 15, 23, 30)

        val criticalOnly = LocalQuietHoursConfig(enabled = true, breakthrough = "critical")
        assertTrue(evaluateLocalNotificationGate(criticalOnly, LocalAlertSeverity.CRITICAL, quietTime, utc).allowNow)
        assertFalse(evaluateLocalNotificationGate(criticalOnly, LocalAlertSeverity.FAILURE, quietTime, utc).allowNow)
        assertFalse(evaluateLocalNotificationGate(criticalOnly, LocalAlertSeverity.ATTENTION, quietTime, utc).allowNow)
        assertFalse(evaluateLocalNotificationGate(criticalOnly, LocalAlertSeverity.INFO, quietTime, utc).allowNow)

        val failuresAllowed = LocalQuietHoursConfig(enabled = true, breakthrough = "failures")
        assertTrue(evaluateLocalNotificationGate(failuresAllowed, LocalAlertSeverity.CRITICAL, quietTime, utc).allowNow)
        assertTrue(evaluateLocalNotificationGate(failuresAllowed, LocalAlertSeverity.FAILURE, quietTime, utc).allowNow)
        assertFalse(evaluateLocalNotificationGate(failuresAllowed, LocalAlertSeverity.ATTENTION, quietTime, utc).allowNow)
        assertFalse(evaluateLocalNotificationGate(failuresAllowed, LocalAlertSeverity.INFO, quietTime, utc).allowNow)

        val noneAllowed = LocalQuietHoursConfig(enabled = true, breakthrough = "none")
        for (sev in LocalAlertSeverity.entries) {
            assertFalse(evaluateLocalNotificationGate(noneAllowed, sev, quietTime, utc).allowNow)
        }
    }

    @Test
    fun evaluateLocalNotificationGate_hardDndAndQuickMuteOverrides() {
        val daytime = epochSec(2026, 6, 15, 12, 0)

        val hardDnd = LocalQuietHoursConfig(enabled = false, hardDnd = true, breakthrough = "failures")
        val dndDecision = evaluateLocalNotificationGate(hardDnd, LocalAlertSeverity.CRITICAL, daytime, utc)
        assertFalse(dndDecision.allowNow)
        assertEquals("hard_dnd", dndDecision.reason)

        val activeMute = LocalQuietHoursConfig(enabled = false, muteAllUntilEpochSec = daytime + 1800.0)
        val muteDecision = evaluateLocalNotificationGate(activeMute, LocalAlertSeverity.CRITICAL, daytime, utc)
        assertFalse(muteDecision.allowNow)
        assertEquals("muted_global", muteDecision.reason)

        val expiredMute = LocalQuietHoursConfig(enabled = false, muteAllUntilEpochSec = daytime - 1.0)
        val expiredDecision = evaluateLocalNotificationGate(expiredMute, LocalAlertSeverity.INFO, daytime, utc)
        assertTrue(expiredDecision.allowNow)
        assertEquals("allowed", expiredDecision.reason)
    }

    @Test
    fun secondsUntilNext8Am_computesExactLocalDurationIncludingDst() {
        // Same day before 08:00 (06:00 -> 08:00 = 2h)
        assertEquals(7200.0, secondsUntilNext8Am(epochSec(2026, 6, 15, 6, 0), utc), 0.01)

        // Exactly 08:00 -> rolls to next day 08:00 (24h)
        assertEquals(86400.0, secondsUntilNext8Am(epochSec(2026, 6, 15, 8, 0), utc), 0.01)

        // Evening 22:30 -> next day 08:00 (9.5h = 34200s)
        assertEquals(34200.0, secondsUntilNext8Am(epochSec(2026, 6, 15, 22, 30), utc), 0.01)

        // DST spring-forward in America/New_York: 2026-03-08 01:00 EST -> 08:00 EDT = 6h = 21600s
        val ny = ZoneId.of("America/New_York")
        assertEquals(21600.0, secondsUntilNext8Am(epochSec(2026, 3, 8, 1, 0, ny), ny), 0.01)
    }

    @Test
    fun inboxNotificationChannels_registersFiveCanonicalChannelsAndDetectsBlocked() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InboxNotificationChannels.registerAll(context)
        assertEquals(5, InboxNotificationChannels.ALL.size)
        assertEquals(
            InboxNotificationChannels.ALERTS_FAILURES,
            InboxNotificationChannels.normalizeChannelId("alerts_failures"),
        )
        assertEquals(
            InboxNotificationChannels.CRON_RESULTS,
            InboxNotificationChannels.normalizeChannelId("unknown_channel"),
        )

        val nm = context.getSystemService(NotificationManager::class.java)!!
        val muted = NotificationChannel(
            InboxNotificationChannels.DIGESTS,
            "Scheduled Digests",
            NotificationManager.IMPORTANCE_NONE,
        )
        nm.createNotificationChannel(muted)

        val blocked = InboxNotificationChannels.detectBlockedChannels(context)
        assertTrue(blocked.any { it.id == InboxNotificationChannels.DIGESTS })
    }

    // -------------------------------------------------------------------------
    // Robolectric Compose UI tests (>= 48.dp targets + callbacks)
    // -------------------------------------------------------------------------

    @Test
    fun globalQuickMuteCard_firesCallbacksAndMeets48dpTouchTargets() {
        val now = epochSec(2026, 6, 15, 22, 0) // 10h = 36000s until next 08:00 UTC
        val capturedDuration = AtomicReference<Double?>(null)
        val captured8Am = AtomicReference<Double?>(null)
        val resumed = AtomicBoolean(false)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                GlobalQuickMuteCard(
                    muteAllUntilEpochSec = now + 3600.0,
                    onMuteDurationSeconds = { capturedDuration.set(it) },
                    onMuteUntil8Am = { captured8Am.set(it) },
                    onResumeAlerts = { resumed.set(true) },
                    nowEpochSec = now,
                    zoneId = utc,
                )
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.QUICK_MUTE_1H)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(3600.0, capturedDuration.get()!!, 0.01)

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.QUICK_MUTE_4H)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(14400.0, capturedDuration.get()!!, 0.01)

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.QUICK_MUTE_8AM)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(36000.0, captured8Am.get()!!, 0.01)

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.QUICK_MUTE_RESUME)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(resumed.get())
    }

    @Test
    fun quietHoursVisualCard_rendersTimelineBreakthroughChipsAndHardDndSwitch() {
        val selectedBreakthrough = AtomicReference<String?>(null)
        val toggledDnd = AtomicReference<Boolean?>(null)
        val schedules = listOf(
            InboxScheduleEntity(
                machineId = "m1",
                scheduleId = 1,
                kind = InboxScheduleEntity.KIND_QUIET_HOURS,
                label = "Overnight",
                enabled = true,
                startMinute = 22 * 60,
                endMinute = 7 * 60,
                weekdayMask = 0b1111111,
                timezone = "UTC",
            ),
            InboxScheduleEntity(
                machineId = "m1",
                scheduleId = 2,
                kind = InboxScheduleEntity.KIND_DIGEST,
                label = "Morning Digest",
                enabled = true,
                startMinute = 8 * 60,
                slotMinute = 8 * 60,
                weekdayMask = 0b1111111,
                timezone = "UTC",
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                QuietHoursVisualCard(
                    schedules = schedules,
                    quietBreakthrough = "critical",
                    dndHard = false,
                    onSelectBreakthrough = { selectedBreakthrough.set(it) },
                    onToggleHardDnd = { toggledDnd.set(it) },
                    onEditQuietWindow = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.QUIET_HOURS_BAR)
            .assertIsDisplayed()
            .assertContentDescriptionContains("22:00 to 07:00", substring = true)

        listOf("critical", "failures", "none").forEach { key ->
            composeTestRule.onNodeWithTag("${NotificationControlPlaneTestTags.BREAKTHROUGH_CHIP_PREFIX}$key")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }

        composeTestRule.onNodeWithTag("${NotificationControlPlaneTestTags.BREAKTHROUGH_CHIP_PREFIX}failures")
            .performClick()
        assertEquals("failures", selectedBreakthrough.get())

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.HARD_DND_SWITCH)
            .assertIsDisplayed()
            .assertIsOff()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(true, toggledDnd.get())
    }

    @Test
    fun digestWindowsCard_firesDeliverNowAndScheduleToggle() {
        val delivered = AtomicBoolean(false)
        val toggledSchedule = AtomicReference<Pair<Int, Boolean>?>(null)
        val digestSchedule = InboxScheduleEntity(
            machineId = "m1",
            scheduleId = 7,
            kind = InboxScheduleEntity.KIND_DIGEST,
            label = "Evening Summary",
            enabled = true,
            startMinute = 18 * 60,
            slotMinute = 18 * 60,
            weekdayMask = 0b0011111,
            timezone = "UTC",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                DigestWindowsCard(
                    schedules = listOf(digestSchedule),
                    heldDigestCount = 4,
                    nextDigestAtEpochSec = epochSec(2026, 6, 15, 18, 0),
                    isBusy = false,
                    onDeliverNow = { delivered.set(true) },
                    onToggleSchedule = { id, enabled -> toggledSchedule.set(id to enabled) },
                    zoneId = utc,
                )
            }
        }

        composeTestRule.onNodeWithText("4 items held", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.DELIVER_DIGEST_NOW)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(delivered.get())

        composeTestRule.onNodeWithText("Evening Summary").performClick()
        assertEquals(7 to false, toggledSchedule.get())
    }

    @Test
    fun deliveryAuditLogCard_rendersAllDecisionBadgesAndReasons() {
        val now = epochSec(2026, 6, 15, 15, 0)
        val events = listOf(
            InboxNotificationEventEntity(
                machineId = "m1",
                eventId = 1,
                title = "Nightly Backup",
                channel = InboxNotificationChannels.ALERTS_FAILURES,
                decision = InboxNotificationEventEntity.DECISION_PUSHED,
                reason = "Failure escalated immediately",
                createdAtEpochSec = now,
            ),
            InboxNotificationEventEntity(
                machineId = "m1",
                eventId = 2,
                title = "RSS Digest",
                channel = InboxNotificationChannels.DIGESTS,
                decision = InboxNotificationEventEntity.DECISION_HELD_DIGEST,
                reason = "Queued for 18:00 digest",
                createdAtEpochSec = now,
            ),
            InboxNotificationEventEntity(
                machineId = "m1",
                eventId = 3,
                title = "Disk Check",
                channel = InboxNotificationChannels.CRON_RESULTS,
                decision = InboxNotificationEventEntity.DECISION_HELD_QUIET,
                reason = "Inside overnight quiet hours",
                createdAtEpochSec = now,
            ),
            InboxNotificationEventEntity(
                machineId = "m1",
                eventId = 4,
                title = "Slack Mirror",
                channel = InboxNotificationChannels.CRON_RESULTS,
                decision = InboxNotificationEventEntity.DECISION_MUTED_JOB,
                reason = "Job muted for 4h",
                createdAtEpochSec = now,
            ),
            InboxNotificationEventEntity(
                machineId = "m1",
                eventId = 5,
                title = "Heartbeat",
                channel = InboxNotificationChannels.ALERTS_FAILURES,
                decision = InboxNotificationEventEntity.DECISION_DEDUP_STREAK,
                reason = "Repeat failure collapsed",
                createdAtEpochSec = now,
            ),
            InboxNotificationEventEntity(
                machineId = "m1",
                eventId = 6,
                title = "Poller",
                channel = InboxNotificationChannels.CRON_RESULTS,
                decision = InboxNotificationEventEntity.DECISION_SUPPRESSED_NOISE,
                reason = "Unchanged output skipped",
                createdAtEpochSec = now,
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                DeliveryAuditLogCard(events = events, zoneId = utc)
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.AUDIT_LOG_SECTION).assertIsDisplayed()
        listOf("Pushed", "Digest", "Quiet", "Muted", "Dedup", "Noise").forEach { badge ->
            composeTestRule.onNodeWithText(badge).assertIsDisplayed()
        }
        composeTestRule.onNodeWithText("Failure escalated immediately").assertIsDisplayed()
        composeTestRule.onNodeWithText("Inside overnight quiet hours").assertIsDisplayed()
    }

    @Test
    fun inboxConnectionAndPushCard_showsUnifiedPushOnlyOnFossAndPairUnpairActions() {
        val pairedServer = InboxServerEntity(
            machineId = "m1",
            serverUrl = "https://inbox.example.com",
            deviceName = "Pixel 9",
            pushEnabled = true,
            pushDistributor = "io.heckel.ntfy",
        )
        val selectedDistributor = AtomicReference<String?>(null)
        val unpaired = AtomicBoolean(false)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxConnectionAndPushCard(
                    server = pairedServer,
                    isFossFlavor = true,
                    installedDistributors = listOf("io.heckel.ntfy", "org.unifiedpush.example"),
                    activeDistributor = "io.heckel.ntfy",
                    pushRegistered = true,
                    onPairServer = {},
                    onUnpairServer = { unpaired.set(true) },
                    onSelectDistributor = { selectedDistributor.set(it) },
                    onDisablePush = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNIFIED_PUSH_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("UnifiedPush Distributor").assertIsDisplayed()
        composeTestRule.onNodeWithText("org.unifiedpush.example").performClick()
        assertEquals("org.unifiedpush.example", selectedDistributor.get())

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNPAIR_INBOX_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertFalse("Single tap on Unpair Inbox must not unpair without confirmation", unpaired.get())
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNPAIR_CONFIRM_DIALOG).assertIsDisplayed()

        // Cancel keeps the server paired
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNPAIR_CANCEL_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertFalse(unpaired.get())
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNPAIR_CONFIRM_DIALOG).assertDoesNotExist()

        // Re-open and confirm unpair
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNPAIR_INBOX_BUTTON).performClick()
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.UNPAIR_CONFIRM_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(unpaired.get())
    }

    @Test
    fun inboxConnectionAndPushCard_unpairedShowsPairButtonAndPlayHidesUnifiedPush() {
        val pairClicked = AtomicBoolean(false)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxConnectionAndPushCard(
                    server = null,
                    isFossFlavor = false,
                    installedDistributors = listOf("io.heckel.ntfy"),
                    activeDistributor = null,
                    pushRegistered = false,
                    onPairServer = { pairClicked.set(true) },
                    onUnpairServer = {},
                    onSelectDistributor = {},
                    onDisablePush = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.PAIR_INBOX_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(pairClicked.get())
        composeTestRule.onNodeWithText("UnifiedPush Distributor").assertDoesNotExist()
    }

    @Test
    fun osChannelBlockedBanner_showsMutedChannelAndTriggersSettingsCallback() {
        val openedChannelId = AtomicReference<String?>(null)
        val blocked = listOf(InboxNotificationChannels.ALL.first())

        composeTestRule.setContent {
            HyloExpressiveTheme {
                OsChannelBlockedBanner(
                    blockedChannels = blocked,
                    onOpenChannelSettings = { openedChannelId.set(it) },
                )
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.OS_BLOCKED_BANNER)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Alerts & Failures", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Open OS Channel Settings")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(InboxNotificationChannels.ALERTS_FAILURES, openedChannelId.get())
    }

    @Test
    fun jobRuleBottomSheet_editsModeTogglesAndEmitsSaveAndTempMuteRequests() {
        val now = epochSec(2026, 6, 15, 20, 0) // 12h = 43200s until 08:00 next day
        val rule = InboxJobRuleEntity(
            machineId = "m1",
            profileName = "ops",
            jobId = "job-nightly",
            jobName = "Nightly Health Audit",
            scheduleDisplay = "0 2 * * *",
            deliverDisplay = "matrix:#ops",
            inferredClass = "explicit",
            classOverride = null,
            classReason = "deliver_external",
            classConfidence = "high",
            mode = InboxJobRuleEntity.MODE_IMMEDIATE,
            mutedUntilEpochSec = now + 7200.0,
            alwaysPushFailures = true,
            collapseRepeatAlerts = true,
            excludeNoise = false,
        )
        val savedRequests = mutableListOf<InboxJobRuleUpdateRequest>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                JobRuleBottomSheet(
                    rule = rule,
                    onDismiss = {},
                    onSave = { savedRequests.add(it) },
                    nowEpochSec = now,
                    zoneId = utc,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SHEET_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithText("Nightly Health Audit").assertIsDisplayed()
        composeTestRule.onNodeWithText("matrix:#ops").assertIsDisplayed()

        // Switch mode to Digest
        composeTestRule.onNodeWithTag("${JobRuleSheetTestTags.MODE_OPTION_PREFIX}${InboxJobRuleEntity.MODE_DIGEST}")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        // Verify temporary mute buttons (>= 48.dp) and click 4h + Unmute
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.TEMP_MUTE_4H)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(14400.0, savedRequests.last().muteForSeconds!!, 0.01)

        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.TEMP_MUTE_8AM)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(43200.0, savedRequests.last().muteForSeconds!!, 0.01)

        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.TEMP_MUTE_7D)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(7.0 * 86400.0, savedRequests.last().muteForSeconds!!, 0.01)

        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.TEMP_MUTE_CLEAR)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(savedRequests.last().clearMute)

        // Toggle granular switches (>= 48.dp)
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.ALWAYS_PUSH_FAILURES_SWITCH)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .assertIsOn()
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.COLLAPSE_REPEATS_SWITCH)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .assertIsOn()
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.EXCLUDE_NOISE_SWITCH)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .assertIsOff()
            .performClick()

        // Save rule
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SAVE_BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        val finalSave = savedRequests.last()
        assertNotNull(finalSave)
        assertEquals(InboxJobRuleEntity.MODE_DIGEST, finalSave.mode)
        assertEquals(false, finalSave.alwaysPushFailures)
        assertEquals(false, finalSave.collapseRepeatAlerts)
        assertEquals(true, finalSave.excludeNoise)
    }

    @Test
    fun notificationControlPlanePane_rendersDismissibleErrorAndStatusBanners() {
        val errorDismissed = AtomicBoolean(false)
        val statusDismissed = AtomicBoolean(false)
        val pairedServer = InboxServerEntity(
            machineId = "m1",
            serverUrl = "https://inbox.example.com",
            deviceName = "Pixel 9",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                NotificationControlPlanePane(
                    blockedChannels = emptyList(),
                    muteAllUntilEpochSec = null,
                    schedules = emptyList(),
                    quietBreakthrough = "critical",
                    dndHard = false,
                    heldDigestCount = 0,
                    nextDigestAtEpochSec = null,
                    isDigestBusy = false,
                    auditEvents = emptyList(),
                    server = pairedServer,
                    isFossFlavor = false,
                    installedDistributors = emptyList(),
                    activeDistributor = null,
                    pushRegistered = false,
                    onOpenChannelSettings = {},
                    onMuteDurationSeconds = {},
                    onMuteUntil8Am = {},
                    onResumeAlerts = {},
                    onSelectBreakthrough = {},
                    onToggleHardDnd = {},
                    onEditQuietWindow = null,
                    onDeliverDigestNow = {},
                    onToggleSchedule = { _, _ -> },
                    onPairServer = {},
                    onUnpairServer = {},
                    onSelectDistributor = {},
                    onDisablePush = {},
                    errorMessage = "Couldn't reach your Hermes Inbox server.",
                    statusMessage = "Notifications muted",
                    onDismissError = { errorDismissed.set(true) },
                    onDismissStatus = { statusDismissed.set(true) },
                )
            }
        }

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.ERROR_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithText("Couldn't reach your Hermes Inbox server.").assertIsDisplayed()
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.ERROR_DISMISS_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(errorDismissed.get())

        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.STATUS_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithText("Notifications muted").assertIsDisplayed()
        composeTestRule.onNodeWithTag(NotificationControlPlaneTestTags.STATUS_DISMISS_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(statusDismissed.get())
    }
}
