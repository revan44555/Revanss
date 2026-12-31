package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceMergeEngineTest {
    private val engine = ResourceMergeEngine()
    private val planner = ResourcePatchPlanner()

    private fun readyEntry(
        name: String,
        kind: String,
        target: String,
        quantity: String? = null,
        formatted: Boolean? = null
    ) = ResourcePatchPlanner.PatchEntry(
        resourceId = name, name = name, kind = kind, quantity = quantity,
        sourceValue = "source-$name", targetValue = target,
        status = ResourcePatchPlanner.EntryStatus.READY, formatted = formatted
    )

    private fun plan(vararg entries: ResourcePatchPlanner.PatchEntry, canDeliver: Boolean = true) =
        ResourcePatchPlanner.PatchPlan(
            targetLocale = "tr", xmlContent = "", localeConfigXml = "",
            readyEntries = entries.toList(), skippedEntries = emptyList(),
            findings = emptyList(), canDeliver = canDeliver
        )

    private val existing = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="old_key">Eski değer</string>
    <string name="styled">Tap <b>Start</b></string>
</resources>"""

    @Test
    fun mergeIntoEmptyDocumentAddsString() {
        val result = engine.merge(null, plan(readyEntry("title", "STRING", "Hoş geldiniz")))
        assertTrue(result.applied)
        assertEquals(1, result.added.size)
        assertTrue(result.mergedXml.contains("<string name=\"title\">Hoş geldiniz</string>"))
        assertEquals(null, result.backupXml)
    }

    @Test
    fun existingEntriesArePreservedVerbatim() {
        val result = engine.merge(existing, plan(readyEntry("title", "STRING", "Hoş geldiniz")))
        assertTrue(result.mergedXml.contains("<string name=\"old_key\">Eski değer</string>"))
        assertTrue(result.mergedXml.contains("Tap <b>Start</b>"))
        assertTrue(result.preserved.contains("string:old_key"))
        assertTrue(result.preserved.contains("string:styled"))
        assertEquals(1, result.added.size)
    }

    @Test
    fun existingStringIsUpdatedWithChangeReport() {
        val withTitle = existing.replace("</resources>", "<string name=\"title\">Eski başlık</string></resources>")
        val result = engine.merge(withTitle, plan(readyEntry("title", "STRING", "Yeni başlık")))
        assertEquals(1, result.updated.size)
        assertEquals("Eski başlık", result.updated.single().oldValue)
        assertEquals("Yeni başlık", result.updated.single().newValue)
        assertTrue(result.mergedXml.contains("Yeni başlık"))
        assertFalse(result.mergedXml.contains("Eski başlık"))
    }

    @Test
    fun blockedPlanLeavesDocumentUntouched() {
        val result = engine.merge(existing, plan(readyEntry("title", "STRING", "Yeni"), canDeliver = false))
        assertFalse(result.applied)
        assertEquals(existing, result.mergedXml)
        assertTrue(result.added.isEmpty())
        assertTrue(result.updated.isEmpty())
    }

    @Test
    fun backupContainsOriginalDocument() {
        val result = engine.merge(existing, plan(readyEntry("title", "STRING", "Yeni")))
        assertEquals(existing, result.backupXml)
    }

    @Test
    fun arrayIsReplacedAsWhole() {
        val withArray = existing.replace("</resources>",
            "<string-array name=\"modes\"><item>Kolay eski</item><item>Zor eski</item></string-array></resources>")
        val result = engine.merge(withArray, plan(
            readyEntry("modes[0]", "STRING_ARRAY", "Kolay"),
            readyEntry("modes[1]", "STRING_ARRAY", "Zor")
        ))
        assertTrue(result.mergedXml.contains("<string-array name=\"modes\"><item>Kolay</item><item>Zor</item></string-array>"))
        assertFalse(result.mergedXml.contains("Kolay eski"))
        assertEquals(1, result.updated.size)
        assertEquals("string-array", result.updated.single().kind)
    }

    @Test
    fun arrayNotInPlanIsPreserved() {
        val withArray = existing.replace("</resources>",
            "<string-array name=\"sizes\"><item>Small</item></string-array></resources>")
        val result = engine.merge(withArray, plan(readyEntry("title", "STRING", "Yeni")))
        assertTrue(result.mergedXml.contains("<string-array name=\"sizes\"><item>Small</item></string-array>"))
        assertTrue(result.preserved.contains("array:sizes"))
    }

    @Test
    fun pluralItemIsUpdatedWithoutTouchingOtherQuantities() {
        val withPlurals = existing.replace("</resources>",
            "<plurals name=\"coins\"><item quantity=\"one\">Bir madeni para</item><item quantity=\"other\">Eski diğer</item></plurals></resources>")
        val result = engine.merge(withPlurals, plan(readyEntry("coins", "PLURAL", "Diğer yeni", quantity = "other")))
        assertTrue(result.mergedXml.contains("<item quantity=\"one\">Bir madeni para</item>"))
        assertTrue(result.mergedXml.contains("<item quantity=\"other\">Diğer yeni</item>"))
        assertTrue(result.preserved.contains("plural:coins:one"))
        assertEquals(1, result.updated.size)
        assertEquals("coins:other", result.updated.single().key)
    }

    @Test
    fun plannedMarkupIsEscapedAsText() {
        val result = engine.merge(null, plan(readyEntry("start", "STRING", "Tap <b>Start</b>")))
        assertTrue(result.mergedXml.contains("Tap &lt;b&gt;Start&lt;/b&gt;"))
        assertFalse(result.mergedXml.contains("Tap <b>Start</b>"))
    }

    @Test
    fun formattedFalseIsPreservedOnUpdate() {
        val withBuild = existing.replace("</resources>",
            "<string name=\"build\" formatted=\"false\">Build 1</string></resources>")
        val result = engine.merge(withBuild, plan(readyEntry("build", "STRING", "Sürüm 2", formatted = false)))
        assertTrue(result.mergedXml.contains("formatted=\"false\""))
        assertTrue(result.mergedXml.contains("Sürüm 2"))
    }

    @Test
    fun plannerToMergeIntegration() {
        val manifest = ScanManifest(
            resources = listOf(ScanManifest.ResourceItem(
                id = "title", path = "res/values/strings.xml", locale = null, name = "title",
                kind = "STRING", value = "Welcome", translatable = true, formatted = null,
                quantity = null, hasMarkup = false, markupTags = emptyList()
            )),
            sourceStrings = emptyList()
        )
        val segments = listOf(TranslationMemoryEngine.Segment(
            id = "seg-1", sourceLocale = "en", targetLocale = "tr",
            sourceText = "Welcome", targetText = "Hoş geldiniz",
            status = TranslationMemoryEngine.Status.APPROVED
        ))
        val plan = planner.plan(manifest, segments)
        assertTrue(plan.canDeliver)
        val result = engine.merge(existing, plan)
        assertTrue(result.applied)
        assertTrue(result.mergedXml.contains("Hoş geldiniz"))
        assertTrue(result.mergedXml.contains("Eski değer"))
        assertEquals(existing, result.backupXml)
    }
}
