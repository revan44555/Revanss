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
    fun detectsPluginVersionsInGroovyAndKotlinDsl() {
        val result = parser.parse(
            mapOf(
                "build.gradle.kts" to """
                    plugins {
                        id("com.android.application") version "8.8.1" apply false
                        id("org.jetbrains.kotlin.android") version "2.1.0" apply false
                    }
                """.trimIndent(),
                "legacy.gradle" to """
                    buildscript {
                        dependencies {
                            classpath "com.android.tools.build:gradle:8.8.1"
                        }
                    }
                """.trimIndent()
            )
        )

        assertEquals("8.8.1", result.androidGradlePluginVersion)
        assertEquals("2.1.0", result.kotlinVersion)
    }

    @Test
    fun detectsGroovyPluginDslVersions() {
        val result = parser.parse(
            mapOf(
                "app/build.gradle" to """
                    plugins {
                        id 'com.android.application' version '8.6.0'
                        id 'org.jetbrains.kotlin.android' version '2.0.20'
                    }
                """.trimIndent()
            )
        )

        assertEquals("8.6.0", result.androidGradlePluginVersion)
        assertEquals("2.0.20", result.kotlinVersion)
    }


    @Test
    fun ignoresPluginAndSdkValuesInsideCommentsAndTripleQuotedLiterals() {
        val source = listOf(
            "// id(\"com.android.application\") version \"9.9.9\"",
            "/* id(\"org.jetbrains.kotlin.android\") version \"9.9.9\" */",
            "val sample = \"\"\"",
            "id(\"com.android.application\") version \"9.9.9\"",
            "compileSdk = 99",
            "\"\"\"",
            "id(\"com.android.application\") version \"8.5.2\"",
            "android { compileSdk = 34 }"
        ).joinToString("\n")
        val result = parser.parse(mapOf("app/build.gradle.kts" to source))

        assertEquals("8.5.2", result.androidGradlePluginVersion)
        assertEquals(null, result.kotlinVersion)
        assertEquals("34", result.compileSdk)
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
