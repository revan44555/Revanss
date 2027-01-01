package com.revanss.app.analysis

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextValueFilterTest {
    @Test
    fun acceptsNaturalSentencesAndWords() {
        assertTrue(TextValueFilter.isNaturalText("Döndürme Düğmesi"))
        assertTrue(TextValueFilter.isNaturalText("seçilmedi"))
        assertTrue(TextValueFilter.isNaturalText("Stopping timer for "))
    }

    @Test
    fun rejectsClassNames() {
        assertFalse(TextValueFilter.isNaturalText("com.google.android.material.bottomsheet.BottomSheetBehavior"))
    }

    @Test
    fun rejectsUrlsAndDomains() {
        assertFalse(TextValueFilter.isNaturalText("an-elmwood-trail.appspot.com"))
        assertFalse(TextValueFilter.isNaturalText("https://example.com/help"))
    }

    @Test
    fun rejectsNumbersAndIdentifiers() {
        assertFalse(TextValueFilter.isNaturalText("89348715463"))
        assertFalse(TextValueFilter.isNaturalText("CronetProviderClassName"))
        assertFalse(TextValueFilter.isNaturalText("gcm_defaultSenderId"))
    }

    @Test
    fun rejectsVectorPathData() {
        assertFalse(TextValueFilter.isNaturalText("M2,4.27 L19.73,22 L22.27,19.46 L4.54,1.73 Z"))
    }

    @Test
    fun rejectsLibraryNamespacesAndCodeTokens() {
        assertFalse(TextValueFilter.isNaturalText("com.google.firebase.crashlytics.version_control_info"))
        assertFalse(TextValueFilter.isNaturalText("generate_error_reason: DESTEKLENEN_VCS_BULUNAMADI"))
        assertFalse(TextValueFilter.isNaturalText("DESTEKLENEN_VCS_BULUNAMADI"))
    }

    @Test
    fun keepsNormalSentences() {
        assertTrue(TextValueFilter.isNaturalText("Dosyayı kaydet"))
        assertTrue(TextValueFilter.isNaturalText("Hata: geçersiz"))
    }
}
