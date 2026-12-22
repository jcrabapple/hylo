package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class RoutineTemplatesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun saveUpdateDeleteAndLruEviction_respectsMaxTemplatesBound() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val file = File(tempFolder.newFolder("tpl"), "tpl.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { file })
        val repo = RoutineTemplatesRepository(ds)

        for (i in 1..RoutineTemplatesRepository.MAX_TEMPLATES) {
            repo.saveTemplate(
                SavedRoutineTemplate(
                    id = "t-$i",
                    name = "Template $i",
                    promptTemplate = "Run task $i",
                    defaultProfileName = "coder",
                    updatedAtEpochMs = i.toLong(),
                ),
            )
        }

        // Update t-1 so t-2 becomes the oldest entry and gets evicted by t-51.
        repo.saveTemplate(
            SavedRoutineTemplate(
                id = "t-1",
                name = "Template 1 Updated",
                promptTemplate = "Run updated 1",
                defaultProfileName = "ops",
                updatedAtEpochMs = 999L,
            ),
        )
        repo.saveTemplate(
            SavedRoutineTemplate(
                id = "t-51",
                name = "Template 51",
                promptTemplate = "Run 51",
                defaultProfileName = "coder",
                updatedAtEpochMs = 1_000L,
            ),
        )

        val list = repo.templates.first()
        assertEquals(RoutineTemplatesRepository.MAX_TEMPLATES, list.size)
        assertEquals("t-51", list.first().id)
        assertEquals("Template 1 Updated", list.first { it.id == "t-1" }.name)
        assertFalse(list.any { it.id == "t-2" })

        repo.deleteTemplate("t-51")
        val afterDelete = repo.templates.first()
        assertEquals(RoutineTemplatesRepository.MAX_TEMPLATES - 1, afterDelete.size)
        assertTrue(afterDelete.none { it.id == "t-51" })
    }
}
