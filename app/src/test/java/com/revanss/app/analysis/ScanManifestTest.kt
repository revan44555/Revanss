package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanManifestTest {
    @Test
    fun resourceIdsAreDeterministicForLogicalKeys() {
        val first = ScanManifest.resourceId("app/res/values/STRING/title/")
        val second = ScanManifest.resourceId("app/res/values/STRING/title/")
        val differentQuantity = ScanManifest.resourceId("app/res/values/PLURAL/coins/other")

        assertEquals(first, second)
        assertTrue(first.startsWith("res-"))
        assertTrue(first != differentQuantity)
    }

    @Test
    fun sourceStringIdsIncludeLocationAndSink() {
        val first = ScanManifest.sourceStringId("app/src/main/java/Screen.kt", 4, "Compose Text", "Play")
        val same = ScanManifest.sourceStringId("app/src/main/java/Screen.kt", 4, "Compose Text", "Play")
        val otherLine = ScanManifest.sourceStringId("app/src/main/java/Screen.kt", 5, "Compose Text", "Play")

        assertEquals(first, same)
        assertTrue(first != otherLine)
    }

    @Test
    fun serializesJsonStringsAndNullableFieldsSafely() {
        val manifest = ScanManifest(
            resources = listOf(
                ScanManifest.ResourceItem(
                    id = "res-abc",
                    path = "app/src/main/res/values/strings.xml",
                    locale = null,
                    name = "quote",
                    kind = "STRING",
                    value = "Say \"hello\"\\nagain",
                    translatable = true,
                    formatted = null,
                    quantity = null,
                    hasMarkup = false,
                    markupTags = listOf("b", "i")
                )
            ),
            sourceStrings = listOf(
                ScanManifest.SourceStringItem(
                    id = "src-example",
                    path = "app/src/main/java/Screen.kt",
                    line = 8,
                    attribute = "Compose Text",
                    value = "Hello %1${'$'}s",
                    confidence = "HIGH",
                    classification = "TRANSLATABLE",
                    reason = "String literal passed to a common UI text sink",
                    protectedTokens = listOf("%1${'$'}s")
                )
            )
        )

        val json = manifest.toJson()

        assertTrue(json.startsWith("{\"schemaVersion\":1,"))
        assertTrue(json.contains("\"locale\":null"))
        assertTrue(json.contains("\"formatted\":null"))
        assertTrue(json.contains("\"markupTags\":[\"b\",\"i\"]"))
        assertTrue(json.contains("Say \\\"hello\\\"\\\\nagain"))
        assertTrue(json.contains("protectedTokens") && json.contains("%1" + '$' + "s"))
    }
}
