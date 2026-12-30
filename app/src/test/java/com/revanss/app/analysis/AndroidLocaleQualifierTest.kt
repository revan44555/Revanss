package com.revanss.app.analysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
class AndroidLocaleQualifierTest {
 @Test fun legacy(){assertEquals("en-US",AndroidLocaleQualifier.toLanguageTag("en-rUS"));assertEquals("zh-Hant",AndroidLocaleQualifier.toLanguageTag("zh-Hant"));assertEquals("fr",AndroidLocaleQualifier.toLanguageTag("fr"))}
 @Test fun bcp47(){assertEquals("zh-Hans-CN",AndroidLocaleQualifier.toLanguageTag("b+zh+Hans+CN"));assertEquals("sr-Latn-RS",AndroidLocaleQualifier.toLanguageTag("b+sr+Latn+RS"))}
 @Test fun ignoresNonLocale(){assertNull(AndroidLocaleQualifier.toLanguageTag("night"));assertNull(AndroidLocaleQualifier.toLanguageTag("land"))}
 @Test fun configurations(){
  assertEquals("night",AndroidLocaleQualifier.parse("en-rUS-night").configuration);
  assertEquals("night",AndroidLocaleQualifier.parse("b+zh+Hans+CN-night").configuration);
  assertEquals("night",AndroidLocaleQualifier.parse("night").configuration);
  assertEquals("v21",AndroidLocaleQualifier.parse("v21").configuration);
  assertEquals("en-US",AndroidLocaleQualifier.parse("en-rUS-night").locale);
  assertEquals("zh-Hans-CN",AndroidLocaleQualifier.parse("b+zh+Hans+CN-night").locale);
 }
 @Test fun paths(){
  assertEquals("night",AndroidLocaleQualifier.configurationFromPath("app/src/main/res/values-en-rUS-night/strings.xml"));
  assertEquals("v21",AndroidLocaleQualifier.configurationFromPath("app/src/main/res/values-v21/strings.xml"));
  assertEquals("",AndroidLocaleQualifier.configurationFromPath("app/src/main/res/values-tr/strings.xml"));
  assertEquals("",AndroidLocaleQualifier.configurationFromPath("app/src/main/res/values/strings.xml"));
 }
}
