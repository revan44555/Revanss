package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class Xliff2CodecTest {
    @Test fun importsPlainTextAndResourceName() {
        val xml = """<xliff xmlns="urn:oasis:names:tc:xliff:document:2.0" version="2.0" srcLang="en" trgLang="tr"><file id="f"><unit id="u" name="menu_title"><segment><source>Settings</source><target>Ayarlar</target></segment></unit></file></xliff>"""
        val result = Xliff2Codec.import(xml, "en", "tr")
        assertEquals(1, result.segments.size)
        assertEquals("Settings", result.segments.single().sourceText)
        assertEquals("menu_title", result.segments.single().resourceId)
        assertEquals(TranslationMemoryEngine.Status.DRAFT, result.segments.single().status)
    }

    @Test fun traversesGroupsMultipleSegmentsAndTranslateNo() {
        val xml = """<xliff xmlns="urn:oasis:names:tc:xliff:document:2.0" version="2.0" srcLang="en" trgLang="tr"><file id="f"><group id="g" name="settings"><unit id="u"><segment><source>Open</source><target>Aç</target></segment><segment><source>Close</source><target>Kapat</target></segment></unit><group id="locked" translate="no"><unit id="u2"><segment><source>Hidden</source><target>Gizli</target></segment></unit></group></group></file></xliff>"""
        val result = Xliff2Codec.import(xml, "en", "tr")
        assertEquals(2, result.segments.size)
        assertEquals("settings", result.segments.first().contextKey)
        assertEquals(1, result.skippedUnits)
        assertTrue(result.warnings.single().contains("translate=no"))
    }

    @Test fun skipsInlineCodesInsteadOfFlattening() {
        val xml = """<xliff xmlns="urn:oasis:names:tc:xliff:document:2.0" version="2.0" srcLang="en" trgLang="tr"><file id="f"><unit id="u1"><segment><source>Tap <ph id="p"/></source><target>Bas</target></segment></unit><unit id="u2"><segment><source>Play</source><target>Oyna</target></segment></unit></file></xliff>"""
        val result = Xliff2Codec.import(xml, "en", "tr")
        assertEquals(1, result.segments.size)
        assertEquals("Play", result.segments.single().sourceText)
        assertEquals(1, result.skippedUnits)
    }

    @Test fun rejectsWrongLocaleVersionAndDoctype() {
        val xml = """<xliff xmlns="urn:oasis:names:tc:xliff:document:2.0" version="2.0" srcLang="en" trgLang="tr"><file id="f"/></xliff>"""
        try { Xliff2Codec.import(xml, "en", "de"); fail("locale mismatch") }
        catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("locale")) }
        try { Xliff2Codec.import(xml.replace("version=\"2.0\"", "version=\"2.2\""), "en", "tr"); fail("version mismatch") }
        catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("2.0")) }
        try { Xliff2Codec.import("""<!DOCTYPE xliff [<!ENTITY x SYSTEM "file:///etc/passwd">]>$xml""", "en", "tr"); fail("DOCTYPE") }
        catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("DOCTYPE")) }
    }

    @Test fun exportsApprovedOnlyAndEscapesXml() {
        val draft = sample(TranslationMemoryEngine.Status.DRAFT)
        val approved = sample(TranslationMemoryEngine.Status.APPROVED).copy(sourceText = "A & <button>", targetText = "A & <control>")
        val xml = Xliff2Codec.export(listOf(draft, approved), "en", "tr", "2.1")
        assertTrue(xml.contains("version=\"2.1\""))
        assertTrue(xml.contains("&amp;"))
        assertTrue(xml.contains("&lt;button&gt;"))
        val restored = Xliff2Codec.import(xml, "en", "tr").segments.single()
        assertEquals(approved.sourceText, restored.sourceText)
        assertEquals(approved.targetText, restored.targetText)
    }

    private fun sample(status: TranslationMemoryEngine.Status) = TranslationMemoryEngine.Segment(
        id = "seg-9", sourceLocale = "en", targetLocale = "tr", sourceText = "Open", targetText = "Aç",
        resourceId = "settings_open", status = status, provenance = "HUMAN", updatedAtEpochMillis = 0L
    )
}
