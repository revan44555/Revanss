# Revanss — Android game source localization research

**Research date:** 2026-12-30  
**Scope:** classic Android/Kotlin Gradle game projects; original language retained; Turkish added as a second locale; AI-assisted contextual translation; validated APK output.

**Current product scope:** APK-only intake. The Gradle source-project material below is historical research, not a supported input path.

## 1. Product definition and feasibility

Revanss is a localization workbench, not a live screen translator. The primary workflow is:

1. Open an Android Gradle source project.
2. Inspect its structure and determine the existing/default locale.
3. Extract localizable strings and identify hardcoded text.
4. Build a glossary and translation memory.
5. Translate into Turkish with AI, context and human review.
6. Add Turkish resources without replacing the original locale.
7. Validate, build, sign and return an APK plus an audit report.

This is feasible for conventional Android applications/games that use Android resource localization. It is not a universal one-click translator for every game engine or every binary.

### Supported first

- Android Studio projects using Gradle, Kotlin and/or Java.
- Android resource XML under module src/main/res/values*/.
- strings.xml, string-array, plurals, formatted strings and styled strings.
- Android Views and Jetpack Compose projects, with hardcoded text detected and reported.
- Assets in structured text formats (JSON/CSV/XML) only when their schema and runtime usage are understood.

### Not guaranteed

- Text baked into PNG/WebP textures, sprites, videos or audio.
- Text assembled dynamically from fragments or fetched from game servers.
- Native C/C++ libraries, Unity/Unreal asset bundles, proprietary engines.
- Encrypted/packed resources, obfuscated code, runtime integrity checks.
- Every hardcoded Kotlin/Java literal can be safely moved into resources automatically.

Android's localization guidance recommends putting UI text in resources and separating locale-specific content from behavior. This makes resource-based Android projects the correct MVP target. [Android localization guide](https://developer.android.com/guide/topics/resources/localization)

## 2. Original-language detection

Do not infer the source language from a single button such as “Start”. Use evidence in this order:

1. Existing res/values-xx/ locale folders and locale metadata.
2. resources.properties and existing LocaleConfig/manifest declarations.
3. Dominant language of the default res/values/strings.xml text, excluding names, IDs, placeholders and technical tokens.
4. Language identification over a sufficiently large set of text.
5. User confirmation whenever evidence conflicts or confidence is low.

The unqualified res/values/ folder is the Android fallback resource set. It must remain complete. Android's documentation explicitly warns that missing default resources can cause runtime failures on locales without a matching translation. [Default and alternative resources](https://developer.android.com/guide/topics/resources/localization)

**Important:** a folder named values-en does not by itself prove that the project's unqualified values/ resources are English. Inspect metadata and text, then ask the user. Never silently change the app's default locale.

## 3. Correct Android localization model

The desired result is an additional Turkish locale, not replacement of the original:

~~~text
app/src/main/res/
  values/
    strings.xml          # original/default strings: preserved
  values-tr/
    strings.xml          # Turkish translations: added
  values-es/
    strings.xml          # existing locale: preserved
~~~

For each resource key, keep the same stable name in every locale:

~~~xml
<!-- values/strings.xml: original -->
<resources>
    <string name="quest_start">Begin Quest</string>
</resources>
~~~

~~~xml
<!-- values-tr/strings.xml: added -->
<resources>
    <string name="quest_start">Göreve Başla</string>
</resources>
~~~

