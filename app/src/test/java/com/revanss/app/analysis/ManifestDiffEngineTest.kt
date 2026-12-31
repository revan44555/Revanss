package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestDiffEngineTest {
    private val engine = ManifestDiffEngine()

    private fun resource(
        name: String = "app_name",
        value: String = "Revanss",
        path: String = "res/values/strings.xml",
        translatable: Boolean = true,
        formatted: Boolean? = null,
        hasMarkup: Boolean = false,
        quantity: String? = null,
        id: String? = null
    ) = ScanManifest.ResourceItem(
        // Identity is value-independent so edits are detected as MODIFIED.
        id = id ?: ScanManifest.resourceId("logical:$name"),
        path = path,
        locale = null,
        name = name,
        kind = "STRING",
        value = value,
        translatable = translatable,
        formatted = formatted,
        quantity = quantity,
        hasMarkup = hasMarkup
    )

    private fun sourceString(
        path: String = "classes.dex",
        line: Int = 10,
        attribute: String = "greeting",
        value: String = "Hello",
        confidence: String = "HIGH"
    ) = ScanManifest.SourceStringItem(
        id = ScanManifest.sourceStringId(path, line, attribute, value),
        path = path,
        line = line,
        attribute = attribute,
        value = value,
        confidence = confidence,
        classification = "TRANSLATABLE",
        reason = "letters",
        protectedTokens = emptyList()
    )

    private fun manifest(
        resources: List<ScanManifest.ResourceItem> = emptyList(),
        sources: List<ScanManifest.SourceStringItem> = emptyList()
    ) = ScanManifest(resources = resources, sourceStrings = sources)

    @Test
    fun identicalManifests_areAllUnchanged() {
        val manifest = manifest(
            resources = listOf(resource()),
            sources = listOf(sourceString())
        )

        val result = engine.diff(manifest, manifest.copy())

        assertFalse(result.hasChanges)
        assertTrue(result.retransmitResourceIds.isEmpty())
        assertTrue(result.retransmitSourceKeys.isEmpty())
        assertEquals(ManifestDiffEngine.Change.UNCHANGED, result.resources.single().change)
        assertEquals(ManifestDiffEngine.Change.UNCHANGED, result.sourceStrings.single().change)
    }

    @Test
    fun modifiedResourceValue_isRetransmitted() {
        val previous = resource(value = "Revanss")
        val current = resource(value = "Revanss App")

        val result = engine.diff(manifest(resources = listOf(previous)), manifest(resources = listOf(current)))

        val delta = result.resources.single()
        assertEquals(ManifestDiffEngine.Change.MODIFIED, delta.change)
        assertEquals(previous.id, delta.id)
        assertNotEquals(delta.previousFingerprint, delta.currentFingerprint)
        assertEquals(setOf(previous.id), result.retransmitResourceIds)
        assertTrue(result.hasChanges)
    }

    @Test
    fun addedAndRemovedResources_areClassified() {
        val removed = resource(name = "old_title")
        val kept = resource(name = "app_name")
        val added = resource(name = "new_title")

        val result = engine.diff(
            manifest(resources = listOf(removed, kept)),
            manifest(resources = listOf(kept, added))
        )

        assertEquals(
            mapOf(
                removed.id to ManifestDiffEngine.Change.REMOVED,
                kept.id to ManifestDiffEngine.Change.UNCHANGED,
                added.id to ManifestDiffEngine.Change.ADDED
            ),
            result.resources.associate { it.id to it.change }
        )
        assertEquals(setOf(added.id), result.retransmitResourceIds)
    }

    @Test
    fun metadataOnlyChange_marksModified() {
        val previous = resource(formatted = null)
        val current = resource(formatted = true)

        val result = engine.diff(manifest(resources = listOf(previous)), manifest(resources = listOf(current)))

        assertEquals(ManifestDiffEngine.Change.MODIFIED, result.resources.single().change)
    }

    @Test
    fun resourcePathOnlyChange_remainsUnchanged() {
        val previous = resource(path = "res/values/strings.xml")
        val current = resource(path = "res/values/strings_old.xml")

        val result = engine.diff(manifest(resources = listOf(previous)), manifest(resources = listOf(current)))

        assertEquals(ManifestDiffEngine.Change.UNCHANGED, result.resources.single().change)
        assertFalse(result.hasChanges)
    }

    @Test
    fun sourceStringValueChange_isModifiedNotAddedRemoved() {
        val previous = sourceString(value = "Hello")
        val current = sourceString(value = "Hello World")

        val result = engine.diff(manifest(sources = listOf(previous)), manifest(sources = listOf(current)))

        val delta = result.sourceStrings.single()
        assertEquals(ManifestDiffEngine.Change.MODIFIED, delta.change)
        assertEquals(setOf("classes.dex\u000010\u0000greeting"), result.retransmitSourceKeys)
    }

    @Test
    fun sourceStringAddedAndRemoved_areClassified() {
        val removed = sourceString(attribute = "old")
        val kept = sourceString(attribute = "kept")
        val added = sourceString(attribute = "new")

        val result = engine.diff(
            manifest(sources = listOf(removed, kept)),
            manifest(sources = listOf(kept, added))
        )

        assertEquals(
            mapOf(
                "classes.dex\u000010\u0000old" to ManifestDiffEngine.Change.REMOVED,
                "classes.dex\u000010\u0000kept" to ManifestDiffEngine.Change.UNCHANGED,
                "classes.dex\u000010\u0000new" to ManifestDiffEngine.Change.ADDED
            ),
            result.sourceStrings.associate { it.logicalKey to it.change }
        )
        assertEquals(setOf("classes.dex\u000010\u0000new"), result.retransmitSourceKeys)
    }

    @Test
    fun pluralQuantityAdded_isDetectedAndRetransmitted() {
        val sharedId = ScanManifest.resourceId("logical:item_count")
        val one = resource(name = "item_count", value = "1 item", quantity = "one", id = sharedId)
        val other = resource(name = "item_count", value = "%d items", quantity = "other", id = sharedId)

        val result = engine.diff(manifest(resources = listOf(one)), manifest(resources = listOf(one, other)))

        assertEquals(
            ManifestDiffEngine.Change.UNCHANGED,
            result.resources.single { it.quantity == "one" }.change
        )
        assertEquals(
            ManifestDiffEngine.Change.ADDED,
            result.resources.single { it.quantity == "other" }.change
        )
        assertEquals(setOf(sharedId), result.retransmitResourceIds)
    }

    @Test
    fun pluralValueChanged_isModified() {
        val sharedId = ScanManifest.resourceId("logical:item_count")
        val before = resource(name = "item_count", value = "1 item", quantity = "one", id = sharedId)
        val after = resource(name = "item_count", value = "One item", quantity = "one", id = sharedId)

        val result = engine.diff(manifest(resources = listOf(before)), manifest(resources = listOf(after)))

        assertEquals(ManifestDiffEngine.Change.MODIFIED, result.resources.single().change)
    }

    @Test
    fun unchangedTranslations_areExcludedFromRetransmit() {
        val changed = resource(name = "title", value = "Old")
        val unchanged = resource(name = "subtitle", value = "Same")
        val currentChanged = resource(name = "title", value = "New")

        val result = engine.diff(
            manifest(resources = listOf(changed, unchanged)),
            manifest(resources = listOf(currentChanged, unchanged))
        )

        assertEquals(setOf(changed.id), result.retransmitResourceIds)
        assertEquals(
            ManifestDiffEngine.Change.UNCHANGED,
            result.resources.single { it.id == unchanged.id }.change
        )
    }
}
