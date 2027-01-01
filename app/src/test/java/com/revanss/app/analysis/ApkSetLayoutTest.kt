package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkSetLayoutTest {
    @Test
    fun singleApkIsTreatedAsBaseWithoutSplits() {
        val layout = ApkSetLayout.classify(listOf("game.apk"))
        assertTrue(layout.hasBase)
        assertTrue(layout.languageSplits.isEmpty())
        assertTrue(layout.warnings.isEmpty())
    }

    @Test
    fun apkSetSeparatesLanguageSplitsFromDensityAndAbiSplits() {
        val layout = ApkSetLayout.classify(
            listOf("base.apk", "split_config.tr.apk", "split_config.pt_BR.apk", "split_config.xxhdpi.apk", "split_config.arm64_v8a.apk")
        )
        assertTrue(layout.hasBase)
        assertEquals(listOf("tr", "pt_BR"), layout.languageSplits)
        assertEquals(listOf("xxhdpi", "arm64_v8a"), layout.otherSplits)
        assertTrue(ApkSetLayout.hasLanguage(layout, "tr"))
        assertFalse(ApkSetLayout.hasLanguage(layout, "de"))
    }

    @Test
    fun missingBaseApkIsReported() {
        val layout = ApkSetLayout.classify(listOf("split_config.tr.apk"))
        assertFalse(layout.hasBase)
        assertTrue(layout.warnings.any { it.contains("base.apk") })
    }

    @Test
    fun directoryPrefixesAreIgnoredWhenClassifying() {
        val layout = ApkSetLayout.classify(listOf("set/base.apk", "set/split_config.tr.apk"))
        assertTrue(layout.hasBase)
        assertEquals(listOf("tr"), layout.languageSplits)
    }

    @Test
    fun nonApkEntriesAreIgnored() {
        val layout = ApkSetLayout.classify(listOf("base.apk", "META-INF/MANIFEST.MF", "toc.pb"))
        assertTrue(layout.languageSplits.isEmpty())
        assertTrue(layout.otherSplits.isEmpty())
    }
}