Android selects resources according to the device/app locale and falls back to the default resource set when a translated value is absent. The base resource set must therefore remain complete. [Android string resources](https://developer.android.com/guide/topics/resources/string-resource.html)

### Per-app language settings

For Android 13+, apps can expose language choices in system settings. Android Gradle Plugin can generate LocaleConfig from resource locales when androidResources.generateLocaleConfig = true is enabled. The project's resources.properties can declare unqualifiedResLocale; the generated config includes the default and alternative resource locales. Do not combine generated LocaleConfig with a conflicting manually maintained LocaleConfig. [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages)

Revanss should add Turkish to this language list only after the Turkish resource set passes validation. Older Android versions may require an in-app language selector or AndroidX compatibility APIs.

## 4. Text discovery and classification

A reliable scanner needs deterministic parsers first, AI second.

### Resource XML extraction

Extract:
- <string>
- <string-array> and <item>
- <plurals> quantity entries
- formatted placeholders such as %1$s, %d, %1$d
- styled text and escaped XML entities
- translatable="false", resource comments and references

Keep the original resource name, module, file, line, source locale, formatting signature and surrounding context as metadata.

### Kotlin/Java/XML discovery

Search likely user-facing text in:
- Kotlin/Java string literals passed to UI constructors, setters, Compose Text(), dialogs, menus and notifications.
- XML layout attributes such as android:text and content descriptions.
- Navigation labels, preference titles, accessibility labels and menu resources.
- Structured assets only when their use can be traced.

Classify each finding:
- **Resource-backed:** safe candidate for normal locale translation.
- **Hardcoded UI literal:** report; offer a code-refactor patch for review.
- **Technical/protected:** package IDs, URLs, file paths, format tokens, enum values, commands, analytics keys.
- **Game proper noun:** add to glossary; translate only if user approves.
- **Uncertain:** human review required.
- **Non-localizable:** log/debug text or internal values.

Android Lint already supplies useful checks and can run from Gradle with ./gradlew lint; its HTML/XML reports should be collected by the pipeline. Lint is not a substitute for Revanss's own inventory and translation checks. [Android Lint](https://developer.android.com/studio/write/lint)

## 5. AI translation, context and glossary

Do not translate isolated strings with no context. For each batch, provide:
- game title/genre and a user-approved synopsis (if available);
- source locale and target locale (tr);
- resource key, module and neighboring strings;
- screen/feature context when inferred;
- glossary entries and do-not-translate rules;
- placeholder/markup signature;
- tone guidance (fantasy, sci-fi, casual, UI terminology).

### Glossary structure

Recommended fields:
- source term;
- approved Turkish term;
- category (character, location, item, skill, faction, UI, lore);
- case/plural rules;
- preserve-as-is flag;
- notes and provenance;
- approval state and glossary version.

### Translation memory

Store approved pairs keyed by source locale, target locale, normalized source, resource key/context and glossary version. Reuse only when the source/context match is safe. Never overwrite an approved human translation with a new AI suggestion.

### Required output per string

- stable resource ID;
- source text;
- proposed Turkish text;
- provider/model metadata;
- confidence or review label;
- glossary terms used;
- warnings (ambiguous, too long, placeholder mismatch);
- status: proposed / approved / edited / rejected / skipped.

AI confidence is a triage signal, not proof of correctness. All lore-critical text, short ambiguous labels and low-confidence translations need human review.

## 6. Formatting and semantic safety

Translation must preserve program semantics.

- Preserve printf format tokens exactly, including positional indices such as %1$s and %2$d.
- Preserve ICU/MessageFormat argument names and plural/select structures.
- Keep XML well-formed; escape apostrophes, quotes, ampersands and angle brackets as required by Android resource syntax.
- Preserve styled spans, inline markup, whitespace and resource references.
- Translate each plural quantity category appropriately; do not flatten plurals into one string.
- Preserve translatable="false" entries and technical tokens.
- Compare placeholder multisets before/after translation.
- Check for missing/extra keys, duplicate names, empty strings and accidental source-language changes.

Android string resources support plain strings, arrays, plurals, styling and formatting. [String resource reference](https://developer.android.com/guide/topics/resources/string-resource.html). Android ICU MessageFormat supports named/positional arguments that can move to different positions in translated grammar. [MessageFormat API](https://developer.android.com/reference/android/icu/text/MessageFormat)

## 7. Safe code refactoring

MVP should not silently rewrite Kotlin/Java literals. It should:
1. identify likely UI literal;
2. show source location and call-site context;
3. propose a resource key and code diff;
4. let the user review/approve;
5. apply patch to a working copy;
6. run tests and build.

Do not global-replace repeated words. The same English word may be a button, an internal state, a game identifier or part of a sentence. Use AST-aware analysis where possible, with Android Lint/UAST or Kotlin PSI as candidate tooling, and retain a manual review step.

## 8. Build and APK delivery

Use the project's Gradle wrapper and compatible Android Gradle Plugin/JDK/SDK. Do not blindly upgrade dependencies or Gradle during localization.

Typical debug build:
~~~bash
./gradlew lint
./gradlew test
./gradlew assembleDebug
~~~

Android documents assembleDebug as producing an installable, debug-signed APK under the module's build/outputs/apk/ directory. [Command-line build](https://developer.android.com/build/building-cmdline)

For release, configure an owner-controlled signing key. Android requires APKs to be signed; signing credentials must not be committed in Gradle files or Git. Use a protected keystore and secret injection. Verify the output signature with apksigner verify. [App signing](https://developer.android.com/studio/publish/app-signing)

### Critical signing limitation

If Revanss modifies an existing game and signs the result with a new key, Android normally treats it as a different signing identity. It generally cannot update the original installed game in place. Installing may require uninstalling the original first (which can delete local save data), using a separate package ID where technically and legally possible, or obtaining the original owner's signing key. Revanss must warn before the build and never request or expose private signing keys unnecessarily.

Google Play publishing normally expects an Android App Bundle, while APK is appropriate for testing and direct installation. The user's requested output is APK, so MVP returns APK; AAB can be a later optional export. [APK/AAB guidance](https://developer.android.com/build/configure-apk-splits)

## 9. APK-only fallback: what tools can and cannot do

APK-only is not the primary workflow.

- **JADX:** decompiles DEX into approximate Java, decodes manifest/resources, and supports APK/AAB inputs. Its own README warns that it cannot decompile 100% of code. It does not recover original Kotlin source, comments, exact project structure or build setup. [JADX](https://github.com/skylot/jadx)
- **Apktool:** decodes Android resources and smali into a project-like structure and can rebuild after modifications. This is useful for resource-only changes, but it is not restoration of original Kotlin/Gradle source. [Apktool](https://github.com/iBotPeaches/Apktool)

APK-only feasibility report must identify:
- resources that can be decoded;
- localizable strings found;
- obfuscation/native/dynamic content;
- split APK or app bundle constraints;
- signature and installation implications;
- any integrity/DRM/anti-cheat restriction.

Do not attempt to bypass anti-tamper, DRM, license checks, anti-cheat, certificate pinning or online integrity. Stop and explain when the requested modification requires such bypass.

## 10. Execution architecture and security

A classic Kotlin Android app is the user-facing client. It should not try to compile arbitrary third-party Gradle projects directly inside the phone app.

Recommended split:
- **Kotlin client:** file picker, project dashboard, scan report, translation editor, glossary, build history and APK download.
- **Analyzer service:** parses source files and creates stable localization manifest.
- **AI service:** translation providers, glossary and translation memory.
- **Isolated build worker:** Linux worker with pinned JDK, Android SDK, Gradle wrapper policy, ephemeral workspace and resource limits.

Gradle build scripts and plugins are executable code. Treat every imported project as untrusted:
- ZIP path traversal and symlink checks;
- archive size/file count/decompression limits;
- no privileged container, host mounts, Docker socket or production secrets;
- restricted outbound network and dependency allowlist;
- task allowlist; do not run arbitrary user-supplied commands;
- ephemeral worker and workspace cleanup;
- logs scrubbed of credentials;
- checksum and signature verification for output.

For a personal/local-only product, a desktop companion or self-hosted worker can be an alternative. A phone-only build environment is not the recommended MVP because Android SDK/Gradle builds are large, resource-intensive and execute untrusted build logic.

## 11. Legal, licensing and ownership

Only process source projects or APKs that the user owns or has permission to modify. A technical ability to decode/rebuild an APK is not authorization to distribute a modified game. Game assets, dialogue, characters, trademarks, source code and online service terms may be protected. Private-use and redistribution rules vary by jurisdiction and license; this research is not legal advice.

- Keep modified game content private unless distribution rights are clear.
- Do not bundle copyrighted game assets or translated dialogue into a public repository.
- Preserve upstream license notices and attribution.
- Audit licenses of JADX, Apktool, AI models, translation APIs and dependencies before distribution.
- Do not circumvent DRM, anti-cheat, anti-tamper, licensing or online protections.

## 12. Test strategy and acceptance criteria

Use a small authorized sample Kotlin game with:
- default English (or another known locale);
- at least one existing alternative locale;
- strings, arrays, plurals, format placeholders and styled text;
- a few Compose/View hardcoded literals;
- glossary terms, names and intentionally non-translatable values.

Acceptance:
1. source language detected with evidence and user confirmation;
2. original default resources unchanged;
3. Turkish resources added with matching stable keys;
4. no placeholder/plural/markup mismatch;
5. no missing default resources;
6. Android Lint and tests run;
7. debug APK builds, installs and shows Turkish when selected;
8. report lists skipped/hardcoded/uncertain items;
9. output checksum and signing verification recorded.

Test Turkish characters (ç, ğ, ı, İ, ö, ş, ü), text expansion, clipping, line wrapping, accessibility labels, landscape/portrait and per-app language switching. Test Android 13+ language settings and fallback behavior on older versions.

## 13. Main risks and mitigations

| Risk | Severity | Mitigation |
|---|---|---|
| Strings hardcoded in Kotlin/Java | High | Detect and propose reviewed refactors |
| Text baked into images/assets | High | Report as unsupported/manual asset workflow |
| Wrong source locale | High | Multiple evidence sources + user confirmation |
| AI changes placeholders or lore | High | Glossary, structural validators, human review |
| Missing default resources | Critical | Keep base resources complete; lint/build gates |
| New APK signature differs | Critical | Warn before build; original key only from owner |
| Malicious Gradle project | Critical | Isolated, restricted build worker |
| APK obfuscation/native code | High | APK-only mode best effort; stop on unsafe bypass |
| Turkish layout overflow | Medium | Emulator screenshot and UI review |
| AI provider cost/privacy | Medium | Provider selection, quotas, data disclosure |

## 14. Research sources

Primary Android sources:
1. [Localize your app](https://developer.android.com/guide/topics/resources/localization)
2. [Android string resources](https://developer.android.com/guide/topics/resources/string-resource.html)
3. [Per-app language preferences and generated LocaleConfig](https://developer.android.com/guide/topics/resources/app-languages)
4. [Support different languages and cultures](https://developer.android.com/training/basics/supporting-devices/languages)
5. [Android Studio Translations Editor](https://developer.android.com/studio/write/translations-editor)
6. [Android Lint](https://developer.android.com/studio/write/lint)
7. [Build APK from command line](https://developer.android.com/build/building-cmdline)
8. [Sign your app](https://developer.android.com/studio/publish/app-signing)
9. [Android App Bundle and APK configuration](https://developer.android.com/build/configure-apk-splits)
10. [Android ICU MessageFormat](https://developer.android.com/reference/android/icu/text/MessageFormat)

Tool references:
11. [JADX — DEX to Java decompiler; documented limitations](https://github.com/skylot/jadx)
12. [Apktool — resource/smali decode and rebuild](https://github.com/iBotPeaches/Apktool)

**Evidence note:** official Android documentation defines the resource, locale, lint, build and signing behavior. JADX and Apktool capabilities/limitations are taken from their upstream project documentation. Product architecture, confidence policy, security controls and acceptance thresholds are Revanss design recommendations and must be validated in implementation.

## 15. Advanced localization tactics (research update)

### 15.1 Context packet before every translation batch

Do not send isolated text alone. Build a compact context packet per string or coherent batch:
- stable resource ID, module, file path, resource type and key;
- source locale and target locale;
- neighboring strings and screen/feature hints;
- screenshot or UI reference when the project owner supplies one;
- speaker/character profile and dialogue branch notes when available;
- glossary matches, do-not-translate terms, protected tokens and markup;
- character/pixel limit when known, and whether the text is a button, title, quest, item or dialogue.

Game-localization sources emphasize screenshots, gameplay function, character voice, dialogue branches and a query/approval path. Context is not decorative metadata: it prevents ambiguous strings such as short menu labels from being translated with the wrong meaning. [Alconost context checklist](https://alconost.com/en/blog/game-translation-context) · [IGDA localization guidance](https://igda.org/news-archive/high-quality-localization-help-loc-help-you/)

### 15.2 Translation Memory policy

Store only approved or explicitly reviewed source/target pairs. Keep source locale, target locale, stable resource ID, source hash, normalized text, context key, glossary version, reviewer status and timestamps.

Use match tiers:
- **Context exact:** same source and same stable key/context; can be prefilled, but retain audit history.
- **Exact text:** same source text but a different key/context; show as a suggestion, not an unconditional auto-apply.
- **Fuzzy:** partial similarity; show score and source differences, require review.
- **No match:** create a new translation suggestion.

Invalidate or downgrade a match when the source hash, glossary version, resource kind, placeholder signature or context changes. Never promote an unreviewed AI draft into the trusted memory. Microsoft documents exact/context/fuzzy matches and notes that fuzzy suggestions require contextual assessment. [Microsoft Translation Memory](https://learn.microsoft.com/globalization/localization/translation-memories)

### 15.3 Glossary as a rule system, not a word list

Each entry should include source term, approved Turkish equivalent, category, definition, in-game context, preserve-as-is flag, grammatical notes, capitalization, prohibited alternatives, approval status and version. Apply glossary terms before translation as constraints, then scan the output for violations. Keep separate entries for homonyms when the game uses the same source word in different mechanics.

Prioritize proper names, factions, locations, currencies, items, abilities, quest objectives, difficulty labels, recurring UI verbs and platform terms. Add screenshot/context links when possible. [Game glossary preparation](https://www.transloot.com/blog/game-localization-glossary-before-translation) · [Game localization workflow](https://alconost.com/en/blog/game-localization-workflow)

### 15.4 Incremental localization instead of full retranslation

Diff the current manifest against the previous approved manifest using stable IDs and source hashes. Classify records as unchanged, added, modified, removed or context-changed. Reuse approved translations only for safe unchanged/exact matches; send modified strings through fuzzy suggestion and review. Keep removed strings in history rather than silently deleting them from the TM. This supports patch-based game updates and makes translation cost visible.

### 15.5 Android plural and formatting strategy

Do not assume plural categories are the same between source and target locales. Android supports `zero`, `one`, `two`, `few`, `many` and `other`, while CLDR defines which categories a locale actually uses. Preserve each locale's valid grammatical forms; do not copy the English category set mechanically. Android's documentation recommends supplying `one` and `other` in the source example and explains that some languages use only `other`. Revanss should flag a missing `other` fallback and invalid category names, but should not report different source/target category sets as an error by themselves. [Android plural resources](https://developer.android.com/guide/topics/resources/string-resource) · [Unicode CLDR plural rules](https://www.unicode.org/reports/tr35/tr35-numbers.html)

Treat printf and ICU MessageFormat as different placeholder families. Compare argument names/indices and conversion types, not just the number of percent signs. Preserve markup/tag structure and escaped XML semantics. When grammar requires argument reordering, positional arguments are safer than relying on the source order. [Android string resources](https://developer.android.com/guide/topics/resources/string-resource)

### 15.6 Pseudolocale and layout QA

Use Android's `en-XA` pseudolocale to expose text expansion and hardcoded strings, and `ar-XB` to exercise RTL direction. Add pseudolocale support to developer builds and run visual checks on representative screens. Check `android:supportsRtl`, prefer logical `start`/`end` layout direction over `left`/`right`, and inspect mixed-direction text and punctuation. Pseudolocales are a preflight aid, not a substitute for native-speaker LQA. [Android pseudolocales](https://developer.android.com/guide/topics/resources/pseudolocales) · [Android RTL guidance](https://developer.android.com/studio/write/translations-editor)

### 15.7 CI and regression discipline

Run JVM tests, Android Lint, and debug assembly on each coherent batch. Preserve the Lint report as an artifact in the future worker. Use a baseline only to avoid re-failing on known legacy findings; do not hide new warnings behind a refreshed baseline. Android's documentation explicitly recommends running Lint in CI because it is not automatically part of every build. [Android Lint CI guidance](https://developer.android.com/studio/write/lint)

### 15.8 Human review and risk-based queue

Prioritize review by impact, not only by AI confidence:
- critical: placeholder/markup/plural mismatch, missing default resource, malformed XML;
- high: character names, quest instructions, purchases/currency, combat mechanics, warnings and tutorial progression;
- medium: recurring UI labels and item descriptions;
- low: non-player-facing debug or internal strings (normally excluded).

AI confidence is a routing hint, not a correctness guarantee. Keep proposed, edited, approved, rejected and skipped states separate; record who/what approved a segment and which source hash was reviewed.

### Research references added

- [Android pseudolocales](https://developer.android.com/guide/topics/resources/pseudolocales)
- [Android Lint and CI](https://developer.android.com/studio/write/lint)
- [Android plurals and string formatting](https://developer.android.com/guide/topics/resources/string-resource)
- [Unicode CLDR plural rules](https://www.unicode.org/reports/tr35/tr35-numbers.html)
- [Microsoft Translation Memory match types](https://learn.microsoft.com/globalization/localization/translation-memories)
- [Game localization context checklist](https://alconost.com/en/blog/game-translation-context)
- [IGDA high-quality localization guidance](https://igda.org/news-archive/high-quality-localization-help-loc-help-you/)


### 15.9 Deterministic glossary matching implementation notes

A glossary checker should not use a raw substring test: a term such as "soul" must not match inside "soulstone". The first Revanss implementation uses canonical NFC normalization, locale-aware case folding, and Unicode code-point checks around a phrase's start/end. Letters, digits, combining marks and underscore are treated as word continuations. This is a conservative deterministic matcher, not a full linguistic tokenizer; punctuation-bearing names and language-specific segmentation need dedicated test cases.

Android exposes ICU BreakIterator for locale-sensitive word boundaries (API 24+), and ICU also supports collator-based StringSearch with optional boundary restriction. These APIs are promising for a later Android-runtime matcher, but should be adopted only with an explicit test strategy because local JVM unit tests do not execute Android framework ICU implementations. [Android ICU BreakIterator](https://developer.android.com/reference/kotlin/android/icu/text/BreakIterator) · [Android ICU StringSearch](https://developer.android.com/reference/android/icu/text/StringSearch) · [ICU boundary analysis](https://unicode-org.github.io/icu/userguide/boundaryanalysis/index.html)

The initial glossary engine is deliberately provider-neutral and non-destructive:
- only approved entries enforce terminology;
- draft entries are ignored unless the caller requests draft suggestions;
- conflicting approved mappings for one source term and locale pair are validation errors;
- preserve-as-is terms and prohibited variants produce explicit QA findings;
- findings are stable and sorted, and no automatic replacement is performed.

Future work: persist versioned glossary data, import/export a documented interchange format, attach screenshots/provenance, add a glossary editor, and feed approved terms into the AI translation context packet. Translation Memory remains a separate subsystem and should record the glossary version used for each approved translation.

### 15.10 Translation Memory: data model, retrieval and trust policy

Translation Memory (TM) is a reusable corpus of reviewed source/target segments, not an automatic translation engine. Keep the following states distinct:

- **Draft:** generated or imported but not reviewed; never eligible for automatic reuse.
- **Approved:** reviewed and eligible for exact/context retrieval.
- **Rejected:** retained for audit and duplicate prevention, but never offered as a positive translation.
- **Superseded:** an older approved translation retained after a source/context/glossary change.

A translation unit should carry: stable ID; source and target locale tags; source and target text; resource ID and resource kind; module/screen/context key; optional preceding/following segment context; placeholder and markup signatures; source hash; glossary version; review status; provenance (manual, imported, AI provider/model); reviewer; created/updated timestamps; and schema version. Store the original text exactly. Keep a separate canonical lookup key rather than overwriting the original.

**Retrieval tiers and ranking**

1. **Context exact:** canonical source text and stable resource/context identity both match. Rank first.
2. **Exact text:** canonical source text matches, but resource identity/context differs. Offer as a suggestion; the same sentence can have different meaning in different game screens.
3. **Fuzzy:** source text is similar but not identical. Display score and differences; never auto-apply.
4. **No match:** send a new segment to the translation workflow.

Canonicalization should be conservative: Unicode NFC and consistent line endings are safe starting points. Do not strip diacritics, remove punctuation, lowercase all text, or collapse internal whitespace in the stored source. Such transformations can merge distinct game terms or change formatting. Placeholder signatures must match before a TM candidate is considered reusable. Resource kind, locale pair and glossary version are additional compatibility gates.

For fuzzy ranking, use a deterministic, bounded algorithm over Unicode code points, with a combination of edit similarity and token overlap. Bound segment length and candidate count to prevent quadratic work from becoming a denial-of-service vector. Keep the score as a ranking aid, not a probability of correctness. A provisional candidate floor may be tuned against a reviewed game-string corpus; do not establish a universal auto-translation threshold. Show all fuzzy matches as review-required.

**Persistence and interchange**

Use Room for a growing translation corpus because TM needs indexed lookups, relationships, partial updates and schema migrations. DataStore is appropriate for small preferences (selected target locale, provider choice, UI options), not a large indexed segment corpus. Android's DataStore documentation explicitly recommends Room for large/complex datasets and referential integrity. [DataStore guidance](https://developer.android.com/topic/libraries/architecture/datastore)

Plan explicit import/export adapters rather than serializing internal Kotlin classes directly:
- TMX 1.4b for translation-memory interchange;
- TBX for terminology/glossary interchange;
- XLIFF 2.x for localization project/segment exchange.

Validate file size, XML structure, locale tags, duplicate IDs and malformed units before import. Imports should be staged, previewed and committed transactionally; never silently overwrite an approved unit. Preserve unknown extension metadata when feasible and report fields that cannot be represented. Microsoft summarizes the purpose and current use of TMX, TBX and XLIFF and the distinction between exact, context and fuzzy matches. [Microsoft localization interchange formats](https://learn.microsoft.com/globalization/localization/translation-memories)

**Incremental invalidation**

Compare each current manifest record with the last reviewed manifest using stable resource ID and source hash. A changed source must not inherit the old approved translation as an exact match; it can appear as a fuzzy candidate. A changed placeholder signature, resource kind, context key or glossary version must downgrade or block reuse. Removed source strings should be marked inactive/superseded, not deleted from the TM. Keep a link from every applied translation back to the exact TM unit and source hash used.

**Acceptance tests**
- exact and context-exact ranking are deterministic;
- exact source in another context is suggestion-only;
- fuzzy score is stable, bounded and never auto-applied;
- incompatible placeholder/markup signatures are excluded;
- Turkish dotted/dotless I and NFC/NFD forms are covered;
- rejected/draft entries never become approved matches;
- duplicate import is idempotent and conflicting imports are reported;
- source edits downgrade prior exact matches;
- query limits protect against very long strings and large candidate sets.

### 15.11 Safe Android resource write-back

The writer should create a working copy/output archive and never mutate the uploaded original. First supported write-back scope should be deliberately narrow: generate or update target-locale Android values resources for resource kinds the analyzer fully understands. Preserve the base values resources and every unrelated locale/resource file byte-for-byte.

Use stable resource identity plus resource kind/name/quantity to merge. For plurals, keep quantity entries grouped under one plurals element; do not flatten them into independent strings. Preserve translatable=false exclusions, formatting attributes, inline markup and placeholder signatures. XML text and attribute values must be escaped by an XML serializer, never string concatenation. Keep resource names unchanged and reject duplicate names/quantities before writing.

A generated target file should be deterministic (stable ordering, UTF-8, predictable indentation) and include a machine-readable write report: created, updated, unchanged, skipped and rejected entries. Before applying, show a diff and require approval. Write to a temporary path, parse the result again, compare resource keys/placeholders/markup, then atomically move it into the working copy. If any validation fails, discard the temporary output. A backup and source/output checksums make rollback and provenance possible.

Important edge cases for tests: apostrophes, quotes, ampersands, angle brackets, newlines and Unicode; inline markup and attributes; printf positional tokens and ICU arguments; string-array order and plural quantities; existing target-locale files with comments and unrelated resources; duplicate keys; translatable=false and formatted=false; idempotent second write; malformed output rejected before replacing the working copy.

Do not claim arbitrary Android resource XML is round-trip safe until parser/serializer tests cover comments, namespaces, tools attributes and all supported resource types. Unsupported resource types should be copied unchanged and explicitly listed in the report.

### 15.12 Isolated build worker and artifact verification

A Gradle build is code execution, not a passive validation step. Gradle build scripts, settings scripts, plugins and buildSrc can run arbitrary code with the invoking user's permissions. Gradle's security guidance explicitly treats repositories, dependencies, wrapper/build tool, init scripts and caches as separate supply-chain boundaries. [Gradle build security](https://docs.gradle.org/current/userguide/security.html) · [Securing the Gradle build tool](https://docs.gradle.org/current/userguide/securing_build_tool.html)

Build-worker requirements:
- one ephemeral workspace and OS/container identity per build;
- no privileged container, host filesystem mounts, Docker socket, SSH agent or production credentials;
- non-root user, CPU/memory/disk/time limits and process-count limits;
- network disabled by default or restricted to approved dependency repositories;
- wrapper distribution version/checksum allowlist; do not blindly trust a wrapper URL from an uploaded project;
- isolated Gradle User Home and no cache/daemon reuse across untrusted projects;
- allowlisted tasks (tests, lint, debug assembly) and bounded log output;
- terminate child processes and destroy workspace after completion;
- collect APK, test/lint reports, build metadata and SHA-256 checksum;
- verify APK structure and signing certificate with Android build tools before delivery;
- report debug signing clearly; do not imply that a debug key can update the original game installation.

The Android command-line build documentation confirms that assembleDebug creates a debug-signed APK in the module's build output directory. That artifact is suitable for testing/sharing, but release distribution and update compatibility require an owner-controlled signing identity. [Android command-line build](https://developer.android.com/build/building-cmdline) · [Android app signing](https://developer.android.com/studio/publish/app-signing)

The current GitHub Actions workflow is a verification pipeline for the Revanss app itself. It is not yet an isolated worker for arbitrary imported game projects. Keep those two trust domains separate in the architecture and UI.\n### 15.13 Translation Memory engine: first deterministic implementation

The first in-repository TM engine is a pure Kotlin retrieval component. It does not persist records, call an AI provider, rewrite strings or mutate project files. Its segment model records locale pair, source/target text, stable resource/context identity, resource kind, placeholder and markup signatures, glossary version, review status, provenance, source fingerprint and update timestamp.

Retrieval is split into context-exact, exact-text and fuzzy tiers. Context-exact requires the same non-empty resource ID and context key. Exact text from another context is suggestion-only. Fuzzy candidates use a deterministic weighted score (Unicode-code-point edit similarity plus token Dice overlap), with a bounded source length and candidate count. The score is a ranking aid, not a confidence probability. All results require explicit human confirmation; only context-exact results are marked safe to prefill.

Only approved segments are eligible. Draft, rejected and superseded records are excluded. Locale pair, resource kind, placeholder signature, markup signature and (when requested) glossary version are compatibility gates. Canonicalization applies NFC and line-ending normalization but deliberately preserves case, punctuation and internal whitespace. Source edits therefore cannot be treated as exact matches; they may only surface as fuzzy suggestions.

The engine validates duplicate IDs, invalid locale pairs, missing source/approved target text and invalid glossary versions. Persistence, Room migrations, TMX import/export, UI review and provider integration are separate future tasks; the pure engine is not evidence that those features exist.

### 15.14 Local Translation Memory persistence

Room is used for the structured segment corpus because it provides a typed SQLite abstraction, indexed queries, transactional writes and observable query results. DataStore remains reserved for small preferences such as the selected locale pair and retrieval threshold; it is not the segment database. [Room documentation](https://developer.android.com/training/data-storage/room) · [DataStore guidance](https://developer.android.com/topic/libraries/architecture/datastore)

The first persistence schema stores a stable segment ID, locale pair, source/target text, resource/context identity, resource kind, placeholder and markup signatures, glossary version, review status, source fingerprint, provenance and update timestamp. Composite indexes support locale/status retrieval, source-hash lookup and resource-context lookup. Enum states are persisted as strings so schema values remain inspectable; unknown future values safely map to Draft when read by this app version.

Writes are append-only by default: duplicate IDs abort instead of silently replacing reviewed translations. Explicit update/status operations are separate. Batch import uses Room's list-insert transaction and rejects duplicate IDs in the incoming batch. Approval is validated before status change; approved entries must have non-empty target text. Candidate lookup is capped at 500 rows before fuzzy ranking, and the pure engine continues to enforce its own output limit and compatibility checks.

The current database is schema version 1 with no migration yet because this is its initial introduction. Before changing the schema, export and commit Room schema snapshots and add explicit Migration tests; never use destructive migration for user translation data. Repository methods are coroutine-based and expose locale-pair observation through Flow. This persistence layer is not yet connected to the main screen and does not implement TMX import/export or cloud sync.


### 15.15 First local TM review workflow

The Android client now exposes the Room-backed repository through a dedicated screen. New entries are saved as Draft; a user must explicitly approve a segment before it is eligible for retrieval. The screen supports locale-pair listing, approval revocation, deletion, and exact/context/fuzzy suggestion display. Suggestions are never applied automatically and are explicitly marked for human review.

Locale tags are canonicalized when mapping domain segments to Room entities. This is important because the database uses equality filters for indexed locale-pair queries; values such as `en_us` and `en-US` must not end up in separate buckets. Candidate SQL prioritizes exact resource/context matches and source fingerprints before recency, then the pure engine applies compatibility gates and deterministic scoring.

The current review screen is a first operational slice, not a full translation editor: it has no bulk import/export, no editing of an existing segment, no project scan-to-TM handoff, and no AI provider integration. It is local-only.


### 15.16 TMX 1.4b import/export adapter

The first interchange adapter implements a conservative TMX 1.4b Level 1 subset. The document uses the standard `tmx/header/body/tu/tuv/seg` structure, explicit `xml:lang` values, UTF-8 output, and Unicode input with UTF-8/UTF-16 BOM decoding. Only the user-selected source/target language pair is imported.

Security and data-integrity constraints:
- Reject DTD declarations and cap document size at 10 MiB, translation units at 100,000, segment text at 100,000 characters, and property text at 16,384 characters.
- Skip translation units with missing/duplicate selected language variants, empty segments, or nested inline TMX markup. The importer does not flatten inline codes because doing so could damage placeholder/markup semantics.
- Preserve Revanss-specific context, resource, placeholder, markup, glossary and provenance metadata in namespaced `x-revanss-*` TMX properties.
- Imported segments are always Draft, regardless of any incoming approval metadata. A preview is shown before the user commits the import; Room's transactional insert rejects duplicate IDs rather than overwriting local reviewed entries.
- Export includes approved segments for the selected locale pair only. Draft/rejected entries are not exported by the UI.
- The adapter is plain-text Level 1; TMX Level 2 inline code preservation, DTD validation and SRX segmentation are not implemented.

The standard defines translation units (`tu`), language variants (`tuv`) and segments (`seg`), and distinguishes plain-text Level 1 from inline-code-aware Level 2. [TMX 1.4b specification](https://www.ttt.org/oscarStandards/tmx/tmx14b.html). The selected subset is deliberate: unsupported inline markup is reported and skipped instead of being silently damaged.


### 15.17 Project scan ingestion into Translation Memory

The scan result can be staged into local Translation Memory after the user chooses a source/target locale pair and confirms a preview. Android resources are selected by locale preference (exact locale, language-only fallback, then default values folder); translatable=false resources are excluded. Hardcoded candidates are included only when classified as TRANSLATABLE; protected, technical, uncertain and duplicate candidates are excluded.

Every imported candidate is an empty-target Draft, never approved. Placeholder and markup signatures are retained for retrieval compatibility checks. IDs are deterministic and namespaced by locale pair. Repeated scan imports use Room INSERT IGNORE so existing entries are skipped rather than overwriting reviewed data. The project archive remains read-only.


### 15.18 XLIFF 1.2 interoperability boundary

The first XLIFF adapter supports bilingual XLIFF 1.2 file/body/trans-unit/source/target structures for plain-text segments. It reads the selected source/target locale pair from file-level language attributes, supports multiple file elements, preserves selected Revanss metadata through XLIFF prop groups, and writes only approved TM entries. Imported records are always Draft.

The adapter skips translate="no" units, missing/empty pairs and units containing inline XLIFF elements. Inline tags such as g, x, ph, bpt and ept carry formatting or native-code semantics; flattening them into plain text can corrupt placeholders or markup. XLIFF 1.2 defines these inline elements as part of source/target content, so skipping is safer than silent flattening. [OASIS XLIFF 1.2 core specification](https://docs.oasis-open.org/xliff/v1.2/os/xliff-core.html).

XLIFF 2.0 has a different unit/segment structure and its own preservation requirements. It must be implemented as a separate adapter rather than accepted based on a permissive version check. [OASIS XLIFF 2.0 core specification](https://docs.oasis-open.org/xliff/xliff-core/v2.0/os/xliff-core-v2.0-os.html).

Security limits cap input at 10 MiB, units at 100,000 and each segment at 100,000 characters; DTD declarations are rejected before parsing. All imports remain Draft, even if an incoming file claims approval. This initial implementation does not yet support nested groups, inline-code round-tripping, skeleton files, notes, alt-trans or XLIFF 2.x.


### 15.19 XLIFF 2.0/2.1 interoperability boundary

The XLIFF 2.x adapter traverses the file/group/unit/segment hierarchy. Nested groups are traversed and their names or IDs are retained as a context path. Each segment containing both source and target becomes an individual Translation Memory record. The inherited translate="no" setting is honored, while ignorable content is not treated as a translation pair.

Inline elements are not flattened. XLIFF 2.x uses inline elements such as cp, ph, pc, sc, ec, mrk, sm and em to represent characters, placeholders, paired codes and annotations. They may carry non-linguistic content required for correct round trips; skipping affected segments is safer than silently dropping those codes. [OASIS XLIFF 2.1 core specification](https://docs.oasis-open.org/xliff/xliff-core/v2.1/xliff-core-v2.1.html).

The adapter accepts XLIFF versions 2.0 and 2.1, imports all records as Draft and exports only Approved records. Export uses a conservative plain-text profile and does not yet preserve group structure or Revanss-specific metadata. Versions 2.2+, modules, notes, skeletons, originalData/data, sub-flows and inline-code round-trip are not supported.

Android string resources require XML escaping plus Android-specific escaping and whitespace handling. Apostrophes, quotation marks, @, ? and whitespace preservation require dedicated treatment when implementing the Android resource writer. [Android string resources](https://developer.android.com/guide/topics/resources/string-resource.html).
