package app.morphe.patches.all.misc.resources

import kotlin.test.Test
import kotlin.test.assertEquals

class AddResourcesPatchTest {
    @Test
    fun `missing localized source strings fall back while default source strings stay required`() {
        assertEquals(
            MissingResourceAction.FAIL,
            missingStringSourceAction(AppLocale("", "")),
        )
        assertEquals(
            MissingResourceAction.SKIP,
            missingStringSourceAction(AppLocale("af-rZA", "af")),
        )
    }

    @Test
    fun `missing built in target locale falls back and non built in target is created`() {
        assertEquals(
            MissingResourceAction.FAIL,
            missingDestinationAction(AppLocale("", "")),
        )
        assertEquals(
            MissingResourceAction.SKIP,
            missingDestinationAction(AppLocale("af-rZA", "af")),
        )
        assertEquals(
            MissingResourceAction.CREATE,
            missingDestinationAction(AppLocale("ga-rIE", "ga", isBuiltInLanguage = false)),
        )
    }
}
