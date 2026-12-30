package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidBuildConfigParserTest {
    private val parser = AndroidBuildConfigParser()

    @Test
    fun detectsWrapperCatalogAndAndroidSdkVersions() {
        val result = parser.parse(
            mapOf(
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
            )
        )

        assertEquals("8.9", result.gradleVersion)
        assertEquals("8.7.3", result.androidGradlePluginVersion)
        assertEquals("2.0.21", result.kotlinVersion)
        assertEquals("35", result.compileSdk)
        assertEquals("24", result.minSdk)
        assertEquals("35", result.targetSdk)
    }

    @Test
    fun returnsUnknownForDynamicOrMissingValues() {
        val result = parser.parse(
            mapOf("app/build.gradle" to "android { compileSdk = libs.versions.compileSdk.get().toInt() }")
        )

        assertEquals(null, result.gradleVersion)
        assertEquals(null, result.androidGradlePluginVersion)
        assertEquals(null, result.kotlinVersion)
        assertEquals(null, result.compileSdk)
        assertEquals(null, result.minSdk)
        assertEquals(null, result.targetSdk)
    }
}
