package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlossaryEngineTest {
    private val engine = GlossaryEngine()

    @Test
    fun reportsMissingApprovedTermsAndForbiddenVariants() {
        val entry = entry(
            sourceTerm = "Soul Shard",
            targetTerm = "Ruh Parçası",
            forbiddenVariants = listOf("Ruh Taşı")
        )
        val findings = engine.analyze(
            sourceText = "Collect the Soul Shard.",
            translatedText = "Ruh Taşı topla.",
            entries = listOf(entry),
            sourceLocale = "en",
            targetLocale = "tr"
        )

        assertTrue(findings.any { it.code == "MISSING_APPROVED_TERM" })
        assertTrue(findings.any { it.code == "FORBIDDEN_VARIANT" })
    }

    @Test
    fun respectsWholeWordAndPhraseBoundaries() {
        val entry = entry(sourceTerm = "soul", targetTerm = "ruh")
        val noMatch = engine.analyze(
            "Soulstone is rare.", "Ruh taşı nadirdir.", listOf(entry), "en", "tr"
        )
        val match = engine.analyze(
            "Find a soul!", "Bir taş bul!", listOf(entry), "en", "tr"
        )

        assertTrue(noMatch.isEmpty())
        assertEquals("MISSING_APPROVED_TERM", match.single().code)
    }

    @Test
    fun reportsMissingApprovedTermWhenSourceTermOccurs() {
        val findings = engine.analyze(
            "Open the inventory.", "Envanteri aç.", listOf(entry(sourceTerm = "inventory", targetTerm = "çanta")),
            "en", "tr"
        )
        assertEquals("MISSING_APPROVED_TERM", findings.single().code)
    }

    @Test
    fun preservesTermsMarkedAsIs() {
        val entry = entry(
            sourceTerm = "XP",
            targetTerm = "XP",
            preserveAsIs = true,
            caseSensitive = true
        )
        val findings = engine.analyze("Gain XP.", "Deneyim kazan.", listOf(entry), "en", "tr")
        assertEquals("PRESERVE_AS_IS_VIOLATION", findings.single().code)
    }

    @Test
    fun honorsCaseSensitivity() {
        val entry = entry(sourceTerm = "XP", targetTerm = "TP", caseSensitive = true)
        val findings = engine.analyze("Gain xp.", "TP kazan.", listOf(entry), "en", "tr")
        assertTrue(findings.isEmpty())
    }

    @Test
    fun draftsAreNotEnforcedUnlessExplicitlyIncluded() {
        val draft = entry(sourceTerm = "Mana", targetTerm = "Mana", status = GlossaryEngine.Status.DRAFT)
        val normal = engine.analyze("Restore Mana.", "Manayı yenile.", listOf(draft), "en", "tr")
        val preview = engine.analyze(
            "Restore Mana.", "Manayı yenile.", listOf(draft), "en", "tr", includeDrafts = true
        )

        assertTrue(normal.isEmpty())
        assertEquals("UNAPPROVED_TERM", preview.single().code)
        assertEquals(GlossaryEngine.Severity.INFO, preview.single().severity)
    }

    @Test
    fun canonicalizesBcp47LocaleSpellingsInValidationAndAnalysis() {
        val sameLocale = engine.validate(listOf(
            entry(sourceTerm = "Sword", targetTerm = "Kılıç").copy(
                sourceLocale = "en_US",
                targetLocale = "en-US"
            )
        ))
        assertTrue(sameLocale.any { it.code == "GLOSSARY_IDENTICAL_LOCALES" })

        val localeAliasConflict = engine.validate(listOf(
            entry(id = "potion-a", sourceTerm = "Potion", targetTerm = "İksir").copy(
                sourceLocale = "en_US", targetLocale = "tr_TR"
            ),
            entry(id = "potion-b", sourceTerm = "Potion", targetTerm = "İlaç").copy(
                sourceLocale = "en-US", targetLocale = "tr-TR"
            )
        ))
        assertTrue(localeAliasConflict.any { it.code == "GLOSSARY_CONFLICT" })

        val approved = entry(sourceTerm = "Sword", targetTerm = "Kılıç").copy(
            sourceLocale = "en_US",
            targetLocale = "tr_TR"
        )
        val findings = engine.analyze(
            sourceText = "Equip the Sword",
            translatedText = "Kılıç kuşan",
            entries = listOf(approved),
            sourceLocale = "en_US",
            targetLocale = "tr_TR"
        )
        assertTrue(findings.isEmpty())
    }

    @Test
    fun validatesConflictingApprovedTargetsAndDuplicateIds() {
        val findings = engine.validate(listOf(
            entry(id = "same", sourceTerm = "Potion", targetTerm = "İksir"),
            entry(id = "same", sourceTerm = "Potion", targetTerm = "İlaç")
        ))

        assertTrue(findings.any { it.code == "GLOSSARY_DUPLICATE_ID" })
        assertTrue(findings.any { it.code == "GLOSSARY_CONFLICT" })
    }

    @Test
    fun validatesMissingTargetAndAllowsPreservedTermsWithoutTargetTranslation() {
        val findings = engine.validate(listOf(
            entry(sourceTerm = "Sword", targetTerm = ""),
            entry(sourceTerm = "Guild", targetTerm = "", preserveAsIs = true)
        ))

        assertEquals(1, findings.count { it.code == "GLOSSARY_MISSING_TARGET_TERM" })
    }

    @Test
    fun matchesCanonicalUnicodeFormsAndTurkishCharacters() {
        val entry = entry(sourceTerm = "café", targetTerm = "kafe")
        val findings = engine.analyze(
            "Visit the cafe\u0301.", "Bir kafe ziyaret et.", listOf(entry), "en", "tr"
        )
        assertTrue(findings.isEmpty())
    }

    private fun entry(
        id: String = "term-1",
        sourceTerm: String,
        targetTerm: String,
        forbiddenVariants: List<String> = emptyList(),
        preserveAsIs: Boolean = false,
        caseSensitive: Boolean = false,
        status: GlossaryEngine.Status = GlossaryEngine.Status.APPROVED
    ) = GlossaryEngine.Entry(
        id = id,
        sourceLocale = "en",
        targetLocale = "tr",
        sourceTerm = sourceTerm,
        targetTerm = targetTerm,
        forbiddenVariants = forbiddenVariants,
        preserveAsIs = preserveAsIs,
        caseSensitive = caseSensitive,
        status = status
    )
}
