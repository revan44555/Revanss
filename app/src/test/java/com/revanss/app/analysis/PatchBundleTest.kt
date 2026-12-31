package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PatchBundleTest {
    private fun metadata(sourceLocale: String = "en") =
        """{"sourceLocale":"$sourceLocale","targetLocale":"tr"}"""

    private fun validBundle() = PatchBundle(
        sourceLocale = "en",
        files = listOf(
            PatchBundleFile("revanss-values-tr.xml", "<resources/>"),
            PatchBundleFile("locale_config.xml", "<locale-config/>"),
            PatchBundleFile(PatchBundle.METADATA_FILE_NAME, metadata())
        )
    )

    @Test
    fun validBundle_passesValidationAndRoundTrips() {
        val bundle = validBundle()
        assertTrue(bundle.validate().isEmpty())

        val restored = PatchBundle.fromJson(bundle.toJson())
        assertEquals(bundle, restored)
    }

    @Test
    fun pathTraversalFileName_isRejected() {
        val bundle = validBundle().copy(
            files = listOf(PatchBundleFile("../evil.xml", "x"))
        )
        assertTrue(bundle.validate().any { it.contains("Disallowed patch file name") })
    }

    @Test
    fun duplicateFileNames_areRejected() {
        val bundle = validBundle().copy(
            files = listOf(
                PatchBundleFile("locale_config.xml", "a"),
                PatchBundleFile("locale_config.xml", "b")
            )
        )
        assertTrue(bundle.validate().any { it.contains("Duplicate patch file name") })
    }

    @Test
    fun blankSourceLocale_isRejected() {
        val bundle = validBundle().copy(sourceLocale = "  ")
        assertTrue(bundle.validate().any { it.contains("Source locale is required") })
    }

    @Test
    fun identicalLocales_areRejected() {
        val bundle = validBundle().copy(sourceLocale = "tr", targetLocale = "tr")
        assertTrue(bundle.validate().any { it.contains("must differ") })
    }

    @Test
    fun oversizeFile_isRejected() {
        val bundle = validBundle().copy(
            files = listOf(
                PatchBundleFile("revanss-values-tr.xml", "x".repeat(PatchBundle.MAX_FILE_BYTES + 1))
            )
        )
        assertTrue(bundle.validate().any { it.contains("byte limit") })
    }

    @Test
    fun metadataLocaleMismatch_isRejected() {
        val bundle = validBundle().copy(sourceLocale = "de")
        assertTrue(bundle.validate().any { it.contains("does not match") })
    }

    @Test
    fun invalidMetadataJson_isRejected() {
        val bundle = validBundle().copy(
            files = listOf(PatchBundleFile(PatchBundle.METADATA_FILE_NAME, "not json"))
        )
        assertTrue(bundle.validate().any { it.contains("not valid JSON") })
    }

    @Test
    fun fromJson_rejectsInvalidDocuments() {
        listOf(
            "not json",
            """{"schemaVersion":1,"sourceLocale":"en","files":[{"name":"evil.xml","content":"x"}]}"""
        ).forEach { json ->
            try {
                PatchBundle.fromJson(json)
                fail("expected rejection for: $json")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
    }
}
