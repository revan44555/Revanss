package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleConfigGeneratorTest {
    @Test
    fun generatesSortedCanonicalLocales() {
        val xml = LocaleConfigGenerator.generate(listOf("tr", "en_US", "en"))
        val en = xml.indexOf("android:name=\"en\"")
        val enUs = xml.indexOf("android:name=\"en-US\"")
        val tr = xml.indexOf("android:name=\"tr\"")
        assertTrue(en >= 0 && enUs > en && tr > enUs)
        assertTrue(xml.contains("<locale-config"))
    }

    @Test
    fun dropsUndefinedAndBlankLocales() {
        val xml = LocaleConfigGenerator.generate(listOf("und", "", "tr"))
        assertTrue(xml.contains("android:name=\"tr\""))
        assertEquals(1, Regex("<locale ").findAll(xml).count())
    }

    @Test
    fun deduplicatesEquivalentTags() {
        val xml = LocaleConfigGenerator.generate(listOf("tr", "tr", "TR"))
        assertEquals(1, Regex("<locale ").findAll(xml).count())
    }

    @Test
    fun emptyInputProducesEmptyConfig() {
        val xml = LocaleConfigGenerator.generate(emptyList())
        assertTrue(Regex("<locale-config[^>]*/>").containsMatchIn(xml))
        assertEquals(0, Regex("<locale ").findAll(xml).count())
    }

    @Test
    fun namespaceIsDeclaredOnRootSoTheFileParses() {
        val xml = LocaleConfigGenerator.generate(listOf("en", "tr"))
        assertTrue(xml.contains("xmlns:android=\"http://schemas.android.com/apk/res/android\""))
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val doc = factory.newDocumentBuilder().parse(org.xml.sax.InputSource(java.io.StringReader(xml)))
        val ns = "http://schemas.android.com/apk/res/android"
        val locales = doc.getElementsByTagName("locale")
        assertEquals(2, locales.length)
        assertEquals("en", (locales.item(0) as org.w3c.dom.Element).getAttributeNS(ns, "name"))
        assertEquals("tr", (locales.item(1) as org.w3c.dom.Element).getAttributeNS(ns, "name"))
    }
}
