package com.revanss.app.analysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
class AndroidLocaleQualifierTest {
 @Test fun legacy(){assertEquals("en-US",AndroidLocaleQualifier.toLanguageTag("en-rUS"));assertEquals("zh-Hant",AndroidLocaleQualifier.toLanguageTag("zh-Hant"));assertEquals("fr",AndroidLocaleQualifier.toLanguageTag("fr"))}
 @Test fun bcp47(){assertEquals("zh-Hans-CN",AndroidLocaleQualifier.toLanguageTag("b+zh+Hans+CN"));assertEquals("sr-Latn-RS",AndroidLocaleQualifier.toLanguageTag("b+sr+Latn+RS"))}
 @Test fun ignoresNonLocale(){assertNull(AndroidLocaleQualifier.toLanguageTag("night"));assertNull(AndroidLocaleQualifier.toLanguageTag("land"))}
}
