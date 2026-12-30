package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TmxCodecTest {
    @Test
    fun exportImportRoundTripPreservesPlainTextAndCustomMetadataButRequiresReapproval() {
        val approved = sample(status = TranslationMemoryEngine.Status.APPROVED)
        val xml = TmxCodec.export(listOf(approved), "en", "tr")
        assertTrue(xml.contains("version=\"1.4\""))
        assertTrue(xml.contains("xml:lang=\"en\""))
        val imported = TmxCodec.import(xml, "en", "tr")
        assertEquals(1, imported.segments.size)
        val restored = imported.segments.single()
        assertEquals(approved.sourceText, restored.sourceText)
        assertEquals(approved.targetText, restored.targetText)
        assertEquals(approved.resourceId, restored.resourceId)
        assertEquals(approved.contextKey, restored.contextKey)
        assertEquals(approved.placeholderSignature, restored.placeholderSignature)
        assertEquals(TranslationMemoryEngine.Status.DRAFT, restored.status)
        assertTrue(restored.provenance.startsWith("TMX_IMPORT:"))
    }

    @Test
    fun serializerEscapesXmlTextAndParserRestoresIt() {
        val original = sample(
            source = "A & <button>Start</button>",
            target = "A & <knopka>",
            status = TranslationMemoryEngine.Status.APPROVED
        )
        val xml = TmxCodec.export(listOf(original), "en", "tr")
        assertTrue(xml.contains("&amp;"))
        assertTrue(xml.contains("&lt;button&gt;"))
        val restored = TmxCodec.import(xml, "en", "tr").segments.single()
        assertEquals(original.sourceText, restored.sourceText)
        assertEquals(original.targetText, restored.targetText)
    }

    @Test
    fun importsOnlyRequestedLocalePairAndSkipsMissingPairs() {
        val xml = """
            <tmx version="1.4">
              <header srclang="en"/>
              <body>
                <tu tuid="one">
                  <tuv xml:lang="en"><seg>Hello</seg></tuv>
                  <tuv xml:lang="tr"><seg>Merhaba</seg></tuv>
                </tu>
                <tu tuid="two">
                  <tuv xml:lang="en"><seg>Goodbye</seg></tuv>
                  <tuv xml:lang="de"><seg>Auf Wiedersehen</seg></tuv>
                </tu>
              </body>
            </tmx>
        """.trimIndent()
        val result = TmxCodec.import(xml, "en", "tr")
        assertEquals(1, result.segments.size)
        assertEquals(1, result.skippedUnits)
    }

    @Test
    fun rejectsDoctypeAndExternalEntityPayloads() {
        val xml = """<!DOCTYPE tmx [<!ENTITY x SYSTEM "file:///etc/passwd">]><tmx version="1.4"><body/></tmx>"""
        try {
            TmxCodec.import(xml, "en", "tr")
            fail("DOCTYPE must be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("DOCTYPE"))
        }
    }

    @Test
    fun skipsUnitsWithInlineMarkupInsteadOfFlatteningCodes() {
        val xml = """
            <tmx version="1.4"><body><tu>
              <tuv xml:lang="en"><seg>Tap <bpt i="1">&lt;b&gt;</bpt>here<ept i="1">&lt;/b&gt;</ept></seg></tuv>
              <tuv xml:lang="tr"><seg>Buraya dokun</seg></tuv>
            </tu></body></tmx>
        """.trimIndent()
        val result = TmxCodec.import(xml, "en", "tr")
        assertTrue(result.segments.isEmpty())
        assertEquals(1, result.skippedUnits)
        assertTrue(result.warnings.single().contains("inline TMX markup"))
    }

    @Test
    fun duplicateLanguageVariantsAreSkipped() {
        val xml = """
            <tmx version="1.4"><body><tu>
              <tuv xml:lang="en"><seg>One</seg></tuv>
              <tuv xml:lang="en-US"><seg>Two</seg></tuv>
              <tuv xml:lang="tr"><seg>Bir</seg></tuv>
            </tu></body></tmx>
        """.trimIndent()
        val result = TmxCodec.import(xml, "en", "tr")
        assertTrue(result.segments.isEmpty())
        assertEquals(1, result.skippedUnits)
    }

    @Test
    fun exportIncludesOnlyApprovedSegments() {
        val draft = sample("draft", status = TranslationMemoryEngine.Status.DRAFT)
        val approved = sample("approved", status = TranslationMemoryEngine.Status.APPROVED)
        val imported = TmxCodec.import(TmxCodec.export(listOf(draft, approved), "en", "tr"), "en", "tr")
        assertEquals(1, imported.segments.size)
        assertEquals("approved", imported.segments.single().id.removePrefix("tmx-"))
    }

    @Test
    fun decodesUtf16BomDocuments() {
        val xml = """<tmx version="1.4"><body/></tmx>"""
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + xml.toByteArray(Charsets.UTF_16LE)
        assertTrue(TmxCodec.decode(bytes).contains("<tmx"))
    }

    @Test
    fun rejectsInvalidLocalePair() {
        try {
            TmxCodec.import("<tmx version=\"1.4\"><body/></tmx>", "en", "en-US")
            fail("Same-language pair must be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("locale pair"))
        }
    }

    private fun sample(
        id: String = "segment-42",
        source: String = "Open settings",
        target: String = "Parametrləri aç",
        status: TranslationMemoryEngine.Status
    ) = TranslationMemoryEngine.Segment(
        id = id,
        sourceLocale = "en",
        targetLocale = "tr",
        sourceText = source,
        targetText = target,
        resourceId = "settings_open",
        contextKey = "settings_screen",
        resourceKind = "STRING",
        placeholderSignature = "%s",
        markupSignature = "b",
        glossaryVersion = 3,
        status = status,
        provenance = "HUMAN_REVIEW",
        updatedAtEpochMillis = 123456L
    )
}
