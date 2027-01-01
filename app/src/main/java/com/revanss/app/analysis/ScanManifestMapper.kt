package com.revanss.app.analysis

/**
 * Builds a source-language [ScanManifest] from an APK resource table report so
 * the deterministic localization stages (patch planning, QA) can consume APK
 * inspection results. Only the default configuration is mapped; qualified
 * variants are left to the resource analysis stage. Arrays and plurals are
 * mapped from complex items when their key semantics are known.
 */
object ScanManifestMapper {
    /**
     * Name prefixes of common UI libraries bundled into APKs (ExoPlayer, Material, AppCompat,
     * AndroidX, Google Play services). Their strings are not the game's text and already have
     * official translations, so they are neither translated nor patched.
     */
    private val LIBRARY_PREFIXES = listOf(
        "exo_", "mtrl_", "m3_", "material_", "abc_", "design_", "androidx_",
        "common_google_", "call_notification_", "notification_", "mr_", "preference_",
        "tooltip_", "ime_", "browser_", "gcm_", "google_", "firebase_", "bottom_sheet_",
        "path_", "spinbutton_", "imagebutton_", "state_", "cronet"
    )

    internal fun isLibraryResource(name: String): Boolean =
        LIBRARY_PREFIXES.any { name.startsWith(it) }

    /** Configuration label the ARSC inspector assigns to the default (no-qualifier) resources. */
    private const val DEFAULT_CONFIGURATION = "default"

    fun fromArsc(
        report: ArscResourceTableInspector.Report,
        sourceLocale: String? = null
    ): ScanManifest {
        val resources = mutableListOf<ScanManifest.ResourceItem>()
        report.resources.forEach { res ->
            val name = res.name ?: return@forEach
            if (isLibraryResource(name)) return@forEach
            // Only the default configuration carries source text. Qualified variants
            // (values-tr, values-ru, ...) must never be labelled as the source locale.
            val defaults = res.variants.filter { it.configuration == DEFAULT_CONFIGURATION }
            when (res.type) {
                "string" -> {
                    val value = defaults
                        .firstOrNull { it.mapKeyName == null && !it.text.isNullOrBlank() }
                        ?.text?.takeIf { TextValueFilter.isNaturalText(it) } ?: return@forEach
                    resources += resourceItem(res, name, "STRING", value, sourceLocale = sourceLocale)
                }
                "plurals" -> defaults.filter { it.mapKeyName != null && !it.text.isNullOrBlank() }.forEach { item ->
                    val quantity = item.mapKeyName ?: return@forEach
                    val text = item.text?.takeIf { TextValueFilter.isNaturalText(it) } ?: return@forEach
                    resources += resourceItem(res, name, "PLURAL", text, quantity = quantity, sourceLocale = sourceLocale)
                }
                "array", "string-array" -> defaults.filter { it.mapKeyName != null && !it.text.isNullOrBlank() }.forEach { item ->
                    val index = item.mapKeyName?.removePrefix("item_")?.toIntOrNull() ?: return@forEach
                    val text = item.text?.takeIf { TextValueFilter.isNaturalText(it) } ?: return@forEach
                    resources += resourceItem(res, "$name[$index]", "STRING_ARRAY", text, sourceLocale = sourceLocale)
                }
            }
        }
        return ScanManifest(resources = resources, sourceStrings = emptyList())
    }

    /**
     * Builds a manifest from the APK resource table and DEX string tables.
     * DEX strings classified as likely translatable or duplicate become
     * source-string candidates for translation memory import. Best-effort
     * heuristics; every candidate remains subject to human review.
     */
    fun fromArscAndDex(
        report: ArscResourceTableInspector.Report,
        dexReports: List<ApkArchiveInspector.DexFileReport>,
        sourceLocale: String? = null
    ): ScanManifest {
        val manifest = fromArsc(report, sourceLocale)
        val scanner = HardcodedStringScanner()
        val candidates = dexReports.flatMap { dex ->
            dex.report.strings.mapNotNull { dexString ->
                val value = dexString.value
                if (value.isBlank()) return@mapNotNull null
                val classification = scanner.classifyValue(value)
                if (classification != HardcodedStringScanner.Classification.TRANSLATABLE &&
                    classification != HardcodedStringScanner.Classification.DUPLICATE
                ) {
                    return@mapNotNull null
                }
                ScanManifest.SourceStringItem(
                    id = ScanManifest.sourceStringId(dex.path, 0, "dex-string", value),
                    path = dex.path,
                    line = 0,
                    attribute = "dex-string",
                    value = value,
                    confidence = "MEDIUM",
                    classification = classification.name,
                    reason = "DEX string table candidate for human review",
                    protectedTokens = scanner.protectedTokens(value)
                )
            }
        }.distinctBy { it.id }
        return manifest.copy(sourceStrings = candidates)
    }

    private fun resourceItem(
        res: ArscResourceTableInspector.Resource,
        name: String,
        kind: String,
        value: String,
        quantity: String? = null,
        sourceLocale: String? = null
    ) = ScanManifest.ResourceItem(
        id = res.resourceId,
        path = "resources.arsc",
        locale = sourceLocale,
        name = name,
        kind = kind,
        value = value,
        translatable = true,
        formatted = null,
        quantity = quantity,
        hasMarkup = false,
        markupTags = emptyList()
    )
}
