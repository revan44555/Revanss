package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourcePatchPlannerTest {
    private val planner = ResourcePatchPlanner()

    private fun item(
        name: String,
        kind: String,
        value: String,
        quantity: String? = null,
        formatted: Boolean? = null,
        id: String = name
    ) = ScanManifest.ResourceItem(
        id = id, path = "res/values/strings.xml", locale = null, name = name, kind = kind,
        value = value, translatable = true, formatted = formatted, quantity = quantity,
        hasMarkup = false, markupTags = emptyList()
    )

    private fun segment(
        source: String,
        target: String,
        kind: String = "STRING",
        contextKey: String = "",
        status: TranslationMemoryEngine.Status = TranslationMemoryEngine.Status.APPROVED,
        id: String = source + target,
        targetLocale: String = "tr"
    ) = TranslationMemoryEngine.Segment(
        id = id, sourceLocale = "en", targetLocale = targetLocale, sourceText = source, targetText = target,
        resourceKind = kind, contextKey = contextKey, status = status
    )

    private fun manifest(vararg items: ScanManifest.ResourceItem) =
        ScanManifest(resources = items.toList(), sourceStrings = emptyList())

    @Test
    fun approvedStringTranslationProducesReadyEntryAndXml() {
        val plan = planner.plan(
            manifest(item("title", "STRING", "Welcome")),
            listOf(segment("Welcome", "Hoş geldiniz"))
        )
        assertTrue(plan.canDeliver)
        assertEquals(1, plan.readyEntries.size)
        assertTrue(plan.skippedEntries.isEmpty())
        assertTrue(plan.xmlContent.contains("<string name=\"title\">Hoş geldiniz</string>"))
        assertTrue(plan.findings.isEmpty())
    }

    @Test
    fun missingTranslationIsSkippedWithWarningAndBlocksDelivery() {
        val plan = planner.plan(manifest(item("title", "STRING", "Welcome")), emptyList())
        assertFalse(plan.canDeliver)
        assertTrue(plan.readyEntries.isEmpty())
        assertEquals(1, plan.skippedEntries.size)
        assertEquals("<resources/>", plan.xmlContent)
        assertTrue(plan.findings.any { it.code == "MISSING_TRANSLATION" && it.severity == ResourcePatchPlanner.Severity.WARNING })
    }

    @Test
    fun draftSegmentsAreIgnored() {
        val plan = planner.plan(
            manifest(item("title", "STRING", "Welcome")),
            listOf(segment("Welcome", "Hoş geldiniz", status = TranslationMemoryEngine.Status.DRAFT))
        )
        assertFalse(plan.canDeliver)
        assertTrue(plan.readyEntries.isEmpty())
    }

    @Test
    fun placeholderMismatchBlocksDelivery() {
        val plan = planner.plan(
            manifest(item("greeting", "STRING", "Hello %1\$s")),
            listOf(segment("Hello %1\$s", "Merhaba %2\$s"))
        )
        assertFalse(plan.canDeliver)
        assertTrue(plan.readyEntries.isEmpty())
        assertEquals(1, plan.skippedEntries.size)
        assertTrue(plan.findings.any { it.code == "PLACEHOLDER_MISMATCH" && it.severity == ResourcePatchPlanner.Severity.ERROR })
    }

    @Test
    fun matchingPlaceholdersAreAccepted() {
        val plan = planner.plan(
            manifest(item("greeting", "STRING", "Hello %1\$s")),
            listOf(segment("Hello %1\$s", "Merhaba %1\$s"))
        )
        assertTrue(plan.canDeliver)
    }

    @Test
    fun markupMismatchBlocksDelivery() {
        val plan = planner.plan(
            manifest(item("start", "STRING", "Tap <b>Start</b>")),
            listOf(segment("Tap <b>Start</b>", "Dokun <i>Başlat</i>"))
        )
        assertFalse(plan.canDeliver)
        assertTrue(plan.findings.any { it.code == "MARKUP_MISMATCH" && it.severity == ResourcePatchPlanner.Severity.ERROR })
    }

    @Test
    fun ambiguousApprovedTargetsBlockDelivery() {
        val plan = planner.plan(
            manifest(item("title", "STRING", "Welcome")),
            listOf(segment("Welcome", "Hoş geldiniz", id = "a"), segment("Welcome", "Merhaba", id = "b"))
        )
        assertFalse(plan.canDeliver)
        assertTrue(plan.findings.any { it.code == "AMBIGUOUS_TRANSLATION" && it.severity == ResourcePatchPlanner.Severity.ERROR })
    }

    @Test
    fun pluralGroupGeneratesPluralsXml() {
        val plan = planner.plan(
            manifest(
                item("coins", "PLURAL", "%d coin", quantity = "one"),
                item("coins", "PLURAL", "%d coins", quantity = "other")
            ),
            listOf(
                segment("%d coin", "%d Münze", kind = "PLURAL", contextKey = "PLURAL:coins:one", id = "p1", targetLocale = "de"),
                segment("%d coins", "%d Münzen", kind = "PLURAL", contextKey = "PLURAL:coins:other", id = "p2", targetLocale = "de")
            ),
            targetLocale = "de"
        )
        assertTrue(plan.canDeliver)
        assertEquals(2, plan.readyEntries.size)
        assertTrue(plan.xmlContent.contains("<plurals name=\"coins\">"))
        assertTrue(plan.xmlContent.contains("quantity=\"one\""))
        assertTrue(plan.xmlContent.contains("quantity=\"other\""))
        assertFalse(plan.findings.any { it.code == "PLURAL_MISSING_OTHER" })
    }

    @Test
    fun turkishPluralKeepsOnlyOtherForm() {
        val plan = planner.plan(
            manifest(
                item("coins", "PLURAL", "%d coin", quantity = "one"),
                item("coins", "PLURAL", "%d coins", quantity = "other")
            ),
            listOf(
                segment("%d coin", "%d madeni para", kind = "PLURAL", contextKey = "PLURAL:coins:one", id = "p1"),
                segment("%d coins", "%d madeni para", kind = "PLURAL", contextKey = "PLURAL:coins:other", id = "p2")
            ),
            targetLocale = "tr"
        )
        assertTrue(plan.canDeliver)
        assertEquals(1, plan.readyEntries.size)
        assertEquals("other", plan.readyEntries.single().quantity)
        assertFalse(plan.xmlContent.contains("quantity=\"one\""))
        assertTrue(plan.xmlContent.contains("quantity=\"other\""))
    }

    @Test
    fun turkishPluralWithOnlyOneFormIsNotDelivered() {
        val plan = planner.plan(
            manifest(
                item("coins", "PLURAL", "%d coin", quantity = "one"),
                item("coins", "PLURAL", "%d coins", quantity = "other")
            ),
            listOf(segment("%d coin", "%d madeni para", kind = "PLURAL", contextKey = "PLURAL:coins:one", id = "p1"))
        )
        assertFalse(plan.canDeliver)
        assertTrue(plan.readyEntries.isEmpty())
        assertTrue(plan.findings.any { it.code == "MISSING_PLURAL_QUANTITY" })
    }

    @Test
    fun codeStringsAreReportedAsNotPatchableWithoutBlockingDelivery() {
        val source = ScanManifest.SourceStringItem(
            id = "d1", path = "classes.dex", line = 0, attribute = "", value = "Saved",
            confidence = "high", classification = "TRANSLATABLE", reason = "dex literal"
        )
        val plan = planner.plan(
            ScanManifest(resources = listOf(item("title", "STRING", "Welcome")), sourceStrings = listOf(source)),
            listOf(segment("Welcome", "Hoş geldin"))
        )
        assertTrue(plan.canDeliver)
        assertTrue(plan.findings.any { it.code == "CODE_STRINGS_NOT_PATCHABLE" && it.severity == ResourcePatchPlanner.Severity.WARNING })
    }

    @Test
    fun pluralQuantityCannotCrossCategories() {
        val plan = planner.plan(
            manifest(item("coins", "PLURAL", "%d coin", quantity = "one")),
            listOf(segment("%d coin", "%d madeni para", kind = "PLURAL", contextKey = "PLURAL:coins:other", id = "p1"))
        )
        assertFalse(plan.canDeliver)
        assertTrue(plan.readyEntries.isEmpty())
    }

    @Test
    fun completeArrayIsEmittedInIndexOrder() {
        val plan = planner.plan(
            manifest(
                item("modes[0]", "STRING_ARRAY", "Easy"),
                item("modes[1]", "STRING_ARRAY", "Hard")
            ),
            listOf(segment("Easy", "Kolay", kind = "STRING_ARRAY", id = "a0"), segment("Hard", "Zor", kind = "STRING_ARRAY", id = "a1"))
        )
        assertTrue(plan.canDeliver)
        assertTrue(plan.xmlContent.contains("<string-array name=\"modes\">"))
        val easy = plan.xmlContent.indexOf("Kolay")
        val hard = plan.xmlContent.indexOf("Zor")
        assertTrue(easy >= 0 && hard > easy)
    }

    @Test
    fun incompleteArrayIsNotEmitted() {
        val plan = planner.plan(
            manifest(
                item("modes[0]", "STRING_ARRAY", "Easy"),
                item("modes[1]", "STRING_ARRAY", "Hard")
            ),
            listOf(segment("Easy", "Kolay", kind = "STRING_ARRAY", id = "a0"))
        )
        assertFalse(plan.canDeliver)
        assertFalse(plan.xmlContent.contains("string-array"))
        assertEquals(2, plan.skippedEntries.size)
        assertTrue(plan.findings.any { it.code == "INCOMPLETE_ARRAY" })
    }

    @Test
    fun resourceReferencesAreSkippedNotTranslated() {
        val plan = planner.plan(
            manifest(
                item("title", "STRING", "Welcome"),
                item("icon", "STRING", "@drawable/ic_launcher"),
                item("theme", "STRING", "?attr/colorPrimary")
            ),
            listOf(segment("Welcome", "Hoş geldiniz"))
        )
        assertTrue(plan.canDeliver)
        assertEquals(1, plan.readyEntries.size)
        assertEquals(2, plan.skippedEntries.size)
        assertTrue(plan.skippedEntries.all { it.reason == "Resource reference; not translated" })
        assertFalse(plan.xmlContent.contains("ic_launcher"))
        assertFalse(plan.xmlContent.contains("colorPrimary"))
    }

    @Test
    fun formattedFalseIsPreservedInXml() {
        val plan = planner.plan(
            manifest(item("build", "STRING", "Build 42", formatted = false)),
            listOf(segment("Build 42", "Sürüm 42"))
        )
        assertTrue(plan.canDeliver)
        assertTrue(plan.xmlContent.contains("formatted=\"false\""))
    }
}
