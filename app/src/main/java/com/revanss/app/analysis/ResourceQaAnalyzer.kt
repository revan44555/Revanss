package com.revanss.app.analysis

private val androidPluralQuantities = setOf("zero", "one", "two", "few", "many", "other")

/** Deterministic first-pass QA for Android values resources across discovered locales. */
class ResourceQaAnalyzer {
    enum class Severity { ERROR, WARNING }

    data class Finding(
        val code: String,
        val severity: Severity,
        val resourceId: String,
        val locale: String?,
        val path: String,
        val message: String
    )

    fun analyze(resources: List<ScanManifest.ResourceItem>): List<Finding> {
        if (resources.isEmpty()) return emptyList()
        val findings = mutableListOf<Finding>()
        val translatable = resources.filter { it.translatable }

        translatable.filter { it.value.isBlank() }.forEach { item ->
            findings += finding("EMPTY_RESOURCE", Severity.ERROR, item, "Translatable resource is empty.")
        }

        translatable.filter { it.kind == "PLURAL" && it.quantity !in androidPluralQuantities }
            .forEach { item ->
                findings += finding(
                    "PLURAL_INVALID_QUANTITY", Severity.ERROR, item,
                    "Plural quantity '${item.quantity}' is not a supported Android quantity category."
                )
            }
        translatable.filter { it.kind == "PLURAL" }
            .groupBy { (it.locale ?: "") to it.id }
            .values.forEach { pluralItems ->
                if (pluralItems.none { it.quantity == "other" }) {
                    val item = pluralItems.first()
                    findings += finding(
                        "PLURAL_MISSING_OTHER", Severity.WARNING, item,
                        "Plural resource has no 'other' quantity form. Android recommends an 'other' fallback."
                    )
                }
            }

        translatable.groupBy {
            Triple(it.locale ?: "", it.id, if (it.kind == "PLURAL") it.quantity.orEmpty() else "")
        }.filterValues { it.size > 1 }
            .values.flatten().forEach { item ->
                findings += finding(
                    "DUPLICATE_RESOURCE_KEY", Severity.ERROR, item,
                    "Resource key occurs more than once in the same locale. Verify duplicate declarations."
                )
            }

        val defaults = translatable.filter { it.locale == null }.groupBy { it.id }
        val localeGroups = translatable.filter { it.locale != null }.groupBy { it.locale!! }
        localeGroups.toSortedMap().forEach { (locale, localizedItems) ->
            val localized = localizedItems.groupBy { it.id }
            defaults.forEach { (id, sourceItems) ->
                val source = sourceItems.first()
                val targetItems = localized[id].orEmpty()
                if (targetItems.isEmpty()) {
                    findings += finding(
                        "MISSING_LOCALE_RESOURCE", Severity.WARNING, source,
                        "Resource is missing from locale '${locale}'.", locale
                    )
                } else {
                    val comparablePairs = if (sourceItems.any { it.kind == "PLURAL" }) {
                        sourceItems.filter { it.kind == "PLURAL" }.mapNotNull { sourceItem ->
                            val matchingTargets = targetItems.filter {
                                it.kind == "PLURAL" && it.quantity == sourceItem.quantity
                            }
                            if (matchingTargets.size == 1) sourceItem to matchingTargets.single() else null
                        }
                    } else if (sourceItems.size == 1 && targetItems.size == 1) {
                        listOf(sourceItems.single() to targetItems.single())
                    } else {
                        emptyList()
                    }
                    comparablePairs.forEach { (sourceItem, targetItem) ->
                        if (sourceItem.formatted != false && targetItem.formatted != false &&
                            formatTokens(sourceItem.value) != formatTokens(targetItem.value)
                        ) {
                            findings += finding(
                                "PLACEHOLDER_MISMATCH", Severity.ERROR, targetItem,
                                "Formatting placeholders differ from the default resource '${locale}'."
                            )
                        }
                        if (sourceItem.markupTags != targetItem.markupTags) {
                            findings += finding(
                                "MARKUP_MISMATCH", Severity.ERROR, targetItem,
                                "Inline markup tags differ from the default resource '${locale}'."
                            )
                        }
                    }
                }
            }
            localized.forEach { (id, targetItems) ->
                if (id !in defaults) targetItems.forEach { item ->
                    findings += finding(
                        "EXTRA_LOCALE_RESOURCE", Severity.WARNING, item,
                        "Locale resource has no matching default resource."
                    )
                }
            }
        }

        return findings.distinctBy { listOf(it.code, it.resourceId, it.locale, it.path) }
            .sortedWith(compareBy<Finding>({ it.severity.ordinal }, { it.code }, { it.path }, { it.locale.orEmpty() }))
    }

