package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanManifestMapperTest {
    private fun resource(
        id: String,
        type: String?,
        name: String?,
        strings: List<String> = emptyList(),
        complex: List<ArscResourceTableInspector.ComplexItem> = emptyList()
    ) = ArscResourceTableInspector.Resource(
        resourceId = id, packageName = "com.example", type = type, name = name,
        configurations = listOf("default"), stringValues = strings,
        complexItems = complex,
        variants = strings.map { ArscResourceTableInspector.ResourceVariant("default", "STRING", it) } +
            complex.map {
                ArscResourceTableInspector.ResourceVariant(
                    "default", it.valueType, it.text, it.mapKeyId, it.mapKeyName
                )
            }
    )

    private fun variant(config: String, text: String?) =
        ArscResourceTableInspector.ResourceVariant(config, "STRING", text)

    private fun report(resources: List<ArscResourceTableInspector.Resource>) =
        ArscResourceTableInspector.Report(
            resources = resources, resourceCount = resources.size,
            stringValueCount = 0, complexEntryCount = 0, warnings = emptyList()
        )

    @Test
    fun mapsStringsArraysAndPlurals() {
        val manifest = ScanManifestMapper.fromArsc(report(listOf(
            resource("0x1", "string", "title", strings = listOf("Welcome")),
            resource("0x2", "array", "modes", complex = listOf(
                ArscResourceTableInspector.ComplexItem(1, "STRING", "Easy", "item_0"),
                ArscResourceTableInspector.ComplexItem(2, "STRING", "Hard", "item_1")
            )),
            resource("0x3", "plurals", "coins", complex = listOf(
                ArscResourceTableInspector.ComplexItem(1, "STRING", "%d coin", "one"),
                ArscResourceTableInspector.ComplexItem(2, "STRING", "%d coins", "other")
            ))
        )))
        assertEquals(5, manifest.resources.size)
        val title = manifest.resources.single { it.name == "title" }
        assertEquals("STRING", title.kind)
        assertEquals("Welcome", title.value)
        assertEquals("0x1", title.id)
        val modes = manifest.resources.filter { it.kind == "STRING_ARRAY" }
        assertEquals(listOf("modes[0]", "modes[1]"), modes.map { it.name })
        assertEquals(listOf("Easy", "Hard"), modes.map { it.value })
        val coins = manifest.resources.filter { it.kind == "PLURAL" }
        assertEquals(listOf("one", "other"), coins.map { it.quantity })
        assertTrue(coins.all { it.name == "coins" })
    }

    @Test
    fun skipsBlankValuesAndUnknownTypes() {
        val manifest = ScanManifestMapper.fromArsc(report(listOf(
            resource("0x1", "string", "empty", strings = listOf("  ")),
            resource("0x2", "string", "no-name-value", strings = emptyList()),
            resource("0x3", "color", "theme_color", strings = listOf("#FF0000")),
            resource("0x4", "string", null, strings = listOf("Named")),
            resource("0x5", "string", "kept", strings = listOf("Value"))
        )))
        assertEquals(1, manifest.resources.size)
        assertEquals("kept", manifest.resources.single().name)
    }

    @Test
    fun dexStringsBecomeSourceCandidates() {
        val dexReport = DexStringTableInspector.Report(
            version = "035",
            declaredStringCount = 3,
            strings = listOf(
                DexStringTableInspector.DexString(0, "Welcome"),
                DexStringTableInspector.DexString(1, "https://example.com"),
                DexStringTableInspector.DexString(2, "  ")
            ),
            decodedCharacterCount = 20
        )
        val manifest = ScanManifestMapper.fromArscAndDex(
            report(listOf(resource("0x1", "string", "title", strings = listOf("Title")))),
            listOf(ApkArchiveInspector.DexFileReport("classes.dex", dexReport))
        )
        assertEquals(1, manifest.resources.size)
        assertEquals(1, manifest.sourceStrings.size)
        val candidate = manifest.sourceStrings.single()
        assertEquals("Welcome", candidate.value)
        assertEquals("classes.dex", candidate.path)
        assertEquals("TRANSLATABLE", candidate.classification)
    }

    @Test
    fun propagatesSourceLocale() {
        val manifest = ScanManifestMapper.fromArsc(
            report(listOf(resource("0x1", "string", "title", strings = listOf("Welcome")))),
            sourceLocale = "en"
        )
        assertEquals("en", manifest.resources.single().locale)
    }

    @Test
    fun qualifiedVariantsNeverBecomeSourceText() {
        val manifest = ScanManifestMapper.fromArsc(
            report(listOf(
                ArscResourceTableInspector.Resource(
                    resourceId = "0x1", packageName = "com.example", type = "string", name = "title",
                    configurations = listOf("tr", "default"), stringValues = listOf("Merhaba", "Hello"),
                    complexItems = emptyList(),
                    variants = listOf(variant("tr", "Merhaba"), variant("default", "Hello"))
                ),
                ArscResourceTableInspector.Resource(
                    resourceId = "0x2", packageName = "com.example", type = "string", name = "tr_only",
                    configurations = listOf("tr"), stringValues = listOf("Sadece"),
                    complexItems = emptyList(), variants = listOf(variant("tr", "Sadece"))
                )
            )),
            sourceLocale = "en"
        )
        assertEquals(listOf("title"), manifest.resources.map { it.name })
        assertEquals("Hello", manifest.resources.single().value)
    }

    @Test
    fun arrayItemsSharingOneResourceIdStayDistinct() {
        val manifest = ScanManifestMapper.fromArsc(report(listOf(
            resource("0x2", "array", "modes", complex = listOf(
                ArscResourceTableInspector.ComplexItem(1, "STRING", "Easy", "item_0"),
                ArscResourceTableInspector.ComplexItem(2, "STRING", "Hard", "item_1")
            ))
        )), sourceLocale = "en")
        val result = ScanToTranslationMemoryMapper.map(manifest, "en", "tr", includeHardcoded = false)
        assertEquals(2, result.resourceSegments)
        assertEquals(2, result.segments.map { it.id }.distinct().size)
    }

    @Test
    fun libraryResourcesAreExcludedFromScan() {
        val manifest = ScanManifestMapper.fromArsc(report(listOf(
            resource("0x1", "string", "exo_controls_playback_speeds", strings = listOf("Speed")),
            resource("0x2", "string", "mtrl_badge_content_description", strings = listOf("Badge")),
            resource("0x3", "string", "play_button", strings = listOf("Play"))
        )), sourceLocale = "en")
        assertEquals(listOf("play_button"), manifest.resources.map { it.name })
    }

    @Test
    fun nonTextValuesAreNotScanned() {
        val manifest = ScanManifestMapper.fromArsc(report(listOf(
            resource("0x1", "string", "cls", strings = listOf("com.example.Foo")),
            resource("0x2", "string", "num", strings = listOf("89348715463")),
            resource("0x3", "string", "title", strings = listOf("Welcome back"))
        )), sourceLocale = "en")
        assertEquals(listOf("title"), manifest.resources.map { it.name })
    }
}
