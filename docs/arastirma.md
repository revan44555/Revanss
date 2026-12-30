# Revanss — Android game source localization research

**Research date:** 2026-12-30  
**Scope:** classic Android/Kotlin Gradle game projects; original language retained; Turkish added as a second locale; AI-assisted contextual translation; validated APK output.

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
