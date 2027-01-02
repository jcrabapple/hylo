package app.pixelmark.hylo.ui.inbox

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.INBOX_DEFAULT_LIST_LIMIT
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemListRow
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseClient
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.measureNanoTime

/**
 * Repeatable before-and-after Robolectric benchmark on 2,000 cached Hermes Inbox items with
 * 20 KB bodies, comparing:
 * - Legacy path: unbounded `SELECT *` + unindexed `MAX(tsEpochSec, COALESCE(wokeAtEpochSec, 0.0))`
 *   sort + in-memory profile/type/body scan.
 * - Optimized path: projected [InboxItemListRow] + indexed `effectiveSortSec` + SQL filtering +
 *   SQLite FTS4/LIKE search + bounded `LIMIT`.
 */
@RunWith(RobolectricTestRunner::class)
class HermesInboxListBenchmarkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun benchmark2000ItemsWith20KbBodies_projectedSqlFilterBeatsLegacyUnboundedScan() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("inbox-bench"), "bench.db")
        val recording = AtomicBoolean(false)
        val recordedSql = CopyOnWriteArrayList<String>()

        val db = Room.databaseBuilder(context, HyloDatabase::class.java, dbFile.absolutePath)
            .setQueryCallback(
                RoomDatabase.QueryCallback { sqlQuery, _ ->
                    if (recording.get()) recordedSql.add(sqlQuery)
                },
                Executor { it.run() },
            )
            .allowMainThreadQueries()
            .build()

        try {
            val machineId = "m-bench"
            val nowSec = 1_800_000_000.0
            db.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = machineId,
                    displayName = "Bench Host",
                    baseUrl = "https://bench.local",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "Session",
                    allowPrivateCleartext = true,
                    isPrimary = true,
                    createdAtEpochMs = (nowSec * 1_000.0).toLong(),
                ),
            )

            val twentyKbPadding = "A".repeat(20_000)
            val twoKbExtra = """{"padding":"${"E".repeat(1_950)}"}"""
            val oneKbDiff = """{"added_n":14,"removed_n":3,"hunks":["${"D".repeat(950)}"]}"""

            val seedItems = (1L..2_000L).map { id ->
                val isDelivery = id % 4L == 0L
                val isOps = id % 2L == 0L
                val hasNeedle = id % 200L == 0L
                InboxItemEntity(
                    machineId = machineId,
                    remoteId = id,
                    source = if (isDelivery) "delivery" else "cron",
                    lane = if (isDelivery) InboxItemEntity.LANE_DELIVERY else InboxItemEntity.LANE_RESULTS,
                    category = if (isDelivery) "report" else "cron",
                    title = "Benchmark Item #$id",
                    summary = "Summary line for item #$id",
                    body = if (hasNeedle) {
                        "$twentyKbPadding needle_quantum_benchmark_hit_$id"
                    } else {
                        "$twentyKbPadding filler_text_$id"
                    },
                    status = "ok",
                    groupKey = "job-${id % 20}",
                    groupLabel = "Job ${id % 20}",
                    profileName = if (isOps) "ops" else "default",
                    tsEpochSec = nowSec - (2_500.0 - id),
                    wokeAtEpochSec = if (id == 50L) nowSec - 1.0 else null,
                    diffJson = oneKbDiff,
                    extraJson = twoKbExtra,
                    rev = id,
                    hasFullBody = true,
                )
            }
            seedItems.chunked(250).forEach { chunk ->
                db.hermesInboxDao().upsertItems(chunk)
            }

            val okHttp = OkHttpClient()
            val repository = HermesInboxRepository(
                dao = db.hermesInboxDao(),
                credentialVault = InMemoryCredentialVault(),
                apiClient = HermesInboxApiClient(baseOkHttpClient = okHttp),
                sseClient = HermesInboxSseClient(baseOkHttpClient = okHttp),
                nowEpochMs = { (nowSec * 1_000.0).toLong() },
            )

            val rawDb = db.openHelper.readableDatabase

            fun runLegacyListAndBytes(profileFilter: String?, searchQuery: String): Pair<Int, Long> {
                var bytesRead = 0L
                var matchedCount = 0
                val lowerProfile = profileFilter?.trim()?.lowercase()
                val lowerQuery = searchQuery.trim().lowercase()
                rawDb.query(
                    """
                    SELECT * FROM inbox_items
                    WHERE machineId = ?
                      AND archived = 0
                      AND lane IN ('results', 'delivery')
                      AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= ?)
                    ORDER BY MAX(tsEpochSec, COALESCE(wokeAtEpochSec, 0.0)) DESC, remoteId DESC
                    """.trimIndent(),
                    arrayOf<Any>(machineId, nowSec),
                ).use { cursor ->
                    val titleIdx = cursor.getColumnIndexOrThrow("title")
                    val summaryIdx = cursor.getColumnIndexOrThrow("summary")
                    val bodyIdx = cursor.getColumnIndexOrThrow("body")
                    val groupLabelIdx = cursor.getColumnIndexOrThrow("groupLabel")
                    val profileIdx = cursor.getColumnIndexOrThrow("profileName")
                    val sourceIdx = cursor.getColumnIndexOrThrow("source")
                    val categoryIdx = cursor.getColumnIndexOrThrow("category")
                    val diffIdx = cursor.getColumnIndexOrThrow("diffJson")
                    val extraIdx = cursor.getColumnIndexOrThrow("extraJson")
                    while (cursor.moveToNext()) {
                        val title = cursor.getString(titleIdx).orEmpty()
                        val summary = cursor.getString(summaryIdx).orEmpty()
                        val body = cursor.getString(bodyIdx).orEmpty()
                        val groupLabel = cursor.getString(groupLabelIdx).orEmpty()
                        val profile = cursor.getString(profileIdx).orEmpty()
                        val source = cursor.getString(sourceIdx).orEmpty()
                        val category = cursor.getString(categoryIdx).orEmpty()
                        val diffJson = cursor.getString(diffIdx).orEmpty()
                        val extraJson = cursor.getString(extraIdx).orEmpty()
                        bytesRead += title.length + summary.length + body.length + groupLabel.length +
                            profile.length + source.length + category.length + diffJson.length + extraJson.length + 128L

                        if (lowerProfile != null && profile.trim().lowercase() != lowerProfile) continue
                        if (lowerQuery.isNotEmpty()) {
                            val hit = title.lowercase().contains(lowerQuery) ||
                                summary.lowercase().contains(lowerQuery) ||
                                body.lowercase().contains(lowerQuery) ||
                                groupLabel.lowercase().contains(lowerQuery) ||
                                profile.lowercase().contains(lowerQuery) ||
                                source.lowercase().contains(lowerQuery) ||
                                category.lowercase().contains(lowerQuery)
                            if (!hit) continue
                        }
                        matchedCount++
                    }
                }
                return matchedCount to bytesRead
            }

            fun estimateProjectedBytes(rows: List<InboxItemListRow>): Long =
                rows.sumOf { row ->
                    row.title.length.toLong() +
                        row.summary.length.toLong() +
                        row.source.length.toLong() +
                        row.lane.length.toLong() +
                        row.category.length.toLong() +
                        row.status.length.toLong() +
                        row.groupKey.length.toLong() +
                        row.groupLabel.length.toLong() +
                        row.profileName.length.toLong() +
                        128L
                }

            // Warmup
            runLegacyListAndBytes(profileFilter = "ops", searchQuery = "")
            repository.observeItems(
                machineId = machineId,
                lane = InboxItemEntity.LANE_RESULTS,
                filter = HermesInboxRepository.FILTER_ALL,
                profile = "ops",
                limit = INBOX_DEFAULT_LIST_LIMIT,
            ).first()

            val runs = 7
            val legacyListNanos = LongArray(runs)
            val optimizedListNanos = LongArray(runs)
            var legacyListBytes = 0L
            var optimizedListBytes = 0L

            for (i in 0 until runs) {
                legacyListNanos[i] = measureNanoTime {
                    val (_, bytes) = runLegacyListAndBytes(profileFilter = "ops", searchQuery = "")
                    legacyListBytes = bytes
                }
                optimizedListNanos[i] = measureNanoTime {
                    val rows = repository.observeItems(
                        machineId = machineId,
                        lane = InboxItemEntity.LANE_RESULTS,
                        filter = HermesInboxRepository.FILTER_ALL,
                        profile = "ops",
                        limit = INBOX_DEFAULT_LIST_LIMIT,
                    ).first()
                    assertEquals(INBOX_DEFAULT_LIST_LIMIT, rows.size)
                    assertEquals(50L, rows.first().remoteId)
                    assertEquals(14, rows.first().diffAddedN)
                    assertEquals(3, rows.first().diffRemovedN)
                    optimizedListBytes = estimateProjectedBytes(rows)
                }
            }

            val legacySearchNanos = LongArray(runs)
            val optimizedSearchNanos = LongArray(runs)
            var legacySearchBytes = 0L
            var optimizedSearchBytes = 0L

            for (i in 0 until runs) {
                legacySearchNanos[i] = measureNanoTime {
                    val (count, bytes) = runLegacyListAndBytes(
                        profileFilter = null,
                        searchQuery = "needle_quantum_benchmark_hit_1000",
                    )
                    assertEquals(1, count)
                    legacySearchBytes = bytes
                }
                optimizedSearchNanos[i] = measureNanoTime {
                    val rows = repository.observeItems(
                        machineId = machineId,
                        lane = InboxItemEntity.LANE_RESULTS,
                        filter = HermesInboxRepository.FILTER_ALL,
                        searchQuery = "needle_quantum_benchmark_hit_1000",
                        limit = INBOX_DEFAULT_LIST_LIMIT,
                    ).first()
                    assertEquals(listOf(1000L), rows.map { it.remoteId })
                    optimizedSearchBytes = estimateProjectedBytes(rows)
                }
            }

            val legacyListMedianMs = legacyListNanos.sorted()[runs / 2] / 1_000_000.0
            val optimizedListMedianMs = optimizedListNanos.sorted()[runs / 2] / 1_000_000.0
            val legacySearchMedianMs = legacySearchNanos.sorted()[runs / 2] / 1_000_000.0
            val optimizedSearchMedianMs = optimizedSearchNanos.sorted()[runs / 2] / 1_000_000.0

            println(
                "BENCHMARK_INBOX_LIST(2000x20KB): " +
                    "legacy_list_median_ms=${"%.2f".format(legacyListMedianMs)}, " +
                    "optimized_list_median_ms=${"%.2f".format(optimizedListMedianMs)}, " +
                    "legacy_list_bytes=$legacyListBytes, " +
                    "optimized_list_bytes=$optimizedListBytes | " +
                    "legacy_search_median_ms=${"%.2f".format(legacySearchMedianMs)}, " +
                    "optimized_search_median_ms=${"%.2f".format(optimizedSearchMedianMs)}, " +
                    "legacy_search_bytes=$legacySearchBytes, " +
                    "optimized_search_bytes=$optimizedSearchBytes",
            )

            assertTrue(
                "Optimized projected bytes ($optimizedListBytes) must be < 5% of legacy ($legacyListBytes)",
                optimizedListBytes * 20 < legacyListBytes,
            )
            assertTrue(
                "Optimized search projected bytes ($optimizedSearchBytes) must be < 1% of legacy ($legacySearchBytes)",
                optimizedSearchBytes * 100 < legacySearchBytes,
            )
            assertTrue(
                "Optimized list emission (${"%.2f".format(optimizedListMedianMs)}ms) must be faster than legacy (${"%.2f".format(legacyListMedianMs)}ms)",
                optimizedListMedianMs < legacyListMedianMs,
            )
            assertTrue(
                "Optimized search emission (${"%.2f".format(optimizedSearchMedianMs)}ms) must be faster than legacy (${"%.2f".format(legacySearchMedianMs)}ms)",
                optimizedSearchMedianMs < legacySearchMedianMs,
            )

            // Regression check: verify executed SQL from observeItems omits body/diffJson/extraJson and includes LIMIT.
            recordedSql.clear()
            recording.set(true)
            repository.observeItems(
                machineId = machineId,
                lane = InboxItemEntity.LANE_RESULTS,
                filter = HermesInboxRepository.FILTER_ALL,
                profile = "ops",
                searchQuery = "needle_quantum_benchmark_hit_1000",
                limit = INBOX_DEFAULT_LIST_LIMIT,
            ).first()
            recording.set(false)

            val listSelects = recordedSql.filter {
                it.trimStart().startsWith("SELECT", ignoreCase = true) &&
                    it.contains("FROM inbox_items", ignoreCase = true)
            }
            assertTrue("Expected SQL query from observeItems", listSelects.isNotEmpty())
            for (sql in listSelects) {
                val selectPart = sql.substringBefore("FROM inbox_items")
                assertFalse("List query must not fetch body: $sql", selectPart.contains("inbox_items.body", ignoreCase = true))
                assertFalse("List query must not fetch diffJson: $sql", selectPart.contains("diffJson", ignoreCase = true))
                assertFalse("List query must not fetch extraJson: $sql", selectPart.contains("extraJson", ignoreCase = true))
                assertTrue("List query must enforce LIMIT: $sql", sql.contains("LIMIT", ignoreCase = true))
            }
        } finally {
            db.close()
        }
    }
}
