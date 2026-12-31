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
        assertTrue(xml.contains("<locale-config>"))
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
        assertTrue(xml.contains("<locale-config/>"))
        assertEquals(0, Regex("<locale ").findAll(xml).count())
    }
}
