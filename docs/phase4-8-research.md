# Phases 4–8 · Research notes

Collected 2026-12-31 via web search to ground the Turkish resource integration,
QA, isolated build worker, APK compatibility and release readiness phases.

## Phase 4 — Turkish resource integration

### Per-app language settings (Android 13+)

Two supported approaches; the automatic one is recommended by Google:

- **Automatic (recommended):** the build system generates the LocaleConfig from
  existing resources; no manifest edits and no hand-maintained XML. Generated
  files should not be edited manually.
  https://developer.android.com/guide/topics/resources/app-languages
- **Manual:** create `res/xml/locale_config.xml` and reference it with the
  `android:localeConfig` manifest attribute. The file must list exactly the
  locales the app ships. `LocaleConfigGenerator` in the analysis package
  produces this manual form deterministically.

Adding languages does not translate anything by itself; translations must exist
as resources first. Keep manifest/localeConfig and actual resource locales
consistent to avoid settings UI inconsistencies.

### String, plurals and formatting

- Plurals are quantity strings referenced by the `name` attribute; quantity
  categories are language-dependent (`one`, `other`, …). Turkish primarily
  needs `one`/`other`, but the patch planner still warns when `other` is absent.
- On API 24+ (this project's minSdk) ICU MessageFormat is available for richer
  formatting than printf-style tokens.
- Formatting tokens (`%1$s`, `%d`, …) must keep parity between source and
  translation; the planner enforces this as an ERROR gate.
- Inline markup (`<b>`, `<i>`, …) must also keep parity; enforced as ERROR.
- `formatted="false"` should be preserved when copying entries into a target
  values file; the planner preserves it.
- String arrays are positional: emitting a partial array shifts indices, so the
  planner emits arrays all-or-nothing.

References:
https://developer.android.com/guide/topics/resources/string-resource
https://developer.android.com/guide/topics/resources/more-resources#Plurals

## Phase 5 — Localization QA & build validation

- Android ships two pseudolocales for preflight testing:
  - `en-XA`: accented, expanded (~35% longer) English with brackets — exposes
    clipping and hardcoded text.
  - `ar-XB`: right-to-left pseudo locale — exposes layout mirroring issues.
  Enable them in developer settings to test without real translations.
  https://developer.android.com/guide/topics/resources/pseudolocales
- Placeholder, markup and plural QA gates already exist in
  `ResourceQaAnalyzer` and are reused by the patch planner.

## Phase 6 — Isolated build worker & APK delivery / Phase 8 — Release readiness

### Signing and alignment order (critical)

- APK Signature Scheme **v2** (Android 7.0+): whole-file signature stored in the
  APK Signing Block before the ZIP Central Directory. **v3** (Android 9+) adds
  key-rotation lineage. **v4** (Android 11+) uses a separate `.idsig` file for
  incremental installs.
  https://source.android.com/docs/security/features/apksigning/v3
  https://developer.android.com/tools/apksigner
- Operational rule: **zipalign must run before apksigner**. Any tool that
  rewrites APK bytes must run before signing; a broken v2 signature is final
  and does not fall back to v1.
- With minSdk 24, v2 signing is sufficient; v1 is only needed for older devices.
- A rebuilt APK normally cannot update an existing installation without the
  original signing key (or a v3 rotation lineage).

### Apktool rebuild hazards (Phase 7 relevance)

- APKs targeting **R+ (API 30+) require `resources.arsc` to be stored
  uncompressed and aligned on a 4-byte boundary**. Apktool rebuilds frequently
  compress it, causing install failure `-124 Failed parse during installPackageLI`.
  Rebuild pipelines must keep `resources.arsc` stored and re-align the APK.
  https://github.com/iBotPeaches/Apktool/issues/2922
  https://stackoverflow.com/questions/78987032/
- Duplicate entries inside complex `resources.arsc` entries can make aapt fail
  during rebuild.
  https://github.com/iBotPeaches/Apktool/issues/3098

These constraints reinforce the roadmap rule: rebuild/signing stays the final,
isolated stage and unsupported structures must be reported, not guessed.
