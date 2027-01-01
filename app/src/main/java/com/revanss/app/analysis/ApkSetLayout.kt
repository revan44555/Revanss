package com.revanss.app.analysis

/**
 * Classifies the entries of an APK set (a single APK, or base.apk plus configuration splits
 * from an .apks/.apkm/.xapk archive) by file name only. Nothing is extracted or executed.
 */
object ApkSetLayout {
    data class Layout(
        val hasBase: Boolean,
        /** Language tags of language splits, e.g. "tr" or "pt_BR". */
        val languageSplits: List<String>,
        /** Density and ABI splits. They carry no translatable text. */
        val otherSplits: List<String>,
        val warnings: List<String>
    )

    private val splitName = Regex("""^split_config\.([A-Za-z0-9_]+)\.apk$""")
    private val languageTag = Regex("""^[a-z]{2,3}(?:_[A-Za-z0-9]{2,4})?$""")

    fun classify(entryNames: List<String>): Layout {
        val files = entryNames.map { it.substringAfterLast('/') }.filter { it.endsWith(".apk", ignoreCase = true) }
        val splits = files.mapNotNull { name -> splitName.matchEntire(name)?.groupValues?.get(1) }
        val languages = splits.filter { languageTag.matches(it) }
        val others = splits.filterNot { languageTag.matches(it) }
        val base = files.any { !splitName.matches(it) }
        val warnings = mutableListOf<String>()
        if (!base) warnings += "Ana APK (base.apk) tapılmadı; yalnız dil split-ləri analiz olunur."
        languages.groupBy { it }.filterValues { it.size > 1 }.keys.forEach {
            warnings += "Dil split-i təkrarlanır: $it"
        }
        return Layout(
            hasBase = base,
            languageSplits = languages.distinct(),
            otherSplits = others.distinct(),
            warnings = warnings
        )
    }

    /** True when the set ships the given language split, e.g. "tr". */
    fun hasLanguage(layout: Layout, tag: String): Boolean =
        layout.languageSplits.any { it.equals(tag, ignoreCase = true) }
}
