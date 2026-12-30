package com.revanss.app.analysis

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectZipInspectorTest {
    private val inspector = ProjectZipInspector()

    @Test
    fun inventoriesGradleAndroidResourcesAndLocales() {
        val report = inspector.inspect(zipOf(
            "settings.gradle.kts" to "include(\":app\", \":feature:profile\")",
            "app/src/main/AndroidManifest.xml" to "<manifest/>",
            "app/src/main/res/values/strings.xml" to "<resources/>",
            "app/src/main/res/values-tr/strings.xml" to "<resources><string name=\"hello\">Merhaba</string></resources>"
        ))
        assertEquals(listOf(""), report.gradleRoots)
        assertTrue(report.manifests.contains("app/src/main/AndroidManifest.xml"))
        assertTrue(report.localeQualifiers.contains("tr"))
        assertEquals(2, report.stringsXmlFiles.size)
        assertEquals(listOf(":", ":app", ":feature:profile"), report.modules)
        assertEquals("app", report.moduleProjectDirectories[":app"])
        assertEquals("feature/profile", report.moduleProjectDirectories[":feature:profile"])
        assertEquals(1, report.resourceEntries.size)
        assertEquals("Merhaba", report.resourceEntries.single().value)
    }

    @Test
    fun resolvesCustomModuleProjectDirectory() {
        val report = inspector.inspect(zipOf(
            "settings.gradle" to "include ':app', ':engine'\nproject(':engine').projectDir = file('modules/engine')"
        ))
        assertEquals("modules/engine", report.moduleProjectDirectories[":engine"])
    }

    @Test
    fun rejectsPathTraversal() {
        val failure = runCatching { inspector.inspect(zipOf("../outside.txt" to "bad")) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("Unsafe ZIP entry path") == true)
    }

    @Test
    fun enforcesEntryCountLimit() {
        val limited = ProjectZipInspector(ProjectZipInspector.Limits(maxEntries = 1))
        val failure = runCatching { limited.inspect(zipOf("one.txt" to "1", "two.txt" to "2")) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("entry limit") == true)
    }

    private fun zipOf(vararg files: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
