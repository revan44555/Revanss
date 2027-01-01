package com.revanss.app.analysis

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTranslationTest {
    private fun segment(source: String, target: String, placeholders: String = "") =
        TranslationMemoryEngine.Segment(
            id = "s1",
            sourceLocale = "en",
            targetLocale = "tr",
            sourceText = source,
            targetText = target,
            resourceId = "0x1",
            contextKey = "STRING:title",
            resourceKind = "STRING",
            placeholderSignature = placeholders,
            markupSignature = "",
            status = TranslationMemoryEngine.Status.DRAFT,
            provenance = "PROJECT_SCAN:resources.arsc",
            updatedAtEpochMillis = 0L
        )

    @Test
    fun cleanTranslationIsApprovable() {
        assertTrue(AutoTranslation.isApprovable(segment("Hello", "Merhaba"), TranslationMemoryEngine()))
    }

    @Test
    fun placeholderMismatchIsNotApproved() {
        assertFalse(
            AutoTranslation.isApprovable(
                segment("You have %1\$d coins", "Paran var"),
                TranslationMemoryEngine()
            )
        )
    }

    @Test
    fun emptyTranslationIsNotApproved() {
        assertFalse(AutoTranslation.isApprovable(segment("Hello", "  "), TranslationMemoryEngine()))
    }

    @Test
    fun gateRejectsUntranslatedEvenWhenValidatorPasses() {
        assertFalse(AutoTranslation.isApprovable(segment("Save", "Save"), TranslationMemoryEngine()))
    }
}