    private fun formatTokens(value: String): List<String> {
        val printf = Regex("""%(?:\d+\$)?[-#+ 0,(<]*\d*(?:\.\d+)?[tT]?[a-zA-Z]""")
            .findAll(value).map { it.value }.toList()
        val messageFormat = mutableListOf<String>()
        var index = 0

        while (index < value.length) {
            when (val current = value[index]) {
                '\'' -> {
                    if (index + 1 < value.length && value[index + 1] == '\'') {
                        index += 2
                    } else if (index + 1 < value.length && value[index + 1] in "{}#|") {
                        // ICU only starts apostrophe quoting before syntax characters.
                        // Ignore braces inside quoted literals, but retain ordinary apostrophes.
                        index++
                        while (index < value.length) {
                            if (value[index] == '\'' && index + 1 < value.length &&
                                value[index + 1] == '\''
                            ) {
                                index += 2
                            } else if (value[index] == '\'') {
                                index++
                                break
                            } else {
                                index++
                            }
                        }
                    } else {
                        index++
                    }
                }
                '{' -> {
                    var cursor = index + 1
                    while (cursor < value.length && value[cursor].isWhitespace()) cursor++
                    val argumentStart = cursor
                    if (cursor < value.length &&
                        (value[cursor].isLetter() || value[cursor] == '_' || value[cursor] in '0'..'9')
                    ) {
                        val numeric = value[cursor] in '0'..'9'
                        while (cursor < value.length && (
                            if (numeric) value[cursor] in '0'..'9'
                            else value[cursor].isLetterOrDigit() || value[cursor] == '_' ||
                                value[cursor] == '.' || value[cursor] == '-'
                        )) {
                            cursor++
                        }
                        val argument = value.substring(argumentStart, cursor)
                        val validArgument = if (numeric) argument.all { it in '0'..'9' }
                        else argument.firstOrNull()?.let { it.isLetter() || it == '_' } == true
                        if (validArgument) {
                            while (cursor < value.length && value[cursor].isWhitespace()) cursor++
                            var type = ""
                            if (cursor < value.length && value[cursor] == ',') {
                                cursor++
                                while (cursor < value.length && value[cursor].isWhitespace()) cursor++
                                val typeStart = cursor
                                while (cursor < value.length && value[cursor].isLetter()) cursor++
                                type = value.substring(typeStart, cursor)
                            }
                            messageFormat += if (
                                type == "plural" || type == "select" || type == "selectordinal"
                            ) "{$argument,$type}" else "{$argument}"
                            index = cursor
                        } else {
                            index++
                        }
                    } else {
                        index++
                    }
                }
                else -> index++
            }
        }

        val positionalPrintf = printf.all { POSITIONAL_PRINTF_TOKEN.containsMatchIn(it) }
        val printfSignature = if (positionalPrintf) printf.sorted() else printf
        return printfSignature + messageFormat.sorted()
    }
    private companion object {
        val POSITIONAL_PRINTF_TOKEN = Regex("""^%\d+\$""")
    }

    private fun finding(
        code: String,
        severity: Severity,
        item: ScanManifest.ResourceItem,
        message: String,
        locale: String? = item.locale
    ) = Finding(code, severity, item.id, locale, item.path, message)
}
