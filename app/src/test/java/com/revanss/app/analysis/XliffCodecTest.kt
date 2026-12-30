package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XliffCodecTest {
    @Test fun roundTripPreservesTextAndMetadataButReimportsAsDraft() {
        val original = sample(TranslationMemoryEngine.Status.APPROVED)
        val xml = XliffCodec.export(listOf(original), "en", "tr")
        assertTrue(xml.contains("version=\"1.2\""))
        val imported = XliffCodec.import(xml, "en", "tr")
        assertEquals(1, imported.segments.size)
        val restored = imported.segments.single()
        assertEquals(original.sourceText, restored.sourceText)
        assertEquals(original.targetText, restored.targetText)
        assertEquals(original.resourceId, restored.resourceId)
        assertEquals(original.contextKey, restored.contextKey)
        assertEquals(original.placeholderSignature, restored.placeholderSignature)
        assertEquals(TranslationMemoryEngine.Status.DRAFT, restored.status)
    }

    @Test fun supportsNamespacedDocumentsAndXmlEscaping() {
        val xml = """<xliff xmlns="urn:oasis:names:tc:xliff:document:1.2" version="1.2"><file source-language="en" target-language="tr"><body><trans-unit id="a"><source>A &amp; B</source><target>C &lt; D</target></trans-unit></body></file></xliff>"""
        val result = XliffCodec.import(xml, "en", "tr")
        assertEquals("A & B", result.segments.single().sourceText)
        assertEquals("C < D", result.segments.single().targetText)
    }

    @Test fun skipsInlineCodesTranslateNoAndMissingTarget() {
        val xml = """<xliff version="1.2"><file source-language="en" target-language="tr"><body>
          <trans-unit id="inline"><source>Tap <g id="1">here</g></source><target>Bas</target></trans-unit>
          <trans-unit id="locked" translate="no"><source>Build</source><target>Derle</target></trans-unit>
          <trans-unit id="missing"><source>Open</source></trans-unit>
          <trans-unit id="ok"><source>Play</source><target>Oyna</target></trans-unit>
        </body></file></xliff>"""
        val result = XliffCodec.import(xml, "en", "tr")
        assertEquals(1, result.segments.size)
        assertEquals("Play", result.segments.single().sourceText)
        assertEquals(3, result.skippedUnits)
    }

    @Test fun filtersFilesBySelectedLocalePair() {
        val xml = """<xliff version="1.2">
          <file source-language="en" target-language="tr"><body><trans-unit id="tr"><source>Open</source><target>Aç</target></trans-unit></body></file>
          <file source-language="en" target-language="de"><body><trans-unit id="de"><source>Open</source><target>Öffnen</target></trans-unit></body></file>
        </xliff>"""
        val result = XliffCodec.import(xml, "en", "tr")
        assertEquals(1, result.segments.size)
        assertEquals("Aç", result.segments.single().targetText)
        assertEquals(1, result.skippedUnits)
    }

    @Test fun rejectsDtdAndXliff20() {
        try {
            XliffCodec.import("""<!DOCTYPE xliff [<!ENTITY x SYSTEM "file:///etc/passwd">]><xliff version="1.2"/>""", "en", "tr")
            fail("DOCTYPE must be rejected")
        } catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("DOCTYPE")) }
        try {
            XliffCodec.import("""<xliff version="2.0"/>""", "en", "tr")
            fail("XLIFF 2.0 must not be accepted")
        } catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("1.2")) }
    }

    @Test fun exportsApprovedOnlyAndEscapesXml() {
        val draft = sample(TranslationMemoryEngine.Status.DRAFT)
        val approved = sample(TranslationMemoryEngine.Status.APPROVED).copy(
            sourceText = "A & <button>", targetText = "A & <control>"
        )
        val xml = XliffCodec.export(listOf(draft, approved), "en", "tr")
        assertTrue(xml.contains("&amp;"))
        assertTrue(xml.contains("&lt;button&gt;"))
        val restored = XliffCodec.import(xml, "en", "tr").segments.single()
        assertEquals(approved.sourceText, restored.sourceText)
        assertEquals(approved.targetText, restored.targetText)
    }

    private fun sample(status: TranslationMemoryEngine.Status) = TranslationMemoryEngine.Segment(
        id = "segment-42", sourceLocale = "en", targetLocale = "tr",
        sourceText = "Open settings", targetText = "Parametrləri aç",
        resourceId = "settings_open", contextKey = "settings_screen",
        resourceKind = "STRING", placeholderSignature = "%s", markupSignature = "b",
        glossaryVersion = 3, status = status, provenance = "HUMAN_REVIEW",
        updatedAtEpochMillis = 123456L
    )
}
