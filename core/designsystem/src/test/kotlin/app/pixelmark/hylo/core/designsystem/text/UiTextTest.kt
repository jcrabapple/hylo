package app.pixelmark.hylo.core.designsystem.text

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.designsystem.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiTextTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dynamicStringResolvesDirectly() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val text = UiText.DynamicString("Custom server banner")
        assertEquals("Custom server banner", text.asString(context))

        composeRule.setContent {
            Text(text = text.asString())
        }
        composeRule.onNodeWithText("Custom server banner").assertIsDisplayed()
    }

    @Test
    fun stringResourceResolvesPlainAndFormatted() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val plain = UiText.StringResource(R.string.ds_status_banner_dismiss)
        val formatted = UiText.StringResource(R.string.ds_labeled_value_cd, "CPU", "42%")

        assertEquals(context.getString(R.string.ds_status_banner_dismiss), plain.asString(context))
        assertEquals("CPU: 42%", formatted.asString(context))

        composeRule.setContent {
            Text(text = formatted.asString())
        }
        composeRule.onNodeWithText("CPU: 42%").assertIsDisplayed()
    }

    @Test
    fun equalityAndHashCodeCompareArgsByContent() {
        val first = UiText.StringResource(R.string.ds_labeled_value_cd, "A", "B")
        val second = UiText.StringResource(R.string.ds_labeled_value_cd, "A", "B")
        val different = UiText.StringResource(R.string.ds_labeled_value_cd, "A", "C")

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, different)

        val pluralOne = UiText.PluralResource(123, 1, 1)
        val pluralOneCopy = UiText.PluralResource(123, 1, 1)
        val pluralTwo = UiText.PluralResource(123, 2, 2)

        assertEquals(pluralOne, pluralOneCopy)
        assertEquals(pluralOne.hashCode(), pluralOneCopy.hashCode())
        assertNotEquals(pluralOne, pluralTwo)
    }
}
