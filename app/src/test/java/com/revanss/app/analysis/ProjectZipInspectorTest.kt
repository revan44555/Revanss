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
    fun extractsLocaleBeforeAdditionalResourceQualifiers() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values-en-rUS-night/strings.xml" to "<resources/>",
            "app/src/main/res/values-b+zh+Hans+CN-night/strings.xml" to "<resources/>",
            "app/src/main/res/values-night/strings.xml" to "<resources/>"
        ))

        assertEquals(listOf("en-US", "zh-Hans-CN"), report.localeQualifiers)
    }

    @Test
    fun buildsStableManifestEntriesAcrossLocaleFolders() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="title">Game title</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="title">Oyun başlığı</string></resources>""",
            "app/src/main/java/Screen.kt" to """Text("Start game")"""
        ))

        val resourceItems = report.scanManifest.resources
        assertEquals(2, resourceItems.size)
        assertEquals(resourceItems[0].id, resourceItems[1].id)
        assertEquals(setOf(null, "tr"), resourceItems.map { it.locale }.toSet())
        assertEquals(1, report.scanManifest.sourceStrings.size)
        assertTrue(report.scanManifest.sourceStrings.single().id.startsWith("src-"))
        assertTrue(report.scanManifest.toJson().contains("\"sourceStrings\":["))
    }

    @Test
    fun resolvesCustomModuleProjectDirectory() {
        val report = inspector.inspect(zipOf(
            "settings.gradle" to "include ':app', ':engine'\nproject(':engine').projectDir = file('modules/engine')"
        ))
        assertEquals("modules/engine", report.moduleProjectDirectories[":engine"])
    }

    @Test
    fun keepsPluralQuantityVariantsUnderOneLocaleIndependentResourceId() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/plurals.xml" to
                """<resources><plurals name="gems"><item quantity="one">%d gem</item><item quantity="other">%d gems</item></plurals></resources>""",
            "app/src/main/res/values-tr/plurals.xml" to
                """<resources><plurals name="gems"><item quantity="other">%d mücevher</item></plurals></resources>"""
        ))

        val pluralItems = report.scanManifest.resources.filter { it.name == "gems" }
        assertEquals(3, pluralItems.size)
        assertEquals(1, pluralItems.map { it.id }.distinct().size)
        assertEquals(setOf("one", "other"), pluralItems.mapNotNull { it.quantity }.toSet())
        assertTrue(report.resourceQaFindings.none {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == pluralItems.first().id
        })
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

    @Test
    fun enforcesPerEntryAndTotalUncompressedByteLimits() {
        val perEntryLimited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxEntryBytes = 4)
        )
        val perEntryFailure = runCatching {
            perEntryLimited.inspect(zipOf("large.txt" to "12345"))
        }.exceptionOrNull()
        assertTrue(perEntryFailure is IllegalArgumentException)
        assertTrue(perEntryFailure?.message?.contains("entry exceeds") == true)

        val totalLimited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxTotalBytes = 5)
        )
        val totalFailure = runCatching {
            totalLimited.inspect(zipOf("one.txt" to "123", "two.txt" to "456"))
        }.exceptionOrNull()
        assertTrue(totalFailure is IllegalArgumentException)
        assertTrue(totalFailure?.message?.contains("total uncompressed size") == true)
    }

    @Test
    fun rejectsAbsoluteAndPlatformSpecificEntryPaths() {
        listOf("/outside.txt", "C:/outside.txt", "folder\\outside.txt").forEach { path ->
            val failure = runCatching { inspector.inspect(zipOf(path to "bad")) }.exceptionOrNull()
            assertTrue("Expected unsafe path rejection for $path", failure is IllegalArgumentException)
        }
    }

    @Test
    fun inventoriesAndroidBuildConfigurationFromZip() {
        val report = inspector.inspect(zipOf(
            "gradle/wrapper/gradle-wrapper.properties" to
                "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.9-bin.zip",
            "gradle/libs.versions.toml" to """
                [versions]
                agp = "8.7.3"
                kotlin = "2.0.21"
            """.trimIndent(),
            "app/build.gradle.kts" to """
                android {
                    compileSdk = 35
                    defaultConfig {
                        minSdk = 24
                        targetSdk = 35
                    }
                }
            """.trimIndent()
        ))

        assertEquals("8.9", report.buildConfig.gradleVersion)
        assertEquals("8.7.3", report.buildConfig.androidGradlePluginVersion)
        assertEquals("2.0.21", report.buildConfig.kotlinVersion)
        assertEquals("35", report.buildConfig.compileSdk)
        assertEquals("24", report.buildConfig.minSdk)
        assertEquals("35", report.buildConfig.targetSdk)
    }

    @Test
    fun scansLayoutAndKotlinUiStringsWithoutScanningOtherAssets() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/layout/screen.xml" to """
                <TextView android:text="Play now" android:hint="@string/name" />
            """.trimIndent(),
            "app/src/main/java/com/example/GameScreen.kt" to """
                @Composable fun Screen() {
                    Text("Settings")
                    Button(onClick = {}) { Text(stringResource(R.string.play)) }
                }
            """.trimIndent(),
            "app/src/main/assets/config.json" to """{"label":"Not a UI source"}"""
        ))

        assertEquals(
            listOf("Play now", "Settings"),
            report.hardcodedStringCandidates.map { it.value }
        )
    }

    @Test
    fun classifiesRepeatedHardcodedUiValuesAsDuplicates() {
        val report = inspector.inspect(zipOf(
            "app/src/main/java/One.kt" to """Text("Continue")""",
            "app/src/main/java/Two.kt" to """Text("Continue")"""
        ))

        assertEquals(2, report.hardcodedStringCandidates.size)
        assertTrue(report.hardcodedStringCandidates.all {
            it.classification == HardcodedStringScanner.Classification.DUPLICATE
        })
    }

    @Test
    fun classifiesOnlyRepeatedTranslatableValuesAsDuplicates() {
        val report = inspector.inspect(zipOf(
            "app/src/main/java/One.kt" to """
                Text("Continue")
                Text("https://example.com/help")
                Text("%1${'$'}s")
                Text("OK")
            """.trimIndent(),
            "app/src/main/java/Two.kt" to """
                Text("Continue")
                Text("https://example.com/help")
                Text("%1${'$'}s")
                Text("OK")
            """.trimIndent()
        ))

        val byValue = report.hardcodedStringCandidates.groupBy { it.value }
        assertEquals(2, byValue.getValue("Continue").size)
        assertTrue(byValue.getValue("Continue").all {
            it.classification == HardcodedStringScanner.Classification.DUPLICATE
        })
        assertTrue(byValue.getValue("https://example.com/help").all {
            it.classification == HardcodedStringScanner.Classification.TECHNICAL
        })
        assertTrue(byValue.getValue("%1\$s").all {
            it.classification == HardcodedStringScanner.Classification.PROTECTED
        })
        assertTrue(byValue.getValue("OK").all {
            it.classification == HardcodedStringScanner.Classification.UNCERTAIN
        })
    }

    @Test
    fun enforcesSourceScanByteBudget() {
        val limited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxSourceScanBytes = 8)
        )
        val report = limited.inspect(zipOf(
            "app/src/main/java/Example.kt" to """Text("This text is longer than the scan budget")"""
        ))

        assertTrue(report.hardcodedStringCandidates.isEmpty())
        assertTrue(report.warnings.any { it.contains("source scan byte limit") || it.contains("source file/byte budget") })
    }

    @Test
    fun reportsPlaceholderMarkupAndMissingLocaleResourceIssues() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="coins">You have %1${'$'}d <b>coins</b></string><string name="empty">   </string><string name="only_default">Default only</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="coins">%s <i>jeton</i></string><string name="empty">Dolu</string></resources>"""
        ))

        assertTrue(report.resourceQaFindings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(report.resourceQaFindings.any { it.code == "MARKUP_MISMATCH" })
        val onlyDefaultId = report.scanManifest.resources.single { it.name == "only_default" }.id
        val emptyResourceId = report.scanManifest.resources.first { it.name == "empty" && it.locale == null }.id
        assertTrue(report.resourceQaFindings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == onlyDefaultId
        })
        assertTrue(report.resourceQaFindings.any {
            it.code == "EMPTY_RESOURCE" && it.resourceId == emptyResourceId
        })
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
}s").all {
            it.classification == HardcodedStringScanner.Classification.PROTECTED
        })
        assertTrue(byValue.getValue("OK").all {
            it.classification == HardcodedStringScanner.Classification.UNCERTAIN
        })
    }

    @Test
    fun enforcesSourceScanByteBudget() {
        val limited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxSourceScanBytes = 8)
        )
        val report = limited.inspect(zipOf(
            "app/src/main/java/Example.kt" to """Text("This text is longer than the scan budget")"""
        ))

        assertTrue(report.hardcodedStringCandidates.isEmpty())
        assertTrue(report.warnings.any { it.contains("source scan byte limit") || it.contains("source file/byte budget") })
    }

    @Test
    fun reportsPlaceholderMarkupAndMissingLocaleResourceIssues() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="coins">You have %1${'$'}d <b>coins</b></string><string name="empty">   </string><string name="only_default">Default only</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="coins">%s <i>jeton</i></string><string name="empty">Dolu</string></resources>"""
        ))

        assertTrue(report.resourceQaFindings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(report.resourceQaFindings.any { it.code == "MARKUP_MISMATCH" })
        val onlyDefaultId = report.scanManifest.resources.single { it.name == "only_default" }.id
        val emptyResourceId = report.scanManifest.resources.first { it.name == "empty" && it.locale == null }.id
        assertTrue(report.resourceQaFindings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == onlyDefaultId
        })
        assertTrue(report.resourceQaFindings.any {
            it.code == "EMPTY_RESOURCE" && it.resourceId == emptyResourceId
        })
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
}s")
                Text("OK")
            """.trimIndent(),
            "app/src/main/java/Two.kt" to """
                Text("Continue")
                Text("https://example.com/help")
                Text("%1${'
                Text("OK")
            """.trimIndent()
        ))

        val byValue = report.hardcodedStringCandidates.groupBy { it.value }
        assertEquals(2, byValue.getValue("Continue").size)
        assertTrue(byValue.getValue("Continue").all {
            it.classification == HardcodedStringScanner.Classification.DUPLICATE
        })
        assertTrue(byValue.getValue("https://example.com/help").all {
            it.classification == HardcodedStringScanner.Classification.TECHNICAL
        })
        assertTrue(byValue.getValue("%1\$s").all {
            it.classification == HardcodedStringScanner.Classification.PROTECTED
        })
        assertTrue(byValue.getValue("OK").all {
            it.classification == HardcodedStringScanner.Classification.UNCERTAIN
        })
    }

    @Test
    fun enforcesSourceScanByteBudget() {
        val limited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxSourceScanBytes = 8)
        )
        val report = limited.inspect(zipOf(
            "app/src/main/java/Example.kt" to """Text("This text is longer than the scan budget")"""
        ))

        assertTrue(report.hardcodedStringCandidates.isEmpty())
        assertTrue(report.warnings.any { it.contains("source scan byte limit") || it.contains("source file/byte budget") })
    }

    @Test
    fun reportsPlaceholderMarkupAndMissingLocaleResourceIssues() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="coins">You have %1${'$'}d <b>coins</b></string><string name="empty">   </string><string name="only_default">Default only</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="coins">%s <i>jeton</i></string><string name="empty">Dolu</string></resources>"""
        ))

        assertTrue(report.resourceQaFindings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(report.resourceQaFindings.any { it.code == "MARKUP_MISMATCH" })
        val onlyDefaultId = report.scanManifest.resources.single { it.name == "only_default" }.id
        val emptyResourceId = report.scanManifest.resources.first { it.name == "empty" && it.locale == null }.id
        assertTrue(report.resourceQaFindings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == onlyDefaultId
        })
        assertTrue(report.resourceQaFindings.any {
            it.code == "EMPTY_RESOURCE" && it.resourceId == emptyResourceId
        })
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
}s").all {
            it.classification == HardcodedStringScanner.Classification.PROTECTED
        })
        assertTrue(byValue.getValue("OK").all {
            it.classification == HardcodedStringScanner.Classification.UNCERTAIN
        })
    }

    @Test
    fun enforcesSourceScanByteBudget() {
        val limited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxSourceScanBytes = 8)
        )
        val report = limited.inspect(zipOf(
            "app/src/main/java/Example.kt" to """Text("This text is longer than the scan budget")"""
        ))

        assertTrue(report.hardcodedStringCandidates.isEmpty())
        assertTrue(report.warnings.any { it.contains("source scan byte limit") || it.contains("source file/byte budget") })
    }

    @Test
    fun reportsPlaceholderMarkupAndMissingLocaleResourceIssues() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="coins">You have %1${'$'}d <b>coins</b></string><string name="empty">   </string><string name="only_default">Default only</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="coins">%s <i>jeton</i></string><string name="empty">Dolu</string></resources>"""
        ))

        assertTrue(report.resourceQaFindings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(report.resourceQaFindings.any { it.code == "MARKUP_MISMATCH" })
        val onlyDefaultId = report.scanManifest.resources.single { it.name == "only_default" }.id
        val emptyResourceId = report.scanManifest.resources.first { it.name == "empty" && it.locale == null }.id
        assertTrue(report.resourceQaFindings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == onlyDefaultId
        })
        assertTrue(report.resourceQaFindings.any {
            it.code == "EMPTY_RESOURCE" && it.resourceId == emptyResourceId
        })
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
}s")
                Text("OK")
            """.trimIndent()
        ))

        val byValue = report.hardcodedStringCandidates.groupBy { it.value }
        assertEquals(2, byValue.getValue("Continue").size)
        assertTrue(byValue.getValue("Continue").all {
            it.classification == HardcodedStringScanner.Classification.DUPLICATE
        })
        assertTrue(byValue.getValue("https://example.com/help").all {
            it.classification == HardcodedStringScanner.Classification.TECHNICAL
        })
        assertTrue(byValue.getValue("%1\$s").all {
            it.classification == HardcodedStringScanner.Classification.PROTECTED
        })
        assertTrue(byValue.getValue("OK").all {
            it.classification == HardcodedStringScanner.Classification.UNCERTAIN
        })
    }

    @Test
    fun enforcesSourceScanByteBudget() {
        val limited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxSourceScanBytes = 8)
        )
        val report = limited.inspect(zipOf(
            "app/src/main/java/Example.kt" to """Text("This text is longer than the scan budget")"""
        ))

        assertTrue(report.hardcodedStringCandidates.isEmpty())
        assertTrue(report.warnings.any { it.contains("source scan byte limit") || it.contains("source file/byte budget") })
    }

    @Test
    fun reportsPlaceholderMarkupAndMissingLocaleResourceIssues() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="coins">You have %1${'$'}d <b>coins</b></string><string name="empty">   </string><string name="only_default">Default only</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="coins">%s <i>jeton</i></string><string name="empty">Dolu</string></resources>"""
        ))

        assertTrue(report.resourceQaFindings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(report.resourceQaFindings.any { it.code == "MARKUP_MISMATCH" })
        val onlyDefaultId = report.scanManifest.resources.single { it.name == "only_default" }.id
        val emptyResourceId = report.scanManifest.resources.first { it.name == "empty" && it.locale == null }.id
        assertTrue(report.resourceQaFindings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == onlyDefaultId
        })
        assertTrue(report.resourceQaFindings.any {
            it.code == "EMPTY_RESOURCE" && it.resourceId == emptyResourceId
        })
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
}s").all {
            it.classification == HardcodedStringScanner.Classification.PROTECTED
        })
        assertTrue(byValue.getValue("OK").all {
            it.classification == HardcodedStringScanner.Classification.UNCERTAIN
        })
    }

    @Test
    fun enforcesSourceScanByteBudget() {
        val limited = ProjectZipInspector(
            ProjectZipInspector.Limits(maxSourceScanBytes = 8)
        )
        val report = limited.inspect(zipOf(
            "app/src/main/java/Example.kt" to """Text("This text is longer than the scan budget")"""
        ))

        assertTrue(report.hardcodedStringCandidates.isEmpty())
        assertTrue(report.warnings.any { it.contains("source scan byte limit") || it.contains("source file/byte budget") })
    }

    @Test
    fun reportsPlaceholderMarkupAndMissingLocaleResourceIssues() {
        val report = inspector.inspect(zipOf(
            "app/src/main/res/values/strings.xml" to
                """<resources><string name="coins">You have %1${'$'}d <b>coins</b></string><string name="empty">   </string><string name="only_default">Default only</string></resources>""",
            "app/src/main/res/values-tr/strings.xml" to
                """<resources><string name="coins">%s <i>jeton</i></string><string name="empty">Dolu</string></resources>"""
        ))

        assertTrue(report.resourceQaFindings.any { it.code == "PLACEHOLDER_MISMATCH" })
        assertTrue(report.resourceQaFindings.any { it.code == "MARKUP_MISMATCH" })
        val onlyDefaultId = report.scanManifest.resources.single { it.name == "only_default" }.id
        val emptyResourceId = report.scanManifest.resources.first { it.name == "empty" && it.locale == null }.id
        assertTrue(report.resourceQaFindings.any {
            it.code == "MISSING_LOCALE_RESOURCE" && it.resourceId == onlyDefaultId
        })
        assertTrue(report.resourceQaFindings.any {
            it.code == "EMPTY_RESOURCE" && it.resourceId == emptyResourceId
        })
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
