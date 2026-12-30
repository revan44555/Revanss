package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HardcodedStringScannerTest {
    private val scanner = HardcodedStringScanner()

    @Test
    fun findsLiteralAndroidUiAttributesAndSkipsResourceReferences() {
        val source = """
            <TextView
                android:text="Start game"
                android:hint="@string/player_name"
                android:contentDescription="Open inventory"
                tools:text="Preview only" />
        """.trimIndent()

        val candidates = scanner.scan("app/src/main/res/layout/main.xml", source)

        assertEquals(listOf("Start game", "Open inventory"), candidates.map { it.value })
        assertTrue(candidates.all { it.confidence == HardcodedStringScanner.Confidence.HIGH })
        assertEquals(listOf(2, 4), candidates.map { it.line })
    }

    @Test
    fun findsPositionalAndNamedComposeTextArguments() {
        val source = """
            Text("Play")
            Text(text = "Settings")
            BasicText(text = "Inventory")
            Text(modifier = Modifier.fillMaxWidth(), text = "Settings with modifier")
            BasicText(style = TextStyle(fontSize = 16.sp), text = "Inventory with style")
            Text(text = stringResource(R.string.title))
        """.trimIndent()

        val candidates = scanner.scan("app/src/main/java/GameScreen.kt", source)

        assertEquals(
            listOf("Play", "Settings", "Inventory", "Settings with modifier", "Inventory with style"),
            candidates.map { it.value }
        )
        assertTrue(candidates.all { it.attribute == "Compose Text" })
    }

    @Test
    fun detectsPositionalComposeTextArgumentAcrossMultipleLines() {
        val source = """
            Text(
                "Multiline positional"
            )
        """.trimIndent()

        val candidates = scanner.scan("src/main/java/Screen.kt", source)

        assertEquals(listOf("Multiline positional"), candidates.map { it.value })
        assertEquals(2, candidates.single().line)
    }

    @Test
    fun detectsNamedComposeTextArgumentAcrossMultipleLines() {
        val source = """
            Text(
                modifier = Modifier.padding(8.dp),
                text = "Multiline settings"
            )
        """.trimIndent()

        val candidates = scanner.scan("src/main/java/Screen.kt", source)

        assertEquals(listOf("Multiline settings"), candidates.map { it.value })
        assertEquals(3, candidates.single().line)
    }

    @Test
    fun preservesSourceOrderAcrossNamedAndPositionalComposeCalls() {
        val source = """
            Text(text = "Named first")
            Text("Positional second")
        """.trimIndent()

        val candidates = scanner.scan("src/main/java/Screen.kt", source)

        assertEquals(listOf("Named first", "Positional second"), candidates.map { it.value })
    }

    @Test
    fun findsComposeAndViewTextLiteralsButSkipsTechnicalValues() {
        val source = """
            Text("Welcome")
            button.setText("Continue")
            input.setHint("Player name")
            image.contentDescription = "Character portrait"
            label.text = "Profile"
            Text("100%")
            Text(stringResource(R.string.title))
        """.trimIndent()

        val candidates = scanner.scan("app/src/main/java/GameScreen.kt", source)

        assertEquals(
            listOf("Welcome", "Continue", "Player name", "Character portrait", "Profile"),
            candidates.map { it.value }
        )
        assertEquals(5, candidates.size)
    }

    @Test
    fun classifiesTranslatableProtectedTechnicalAndUncertainValues() {
        val source = """
            Text("Start game")
            Text("%1${'$'}s")
            Text("https://example.com/help")
            Text("OK")
        """.trimIndent()

        val candidates = scanner.scan("src/main/java/Screen.kt", source)

        assertEquals(
            listOf(
                HardcodedStringScanner.Classification.TRANSLATABLE,
                HardcodedStringScanner.Classification.PROTECTED,
                HardcodedStringScanner.Classification.TECHNICAL,
                HardcodedStringScanner.Classification.UNCERTAIN
            ),
            candidates.map { it.classification }
        )
    }

    @Test
    fun extractsMixedFormattingAndInterpolationTokensWithoutMarkingWholeStringProtected() {
        val source = """
            Text("Hello %1${'$'}s, you have %2${'$'}d coins")
            Text("Welcome, ${'$'}{player.name}")
            Text("You have {count} new messages")
        """.trimIndent()

        val candidates = scanner.scan("src/main/java/Screen.kt", source)

        assertEquals(
            listOf(
                listOf("%1${'$'}s", "%2${'$'}d"),
                listOf("${'$'}{player.name}"),
                listOf("{count}")
            ),
            candidates.map { it.protectedTokens }
        )
        assertTrue(candidates.all {
            it.classification == HardcodedStringScanner.Classification.TRANSLATABLE
        })
    }

    @Test
    fun ignoresFullLineXmlAndCodeComments() {
        val xml = """
            <!--
            <TextView android:text="Commented XML" />
            -->
            <TextView android:text="Visible XML" />
        """.trimIndent()
        val code = """
            // Text("Commented Kotlin")
            /*
            Text("Commented block")
            */
            Text("Visible Kotlin")
        """.trimIndent()

        assertEquals(
            listOf("Visible XML"),
            scanner.scan("res/layout/screen.xml", xml).map { it.value }
        )
        assertEquals(
            listOf("Visible Kotlin"),
            scanner.scan("src/main/java/Screen.kt", code).map { it.value }
        )
    }

    @Test
    fun ignoresUnsupportedFileTypes() {
        assertTrue(scanner.scan("assets/data.json", """{"text":"Hello"}""").isEmpty())
    }
}
