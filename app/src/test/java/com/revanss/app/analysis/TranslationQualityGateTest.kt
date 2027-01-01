package com.revanss.app.analysis

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationQualityGateTest {
    private fun reasons(source: String, target: String) = TranslationQualityGate.rejectionReasons(source, target)

    @Test
    fun cleanTranslationPasses() {
        assertEquals(emptyList<String>(), reasons("Start game", "Oyunu başlat"))
    }

    @Test
    fun untranslatedOutputIsRejected() {
        assertTrue(reasons("Hello", "Hello").contains("çevrilmemiş"))
    }

    @Test
    fun lostTrailingSpaceIsRejected() {
        assertTrue(reasons("Stopping timer for ", "Zamanlayıcı durduruluyor için").any { it.contains("boşluk") })
    }

    @Test
    fun alteredIdentifierIsRejected() {
        assertTrue(reasons("Null registrationStatus", "Null kayıtDurumu").any { it.contains("registrationStatus") })
    }

    @Test
    fun runawayLengthIsRejected() {
        assertTrue(reasons("Save game", "Bu metin çok uzun ve gereksiz bir açıklama içeriyor, kısa bir kelime olması gerekirken hiç alakasız bir cümle yazılmış").any { it.contains("uzunluk") })
    }

    @Test
    fun addedQuotesAreRejected() {
        assertTrue(reasons("Continue", "\"Devam et\"").any { it.contains("tırnak") })
    }

    @Test
    fun reasoningLeakIsRejected() {
        assertTrue(reasons("OK", "Translation: Tamam").any { it.contains("açıklama") })
    }

    @Test
    fun rejectsInventedCodeTokenInTranslation() {
        assertTrue(reasons("Kapat", "generate_error_reason: Kapat").any { it.contains("kod belirteci") })
    }

    @Test
    fun rejectsLostPrintfPlaceholder() {
        assertTrue(reasons("Hello %1\$s, you have %2\$d coins", "Merhaba %1\$s, %2\$d jeton var").isEmpty())
        assertTrue(reasons("Hello %1\$s, you have %2\$d coins", "Merhaba, %2\$d jeton var").any { it.contains("%1\$s") })
    }

    @Test
    fun rejectsChangedBracePlaceholder() {
        assertTrue(reasons("Score: {count} points", "Puan: {sayi} puan").any { it.contains("{count}") })
    }

    @Test
    fun rejectsDroppedMarkup() {
        assertTrue(reasons("Tap <b>here</b> now", "Buraya dokun şimdi").any { it.contains("<b>") })
    }
}
