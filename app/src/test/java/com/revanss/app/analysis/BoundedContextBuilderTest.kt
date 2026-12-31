package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedContextBuilderTest {
    @Test
    fun inputUnderBound_isIncludedFully() {
        val packet = BoundedContextBuilder(maxChars = 1000).build(
            BoundedContextBuilder.Input(
                synopsis = "A fantasy RPG.",
                glossaryTerms = listOf("Dragon Sword => Ejderha Kılıcı"),
                resourceHints = listOf("module:items"),
                neighbors = listOf("Previous line")
            )
        )

        assertFalse(packet.truncated)
        assertEquals("A fantasy RPG.", packet.synopsis)
        assertEquals(1, packet.glossaryTerms.size)
        assertEquals(1, packet.resourceHints.size)
        assertEquals(1, packet.neighbors.size)
        assertEquals(
            "A fantasy RPG.".length +
                "Dragon Sword => Ejderha Kılıcı".length +
                "module:items".length +
                "Previous line".length,
            packet.totalChars
        )
    }

    @Test
    fun hardBound_truncatesAndStopsAddingItems() {
        val packet = BoundedContextBuilder(maxChars = 10).build(
            BoundedContextBuilder.Input(
                synopsis = "1234567890",
                glossaryTerms = listOf("term"),
                neighbors = listOf("neighbor")
            )
        )

        assertTrue(packet.truncated)
        assertEquals("1234567890", packet.synopsis)
        assertTrue(packet.glossaryTerms.isEmpty())
        assertTrue(packet.neighbors.isEmpty())
        assertEquals(10, packet.totalChars)
    }

    @Test
    fun sections_havePriorityOrder() {
        val packet = BoundedContextBuilder(maxChars = 9).build(
            BoundedContextBuilder.Input(
                synopsis = "12345",
                glossaryTerms = listOf("abcd"),
                resourceHints = listOf("hint")
            )
        )

        assertEquals("12345", packet.synopsis)
        assertEquals(listOf("abcd"), packet.glossaryTerms)
        assertTrue(packet.resourceHints.isEmpty())
        assertTrue(packet.truncated)
        assertEquals(9, packet.totalChars)
    }

    @Test
    fun blankSynopsis_consumesNoBudget() {
        val packet = BoundedContextBuilder(maxChars = 4).build(
            BoundedContextBuilder.Input(synopsis = "  ", glossaryTerms = listOf("abcd"))
        )

        assertFalse(packet.truncated)
        assertEquals(listOf("abcd"), packet.glossaryTerms)
        assertEquals(4, packet.totalChars)
    }

    @Test
    fun zeroBound_truncatesAnyContent() {
        val packet = BoundedContextBuilder(maxChars = 0).build(
            BoundedContextBuilder.Input(synopsis = "content")
        )

        assertTrue(packet.truncated)
        assertEquals("", packet.synopsis)
        assertEquals(0, packet.totalChars)
    }

    @Test
    fun promptText_containsOnlyNonEmptySections() {
        val packet = BoundedContextBuilder().build(
            BoundedContextBuilder.Input(
                synopsis = "Synopsis text",
                glossaryTerms = listOf("a => b")
            )
        )

        val prompt = packet.toPromptText()

        assertTrue(prompt.contains("[Synopsis]"))
        assertTrue(prompt.contains("Synopsis text"))
        assertTrue(prompt.contains("[Glossary]"))
        assertTrue(prompt.contains("a => b"))
        assertFalse(prompt.contains("[Resource hints]"))
        assertFalse(prompt.contains("[Neighboring strings]"))
    }
}
