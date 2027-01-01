# Native Android text survey

Status: research reference plus a code-level review of the current pipeline for native
Android (Java/Kotlin, no game engine). Complements `docs/game-engine-text-survey.md`.

## 1. Where text lives in a native Android package

| Text kind | Stored in | How code refers to it | Patchable via `values-<locale>/`? |
|---|---|---|---|
| `<string>`, `<plurals>`, `<string-array>` in `res/values*/` | `resources.arsc` (compiled resource table) | `R.string.x` (integer id), `getString`, `stringResource` | yes |
| Manifest labels (`android:label="@string/app_name"`) | `resources.arsc`, reached through the manifest reference | `@string/...` reference | yes (the referenced value) |
| Literal text in Java/Kotlin code (`"Play"`, `Toast("Saved")`) | `classes*.dex` string table | the string itself | no, needs code change (smali or source) |
| Text in Jetpack Compose `Text("...")` literals | `classes*.dex` | the string itself | no, same as above |
| Text in `res/raw/`, `assets/` | file content | by file name | only by replacing the file |
| Text in native `.so` (NDK) | the library's data section | by code | no |

Key point: in a well-written native app, nearly all user-facing text is in
`resources.arsc`, and the DEX holds only literals the developer did not move to resources.
The `resources.arsc` table is a chunked binary format: a global string pool, then
packages, then per-configuration entry tables, where a string value is an index into the
pool. [source: apktool resources-arsc notes]

## 2. Split APKs and language splits (the main coverage risk)

A Play-delivered app is often not one APK. With Android App Bundles, the device receives:
`base.apk` (code and default resources), plus configuration splits for density, ABI, and
language. Language splits contain the string resources for one language. [source: APKM spec;
Chromium bundle docs] The Turkish set is `split_config.tr.apk`, and it is one of the 24
language splits in a typical Play install. [source: APKM spec]

Two consequences for Revanss:

1. Analysis of only `base.apk` misses existing Turkish text and any existing
   `values-tr` in the language split. A user-supplied `base.apk` can look like "no Turkish
   yet" when the device already has Turkish from `split_config.tr.apk`.
2. A patch `values-tr/strings.xml` written for a base-only install may duplicate or conflict
   with resources from the language split. The precedence and installation path must be
   defined before any patch is delivered.

Bundle builds can also pack all languages into the base APK (`bundle.language.enableSplit
= false`), in which case a single APK contains everything. [source: Android docs, via
tech.yellow.ai] The pipeline must detect which case it has, not assume.

## 3. Obfuscated resources

R8 resource shrinking and resource-table obfuscation rewrite `resources.arsc` and `res/`
paths after packaging and emit a mapping file. [source: molt README] Effects for Revanss:

- Resource names can become short opaque keys (`a`, `b`). The screen key
  `STRING:a:` carries no meaning for translators or the model, which weakens context.
- A patch must use the exact names in the build it targets. Names from one build do not
  match another build of the same game.
- A `resources-mapping.txt` file, when available, restores the original names. The
  pipeline should accept it as an optional input.

## 4. Code-level review of the current pipeline (native Android path)

Checked in the repository at commit `79e926b`.

### 4.1 Correct behaviour
- `ValuesResourceParser` honours `translatable="false"` (line 56) and marks integer arrays
  non-translatable.
- `ResourcePatchPlanner` takes only `manifest.resources` (values) for the values patch,
  and ignores DEX-only items, so DEX literals never reach `values-tr`. Correct, because they
  cannot be patched there.
- Reference values (`@string/…`, `?attr/…`) are skipped as non-text (line 325). Correct.
- Arrays with missing items are left out instead of being partially written (line 153).
- Auto-translation only picks drafts whose provenance starts with the resource prefix
  (`AutoTranslation.kt`, line 56). DEX literals are not sent to the provider for the values
  patch. Correct.

### 4.2 Gaps
1. **Split APK coverage is not modelled.** `ArscResourceTableInspector` reads the one
   `resources.arsc` it is given. It does not know about `split_config.<lang>.apk`, and the
   UI does not ask for the split set. Needed: an input mode for "base + splits" and a
   report of which locales are already shipped.
2. **Existing locales are reported but not acted on.** `ResourceQaAnalyzer` groups by
   locale (lines 35–66), so the data exists. The patch planner does not use it to skip
   strings that already have a Turkish value in the installed set.
3. **DEX literals are counted but not explained.** The log shows 90202 DEX strings and
   10812 candidates. Users may expect these to be translated. They cannot be written to
   `values-tr`. The UI and log should say "not patchable; requires code change".
4. **Obfuscated keys.** No mapping-file input. Screens in the log are `STRING:<name>:` and
   will be opaque for obfuscated builds.
5. **Plural forms for Turkish.** The planner requires `other` (correct, CLDR). It also
   accepts and writes `one` if the source has it. Turkish has one form, so `one` is never
   selected at runtime. Writing it is harmless but wastes a translation call and QA time.
   Better: for `tr`, generate only `other`. [source: CLDR via webtranslateit / unicode chart]
6. **`locale_config.xml` namespace bug** (already known): `SafeXmlSerializer` does not
   declare `xmlns:android` on the root element when the root has no namespace. The generated
   file is invalid XML for aapt2. Fix is in `LocaleConfigGenerator` plus a test that checks
   the declaration.
7. **Signing and rebuild are out of scope in the current code.** The values patch is a
   reviewable XML file. Applying it means rebuilding `resources.arsc` and re-signing the
   APK, which the ROADMAP defers. Users who install a patched APK may not be able to update
   the original (different signature). This must stay visible in the UI.

## 5. Native-Android-specific QA checks to add

- Every `%1$s`, `%d`, `{name}` in a source string must survive in the target
  (already added in `79e926b`).
- Every plural resource in the target must have `other`.
- No `translatable="false"` item is written.
- The written `values-tr` must not override an existing language-split value unless the user
  asked for it.
- For obfuscated builds, report "keys are obfuscated; context reduced" once per run.

## 6. Limits and safety

- Analysis is read-only. Do not install, run, or patch the APK during analysis.
- Do not bypass signature or integrity checks. Re-signing a modified game needs the
  owner's key, and the docs already forbid distributing modified copies without authorization.
- Do not commit extracted game resources or translated dialogue to the repository.

## Sources

- apktool `resources.arsc` notes, apktool.org/wiki/advanced/resources-arsc.
- APKM file format (split layout, language splits, `split_config.tr.apk`),
  utzcoz.github.io/2026/03/01.
- Android App Bundle language splits, Chromium build docs, chromium.googlesource.com.
- `bundle.language.enableSplit` and packaging of resources into base, tech.yellow.ai
  (Android developer docs mirror).
- Split installs of translations, appium-android PR #270.
- R8 resource shrinking and obfuscation, source.android.com r8-optimization; molt README
  (github.com/amsonix/molt).
- CLDR plural categories, Turkish: unicode.org/cldr charts; webtranslateit.com plural guide.
