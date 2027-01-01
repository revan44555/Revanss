package com.revanss.app.analysis

import java.io.StringWriter
import java.util.Locale

/**
 * Generates a manual res/xml/locale_config.xml for Android 13+ per-app language
 * settings. Google recommends the automatic generated LocaleConfig where the
 * build system supports it; this manual form is the explicit alternative and
 * must list exactly the locales the app ships. Deterministic and side-effect free.
 */
object LocaleConfigGenerator {
    private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

    fun generate(locales: Collection<String>): String {
        val canonical = locales.mapNotNull { raw ->
            val tag = canonicalLocale(raw)
            tag.takeIf { it != "und" }
        }.toSortedSet()
        val writer = StringWriter()
        SafeXmlSerializer().apply {
            setOutput(writer)
            setPrefix("android", ANDROID_NAMESPACE)
            startDocument("UTF-8", true)
            startTag("", "locale-config").declareNamespace(ANDROID_NAMESPACE)
            canonical.forEach { tag ->
                startTag("", "locale").attribute(ANDROID_NAMESPACE, "name", tag).endTag("", "locale")
            }
            endTag("", "locale-config")
            endDocument()
            flush()
        }
        return writer.toString()
    }

    private fun canonicalLocale(value: String): String =
        Locale.forLanguageTag(value.trim().replace('_', '-')).toLanguageTag()
}
