package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GradleSettingsParserTest {
    private val parser = GradleSettingsParser()

    @Test
    fun parsesKotlinDslIncludesAndNestedModules() {
        val result = parser.parse("""
            rootProject.name = "sample"
            include(":app", ":feature:profile")
        """.trimIndent())

        assertEquals(listOf(":", ":app", ":feature:profile"), result.modules)
    }

    @Test
    fun parsesGroovyDslIncludes() {
        val result = parser.parse("""
            rootProject.name = 'sample'
            include ':app', ':shared'
        """.trimIndent())

        assertEquals(listOf(":", ":app", ":shared"), result.modules)
    }

    @Test
    fun mapsCustomProjectDirectoriesAndIgnoresComments() {
        val result = parser.parse("""
            include(":app", ":engine")
            // project(":fake").projectDir = file("fake")
            project(":engine").projectDir = file("modules/game-engine")
        """.trimIndent())

        assertTrue(result.modules.contains(":engine"))
        assertEquals("modules/game-engine", result.projectDirectories[":engine"])
        assertTrue(!result.modules.contains(":fake"))
    }

    @Test
    fun ignoresUnsafeOrMalformedProjectDirectory() {
        val result = parser.parse("""
            include(":app")
            project(":app").projectDir = file("../outside")
        """.trimIndent())

        assertTrue(result.projectDirectories.isEmpty())
    }

    @Test
    fun ignoresFakeDirectivesInsideOrdinaryQuotedStrings() {
        val source = """
            val note = "include(\":fake\")"
            val mapping = "project(\":fakeDir\").projectDir = file(\"fake\")"
            val groovyNote = 'include(":alsoFake")'
            include(":app")
        """.trimIndent()

        val result = parser.parse(source)

        assertEquals(listOf(":", ":app"), result.modules)
        assertTrue(result.projectDirectories.isEmpty())
    }

    @Test
    fun rejectsAbsoluteWindowsAndParentProjectDirectories() {
        val result = parser.parse("""
            include(":app", ":windows", ":parent")
            project(":app").projectDir = file("/external/path")
            project(":windows").projectDir = file("C:/external/path")
            project(":parent").projectDir = file("../outside")
        """.trimIndent())

        assertTrue(result.projectDirectories.isEmpty())
    }

    @Test
    fun ignoresDirectivesInsideGroovySlashyStringsAndKeepsFollowingIncludes() {
        val result = parser.parse("""
            def pattern = /'include(":fake")'/
            def commentMarkers = /\\/\\/ include(":alsoFake")/
            include ":app"
        """.trimIndent())

        assertEquals(listOf(":", ":app"), result.modules)
    }

    @Test
    fun precomputesQuotedStringMaskForManyDirectiveLikeStrings() {
        val fakeDeclarations = (1..2_000).joinToString("\n") {
            "def note$it = \"include(\\\":fake$it\\\")\""
        }
        val result = parser.parse(fakeDeclarations + "\ninclude(\":app\")")

        assertEquals(listOf(":", ":app"), result.modules)
    }

    @Test
    fun preservesCommentMarkersInsideStringsAndRejectsInvalidModulePaths() {
        val result = parser.parse(
            """rootProject.name = "sample /* not a comment */"
                |include(":app", ":bad/module", ":also\\bad")
                |/* include(":commented") */
            """.trimMargin()
        )

        assertEquals(listOf(":", ":app"), result.modules)
    }

    @Test
    fun ignoresFakeDirectivesInsideTripleQuotedStrings() {
        val source = listOf(
            "rootProject.name = \"\"\"sample",
            "// this is part of the string",
            "/* this is also part of the string */",
            "include(\":fake\")",
            "project(\":fake\").projectDir = file(\"fake\")",
            "\"\"\"",
            "include(\":app\") // actual comment"
        ).joinToString("\n")

        val result = parser.parse(source)
        assertEquals(listOf(":", ":app"), result.modules)
    }
}
