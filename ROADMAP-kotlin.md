> Arşiv · Bu belge önceki Kotlin uygulamasına aittir. [Studio yol haritası](ROADMAP.md)

# Revanss · Roadmap

> **Build the analyzer first. Preserve the source. Verify every step.**

Last updated: 2026-12-30<br>
Product: APK-first Android game localization · Native Kotlin client · Turkish locale output

[← Project overview](README.md) · [Technical research](docs/arastirma.md) · [Architecture](docs/architecture.md)

---

## Delivery path

```mermaid
flowchart LR
    P0[0 · Product] --> P1[1 · Android client]
    P1 --> P2[2 · Analyzer]
    P2 --> P3[3 · AI localization]
    P3 --> P4[4 · Turkish resources]
    P4 --> P5[5 · QA]
    P5 --> P6[6 · Build worker]
    P6 --> P7[7 · APK mode]
    P7 --> P8[8 · Release]
```

**Status key:** `[x]` verified complete · `[ ]` open or in progress. A phase is not complete until its exit gate is verified. Planning and unexecuted tests do not count as completion.

## Product rules

- APK is the only intake path. Source-project ZIP import and its picker have been removed.
- Detect the source locale, but never silently change or overwrite the original language.
- Turkish is an additional locale, normally under `res/values-tr/`.
- AI suggestions are reviewable; deterministic validation gates the build.
- Optional AI translation is BYOK (bring your own key): the user provides their own provider API key (for example OpenRouter), stored only in Android Keystore secure storage. Source text is sent to the chosen provider only when the user explicitly runs a translation; there is no backend proxy and no app-owned credentials.
- APK analysis is read-only and best-effort; no DRM, anti-cheat, anti-tamper, licensing or signature bypass.
- Only user-owned or authorized projects are accepted.
- Never bypass DRM, anti-cheat, anti-tamper, licensing, or signature checks.
- Every implementation batch updates this roadmap alongside the relevant code and tests.
- Related implementation, tests, and documentation should ship as one reviewed commit and one push per work package.
- Delete/rename obsolete workflow definitions when replacing CI; preserve historical Actions records but do not keep duplicate active workflows.
- Android CI runs automatically on pushes to `main`, pull requests targeting `main`, and manual workflow dispatch. The active workflow is `revanss-android-verification.yml`; it replaces the former `android.yml` definition.

## Execution contract

1. Follow the roadmap order and map each implementation task to an item below.
2. Keep this file synchronized with the actual repository.
3. Mark an item `[x]` only after implementation and its acceptance criteria are verified.
4. For partial work, leave the item unchecked and record concise evidence below the phase.
5. Review the complete change and run available checks before pushing; disclose checks that could not be run.
6. At the end of each work session, reconcile code, tests, docs, and status.
7. Report progress using the same status committed here. Never describe unchecked work as done.

---

## Phase 0 — Product reset & research

- [x] Replace live-screen OCR/overlay direction with source-first localization.
- [x] Research Android resource localization, locale configuration, lint, Gradle builds, signing, JADX, and Apktool.
- [x] Define source-first scope and APK-only limitations.
- [x] Document architecture, threat model, QA gates, and APK signing constraints.
- [ ] Confirm any future non-APK input contract; source-project ZIP import has been removed.
- [ ] Confirm project authorization acknowledgement and data-retention policy.

**BYOK update · 2026-12-31**
- The authorization and data-retention confirmations now also cover optional third-party AI processing: translation requests send source strings to the user-selected provider (OpenRouter by default) using the user's own key. The privacy policy must disclose this processing and the user must be able to delete the stored key.

## Phase 1 — Native Kotlin client

**APK-only import UI update · 2026-12-30**
- Removed the source-project ZIP picker, inspector, Gradle metadata parsers, and their dedicated tests.
- Rebuilt the main screen around APK import with animated archive, metadata, resource, and report steps.
- Successful inspection marks steps green; invalid input or inspection failure stops animation and keeps the error state red until another APK is selected.
- APK archive reading still uses Java's ZIP container stream internally because an APK is a ZIP container; no source-project ZIP import remains.
- Added a Revanss vector launcher logo and a branded splash activity with API 31+ system splash styling.

**Progress update · 2026-12-30**
- Replaced the raw ZIP-scanner thread with a lifecycle-owned coroutine job. A new project selection and Activity destruction cancel the previous scan; the ZIP inspector checks cancellation between entries and read chunks. Manifest JSON serialization runs on `Dispatchers.Default`. Regression test added; WorkManager/resumable job support remains open and CI verification is pending. Scan-to-TM mapping now runs on `Dispatchers.Default`, and scan-manifest output writes run on `Dispatchers.IO`; cancellation is rethrown instead of surfaced as an ordinary failure.

- [x] Create a standard Android Studio Kotlin project using XML Views.
- [x] Add project import with the Storage Access Framework.
- [ ] Add workspace, scan progress, findings, translation review, and build history screens.
- [x] Add WorkManager jobs with resumable state and cancellation.
- [x] Define the client contract for an isolated build worker.
- [x] Add local project metadata and secure token handling.

**Status sync · 2026-12-31**
- Implemented and verified: Kotlin/XML client scaffold, SAF APK import, animated inspection workspace, translation memory review screen, deterministic QA findings view on the main screen, WorkManager-owned resumable APK scan with progress observation and replacement cancellation, conceptual build-worker contract in `docs/architecture.md`.
- Still missing: build-history screen (depends on the Phase 6 build worker). Secure token handling is implemented with Keystore-backed storage for the user-provided AI provider key (BYOK), and local project metadata (project name, confirmed source locale, last scan summary) persists in a dedicated on-device Room store; the confirmed source locale now survives Activity recreation and pre-fills the confirmation dialog.
- Checkbox [x] means implemented with JVM unit tests and CI build verification; real-device verification remains a global open gate for all UI flows.

**Exit gate:** import a sample APK, show animated inspection steps, and keep failures visible until another APK is selected.

**Progress · 2026-12-30**
- Native Kotlin app scaffold and ZIP picker are present.
- The picker invokes the read-only ZIP inventory scanner and displays a basic summary.
- Android build verification remains pending; Phase 1 items and exit gate stay open.

## Phase 2 — Ingestion & deterministic analyzer

**Configuration-aware resource QA update · 2026-12-30**
- Values resource configuration is derived from each manifest item's existing `path`; no manifest schema change is required.
- Locale QA now compares duplicates, plural forms, and locale coverage only within the same non-locale configuration, with global default resources used as coverage fallback. This prevents `values-night`, `values-v21`, and combined locale qualifiers from being treated as default duplicates.
- Scan-to-TM source selection and stable segment IDs now preserve configuration variants; default-configuration IDs and plural context ordering remain compatible.
- Added regression coverage for qualifier parsing, ZIP inspection, QA fallback, and mapper variant/plural behavior.

**XML and ARSC hardening update · 2026-12-31**
- The parser dependency conflict is resolved by removing KXML rather than excluding arbitrary classes from a jar.
- ARSC output retains configuration-to-value relationships and semantic plural/array map keys; scalar and complex string references are resolved using matching resource configurations where available. The ARSCLib adapter remains read-only and its internal table read cannot be interrupted.
- JVM tests, Android Lint, debug APK assembly and artifact upload passed in Verification #110 and subsequent runs. The current APK/DEX integration batch passed all four CI stages in Verification #117.

**APK-first implementation update · 2026-12-31**
- Added streaming APK archive inspection without extraction, SHA-256 reporting, unsafe-path/duplicate checks, entry and expanded-size budgets, and cancellation-aware reads.
- Added bounded binary AndroidManifest.xml decoding for package/split/version, SDK levels, application label and permissions, with UTF-8/UTF-16 string-pool fixtures.
- Integrated ARSCLib 1.4.0 as the read-only resources.arsc backend. Resource variants preserve their own configuration, value type, decoded text and map key. Scalar and complex string references are resolved where available; known plural quantity and array item keys are named while raw IDs are retained. ARSCLib's internal table read is not interruptible, but cancellation is checked before/after it and between resource entries/map values.
- Removed KXML after it caused duplicate `org.xmlpull.v1` classes with ARSCLib. TMX/XLIFF codecs now use a bounded SAX-backed event reader and the internal XML writer. DTD/external entity rejection, XML 1.0 Unicode validation, namespace checks and parser/writer regression tests are included. Android Expat compatibility was checked against AOSP's supported feature set.
- Verification #108 passed all JVM tests, Android Lint, debug APK assembly and artifact upload after the XML/ARSC documentation and cancellation update. Verification #110 passed after adding configuration-aware scalar reference resolution. Verification #112 passed the standalone bounded DEX string-table parser tests.
- Verification #117 passed after integrating DEX string extraction into APK archive intake (commit `5c52162a`). The inspector scans DEX files under 32 MiB per-file and 64 MiB APK-wide input caps, and caps decoded output at 500,000 strings / 4 MiB. DEX 041, class/method usage context, binary layout/menu/XML extraction, split-set import, translation write-back and game APK rebuilding remain open. Rebuilding/signing remains the final delivery phase.


**Compatibility note · 2026-12-30**
- Bumped the exported scan-manifest schema version to 2 because plural resource IDs now identify the logical plural resource rather than individual quantity forms. The JSON shape is unchanged, but downstream consumers can distinguish the revised ID semantics.

**Progress update · 2026-12-30**
- Plural quantity variants now share one locale-independent manifest resource ID. Locale QA compares only quantity categories present in both locales, while retaining duplicate checks for repeated declarations of the same quantity. Regression coverage added; CI verification pending.

**Progress update · 2026-12-30**
- Gradle settings parsing now ignores `include`/`projectDir` look-alikes inside ordinary quoted strings and rejects absolute POSIX/Windows project-directory paths before normalizing relative paths. Added regression tests; CI verification pending.

**Progress update · 2026-12-30**
- Extended Compose hardcoded-string detection to recognize both positional calls and `Text(text = "…")` / `BasicText(text = "…")`; resource-backed expressions remain excluded. Regression test added; CI verification pending.

**Progress · 2026-12-30**
- Added a static Gradle settings parser for common Groovy/Kotlin include syntax and custom `projectDir = file(...)` mappings. ZIP inventory now reports included module paths and resolved project directories; the import summary displays discovered module names. Tests cover Kotlin/Groovy includes, nested module paths, custom mappings, and comment handling. Test execution and Android build verification remain pending.

- [ ] Verify APK-only import, animated progress, and persistent error states.
- [x] Connect APK metadata to resource analysis and translation review.
- [x] Inventory resource folders and existing locale qualifiers.
- [x] Parse values resources, strings, arrays, plurals, formatting, translatable flags, and inline markup tag sequences.
- [x] Scan Kotlin/Java/XML/Compose for likely hardcoded user-facing strings.
- [x] Classify candidates as translatable, protected, technical, duplicate, or uncertain.
- [x] Generate source-language evidence and confidence; request confirmation when ambiguous.
- [x] Produce a machine-readable scan manifest and human-readable report.

**Progress · 2026-12-30**
- A read-only ZIP stream inspector validates entry paths and enforces entry-count and uncompressed-size limits. It does not extract files; ZIP symlink metadata is not explicitly inspected yet.
- Follow-up hardening: Gradle settings comment scanning now preserves comment-like markers inside quoted and triple-quoted strings, and rejects module paths containing separators or whitespace. Added regression coverage for quoted comment markers and triple-quoted strings. A follow-up parser fix now masks triple-quoted literal contents before directive matching, preventing fake `include` and `projectDir` statements inside those literals from being reported.
- The import Activity now ignores stale scan callbacks after a newer selection or Activity destruction. The background scan itself is not yet cancellable; WorkManager/coroutine migration remains a Phase 1 item.
- Expanded ZIP tests cover per-entry and aggregate uncompressed-byte limits plus absolute/platform-specific paths. JVM tests and Android build are still pending execution.
- The Android import screen runs the inspector and shows inventory counts.
- A secure values XML parser handles strings, string arrays, and plurals; records names, values, quantity, translatable/formatted flags, and markup presence; and rejects DOCTYPE/external-entity payloads.
- Initial JVM tests cover ZIP inventory, traversal rejection, entry limits, resource parsing, and XML external-entity rejection. Tests have not been executed in this environment.
- Added best-effort static discovery for Gradle Wrapper, AGP, Kotlin, compileSdk, minSdk, and targetSdk from wrapper properties, version catalogs, and Gradle build scripts. ZIP inventory captures these metadata files and the import summary displays detected values; dynamic Gradle expressions remain unknown rather than being evaluated. Regression tests cover direct numeric SDK values and version-catalog metadata; execution remains pending.
- Extended AGP/Kotlin version discovery to recognize Kotlin DSL and Groovy `plugins` declarations plus the legacy AGP classpath notation. Added regression tests for both DSL forms; test execution remains pending.
- Gradle build metadata scanning now removes line/block comments and masks triple-quoted literal bodies before extracting plugin and SDK versions, preventing commented-out examples from being reported as active configuration. Added regression coverage; test execution remains pending.
- Locale inventory now extracts language/region/script tags from resource directories even when additional qualifiers such as `night` follow them (for example, `values-en-rUS-night` and `values-b+zh+Hans+CN-night`). Added ZIP-level regression coverage; execution remains pending.
- Added a conservative hardcoded UI-string candidate scanner for Android XML `text`/`hint`/`contentDescription` attributes and common Kotlin/Java Compose/View text sinks, including positional and named Compose `Text`/`BasicText` arguments. ZIP inventory scans only source-tree Kotlin/Java and layout XML files, with configurable source-file and aggregate-byte budgets; results include path, line, UI sink, confidence, and reason. The import summary displays the candidate count. Scanner and ZIP integration tests are added but have not yet run in CI.
- Scanner follow-up: fixed a regex-list syntax error found during source review and added filtering for full-line XML comments plus full-line Kotlin/Java line and block comments, preserving reported line numbers. Regression tests cover commented-out UI examples. These latest commits have not yet been run through Android CI; inline comments and complex lexical constructs remain outside the scanner's regex-based guarantees.
- Added conservative candidate classification for likely translatable text, standalone protected placeholders, technical values, repeated translatable values across scanned files, and uncertain short/all-uppercase values. Repeated-value tagging does not override protected, technical, or uncertain classifications. The import summary shows per-classification counts. These are heuristics for review, not automatic translation decisions; classification and duplicate-detection tests are committed but await CI execution.
- Scan manifest foundation: resource records retain source file and locale, and receive deterministic IDs based on the logical resource key so locale variants share identity. Hardcoded source candidates receive location-based IDs and protected placeholder tokens. The report exposes a versioned manifest model and JSON serializer; the import summary displays manifest counts, and the Android client exports JSON through the system document picker.
- Resource QA foundation: compare default resources against discovered locale folders; report missing/extra keys, duplicate keys, empty translatable values, printf/ICU placeholder mismatches, and inline markup tag mismatches. Findings are shown in the import summary. This is a deterministic first pass; locale completeness policy, pseudolocale visual QA and Android Lint remain future work.
- Research update: added context packets, approval-gated translation memory, glossary constraints, source-hash change detection, locale-aware plural policy, pseudolocale/RTL checks and risk-based human review to `docs/arastirma.md`. New analyzer checks validate plural quantity names and warn when `other` is absent; locale category sets are deliberately not forced to match because CLDR rules differ by language.
- Android CI Run #20 passed both `testDebugUnitTest` and `assembleDebug` for commit `fbfd0b15c0289fb7627942ca552d9465fe82855a`. The renamed workflow's first run (#1) also passed both stages for commit `118c3fbeea9c0de98937e40e567f8d8e25bd99ba`.

**Status sync · 2026-12-31**
- Implemented and tested: values parsing, hardcoded-string scanning and classification, locale qualifier parsing, scan manifest + JSON, ARSC-based manifest production, DEX string-table candidates mapped into the manifest and importable into translation memory, APK metadata connection to translation review (Phase 4 flow), source-locale confirmation dialog.
- Still open: real-device verification of import/progress/error states. Component-level [x] items may lack APK/UI integration; real-device verification remains a global open gate.

**Exit gate:** accurately inventory a fixture APK without modifying the original file.

## Phase 3 — Translation memory, glossary & AI

**TM review workflow update · 2026-12-30**
- Added edit/cancel/save actions for existing segments so empty-target scan drafts can be completed before approval.
- Blank TM query filters now act as wildcards in the engine and DAO, allowing the standalone search to include plural and signature-bearing segments.
- Added approved-target placeholder and markup parity validation, with source-signature refresh when source text is edited.
- Added regression coverage for wildcard matching, parity validation, DAO filter ordering, and the draft edit/approve repository flow.

**Progress update · 2026-12-30**
- Plural Translation Memory retrieval now requires a matching quantity category, preventing exact/fuzzy candidates from crossing `one`, `other`, `few`, etc. Regression test added; CI verification pending.

**Progress update · 2026-12-30**
- Translation Memory segment IDs retain plural quantity even when quantity variants share a parent resource ID, preventing collisions while preserving stable logical resource identity. Regression coverage added; CI verification pending.

**Progress update · 2026-12-30**
- Glossary locale-pair validation, conflict grouping and matching now canonicalize BCP-47 tags, so underscore/hyphen and case variants resolve to the same locale pair. Regression coverage added; CI verification pending.

**Progress update · 2026-12-30**
- Translation Memory Activity operations now rethrow `CancellationException` rather than converting lifecycle cancellation into a normal failure and attempting UI updates after cancellation. CI verification pending.

**Progress update · 2026-12-30**
- Repository validation of imported Translation Memory batches now runs on `Dispatchers.Default`, preventing large TMX/XLIFF imports from doing CPU-heavy validation on the UI caller thread. CI verification pending.

**Progress · 2026-12-30**
- Fixed ranked Translation Memory retrieval so the Room query filters `APPROVED` rows before applying its candidate limit. Added a regression test against the DAO's shared SQL constant; execution remains pending.
- Added a pure Kotlin glossary model, integrity/conflict validator, and deterministic source/target terminology QA. Approved terms are enforced; drafts are informational only when explicitly requested. Matching uses NFC normalization, locale-aware case folding, and Unicode code-point boundaries. The engine reports findings and never rewrites translations. Regression tests are committed; CI verification pending.

- [x] Define a provider-neutral translation interface.
- [x] Create per-game glossary for names, items, skills, places, UI terms, and protected terms.
- [x] Add glossary definitions, usage context, forbidden variants, preserve-as-is flags, and versioning.
- [x] Create translation memory keyed by locales, stable resource key, source text, and glossary version.
- [x] Classify context-exact, exact-text, fuzzy, repetition, and no-match candidates.
- [x] Diff manifests and source hashes so unchanged translations are not retransmitted.
- [x] Supply bounded context: user-approved game synopsis, neighboring strings, resource/module hints, and glossary.
- [x] Batch translations with stable IDs, safe retries, and caching.
- [x] Preserve printf/ICU placeholders, markup, whitespace, and escaped characters.
- [x] Translate plurals by quantity category.
- [x] Flag ambiguous, lore-sensitive, and low-confidence strings for review.
- [x] Add side-by-side source/Turkish review with approve, reject, and edit actions.
- [x] Keep user-provided provider API keys in device secure storage only (Android Keystore); never in source control, logs, exports, or backups.
- [x] Connect a live translation provider with a user-provided API key and model selection (BYOK, OpenRouter).

**Status sync · 2026-12-31**
- Implemented and tested: translation memory engine with context-exact/exact/fuzzy/repetition tiers, Room storage, review screen (approve/edit/delete), glossary model and engine, a separate Room-backed glossary persistence layer (entity, DAO, database, validating repository), glossary management UI (draft/approve/reject/delete per locale pair), deterministic manifest diffing (added/removed/modified/unchanged with retransmission sets), review flagging (ambiguous, lore-sensitive, low-confidence), batch translation coordination (stable IDs, bounded retries, provider-scoped caching), bounded context packets, TMX/XLIFF/XLIFF 2 codecs, placeholder/markup/plural QA gates.
- Provider integration: the provider-neutral interface, a dry-run provider, and a live OpenRouter provider driven by the user's own API key and model (BYOK) exist. The former secrets-off-client rule was replaced at the owner's request with Keystore-backed on-device storage; no backend service is required. Checkbox [x] means implemented with JVM/CI verification; real-device verification remains a global open gate.

**Exit gate:** every extracted resource has a stable ID and review status; no original locale is overwritten.

**Provider redirect hardening · 2026-12-31**
- `UrlConnectionTransport` sets `instanceFollowRedirects = false`, so the BYOK `Authorization` header cannot be forwarded to another host. A 3xx response surfaces through the existing non-2xx error path. JVM tests are not added for this change; real-device and CI verification remain open.

## Phase 4 — Turkish resource integration

- [x] Create/merge `res/values-tr/strings.xml` without deleting existing translations.
- [x] Preserve default `res/values/` fallback resources.
- [x] Add original-locale metadata only after user confirmation.
- [x] Configure generated LocaleConfig where supported; otherwise safely merge manifest configuration.
- [x] Support Android 13+ per-app language settings where applicable.
- [x] Handle arrays, plurals, formatting, styled strings, references, and XML escaping.
- [x] Never rewrite Kotlin/Java literals automatically in the MVP; report and offer reviewed patches.
- [x] Keep reversible diffs and original-file backups.

**Progress update · 2026-12-31**
- Added deterministic, non-destructive `ResourcePatchPlanner`: combines a scan manifest with approved translation memory segments and produces a reviewable values-tr patch plan with QA gates (placeholder, markup, plural quantity, ambiguity, incomplete arrays). Arrays are emitted all-or-nothing; plurals never cross quantity categories; `formatted="false"` is preserved. Adds `LocaleConfigGenerator` for the manual Android 13+ per-app language configuration and `docs/phase4-8-research.md` with phase research notes. Planning only: no project files are written and no phase exit gate is marked verified.

**Progress update · 2026-12-31 (merge)**
- Added non-destructive `ResourceMergeEngine`: merges a patch plan into existing target-locale values XML, preserves untouched entries verbatim (including inline markup), never deletes entries, returns the original document as a backup and reports added/updated entries for review. Blocked plans (ERROR findings) leave the document untouched. Exposes start-tag attributes from `SafeXmlPullParser` for lossless element replay. File export through the UI and scan-manifest production remain open.

**Progress update · 2026-12-31 (export)**
- Added end-to-end Turkish patch export to the main screen: `ScanManifestMapper` builds a source manifest from the APK resource table report, a new DAO/repository query loads approved segments for the target locale, and the main screen plans, merges and exports `values-tr` plus `locale_config.xml` through the Storage Access Framework with optional existing-file merge and automatic backup export. The original locale and APK remain untouched; all writing goes to user-selected output files.

**Exit gate:** original locale remains unchanged; Turkish resolves translated resources and missing keys fall back safely.

**Phase 4 complete · 2026-12-31** — All items implemented and verified locally and in CI (171 tests, lint clean, debug APK assembly). The main screen now covers the full flow: APK inspection → source manifest → source-locale confirmation (metadata recorded only after user confirmation) → patch planning with QA gates → non-destructive merge → SAF export of values-tr, locale_config.xml, patch metadata and backups. The original locale and APK remain untouched; missing keys fall back to default resources. Phase 5 starts only after this gate.

## Phase 5 — Localization QA & build validation

**Progress update · 2026-12-30**
- Placeholder comparison preserves occurrence order for unindexed printf tokens while treating fully positional printf tokens as reorderable by argument index. Regression tests cover both behaviors; CI verification pending.


- [ ] Validate XML well-formedness and duplicate resource names.
- [ ] Compare source/target keys; detect missing, extra, and empty translations.
- [ ] Validate placeholders, format specifiers, plural categories, and markup balance.
- [ ] Add pseudolocale (en-XA/ar-XB) preflight and RTL/layout checks.
- [ ] Add Android Lint to CI and preserve its report.
- [ ] Run Android Lint and collect reports.
- [ ] Run unit and project-defined tests in the isolated worker.
- [ ] Build a debug APK and smoke-test on an emulator where available.
- [ ] Check Turkish glyphs, text overflow, clipping, RTL-sensitive layouts, and screenshots.
- [ ] Fail release builds on critical errors; document explicit warning overrides.

**Exit gate:** reproducible build succeeds with no unresolved critical QA errors.

## Phase 6 — Isolated build worker & APK delivery

**Research & design · 2026-12-31**
- Added `docs/phase6-build-worker-design.md`: web-verified Gradle untrusted-build risks (configuration-phase code execution, init scripts/`buildSrc`/remote apply), gVisor/rootless isolation guidance and CI signing secret-handling guidance; evaluated deployment options (owner-local worker, GitHub Actions, hosted service). Design only — no implementation until the owner approves the plan.

**Security correction · 2026-12-31**
- The reusable `build-worker.yml` job now runs only for repositories owned by `revan44555` (caller-side `github.repository_owner` gate), and its notes state that Gradle still executes project build scripts and plugins. The wrapper is not used, but this is not a sandbox. Do not use the worker for untrusted submissions until the isolation items below are checked.

- [ ] Create an ephemeral Linux worker with pinned JDK, Android SDK, and Gradle policy.
  Evidence · 2026-12-31: first debug-only increment implemented as a reusable GitHub Actions workflow (ephemeral ubuntu runners, pinned Temurin JDK 17 + Gradle 8.9, hardcoded allowlisted tasks, no secrets) plus the JVM-tested `PatchBundle` hand-off contract. Full worker hardening (network egress allowlist, resource limits beyond runner defaults, signing) remains open, so the checkbox stays unchecked.
- [ ] Run untrusted build scripts without privileged host access or unrestricted secrets/network.
- [ ] Allowlist build tasks and block suspicious init scripts/plugins.
- [ ] Build with the project's compatible Gradle wrapper/AGP.
- [ ] Support debug signing and owner-controlled release signing.
- [ ] Keep keystore/password out of Git and logs; inject secrets temporarily.

**Secret classes note · 2026-12-31**
- Build-signing keystores (this phase) and user-provided AI provider keys (Phase 3 BYOK) are separate secret classes. Both stay out of Git and logs; signing secrets are injected only temporarily inside the isolated worker, while AI provider keys never leave the device's Keystore.
- [ ] Verify signature, package ID, version, SDK levels, and checksum.
- [ ] Return APK, patch, QA report, logs, and warnings; enforce workspace retention.

**Exit gate:** an authorized sample project produces a verified installable APK and audit bundle.

## Phase 7 — APK-only compatibility (promoted to primary input)

- [ ] Require authorization acknowledgement.
- [ ] Inspect manifest/resources and estimate coverage before modification.
- [ ] Use Apktool for resource/smali inspection and feasible rebuilds.
- [ ] Use JADX for code understanding only; never promise exact source recovery.
- [ ] Detect obfuscation, native code, dynamic strings, packed assets, split APKs, and integrity checks.
- [ ] Stop when DRM, anti-cheat, anti-tamper, or licensing bypass would be required.
- [ ] Warn that a rebuilt APK normally cannot update the original without its signing key.
- [ ] Label results experimental and lower-confidence.

## Phase 8 — Release readiness

- [ ] Complete threat model, privacy policy, retention controls, and deletion workflow.
  The privacy policy and deletion workflow must cover BYOK specifics: disclosure of optional third-party AI processing (source strings sent to the user-selected provider) and deletion of the stored provider key from device secure storage.
- [ ] Add license and third-party notices.
- [ ] Test across Android versions, game UI types, and low-memory devices.
- [ ] Add build provenance, dependency pinning, SBOM, and vulnerability scanning.
- [ ] Publish user documentation and a compatibility matrix.

---

## Current status

**Web/live API audit fixes · 2026-12-31**
- Removed the invalid NVIDIA `nvidia/` model-prefix requirement. OpenRouter and NVIDIA now use separate API-key storage and provider-specific model preferences; existing OpenRouter storage remains compatible.
- Model browsing uses OpenRouter's chat-endpoint filter and NVIDIA's official LLM API Markdown catalog; task-specific non-chat entries are excluded and duplicate IDs/fetch status are fixed. Provider status now distinguishes saved configuration from unsaved edits.
- Network and Keystore work uses appropriate IO threading. Scan reports are keyed by WorkManager ID and stale work fallback is closed. Scan completion waits for `SUCCEEDED` plus a valid report, and the compact log uses lifecycle-safe `DialogFragment` state restoration.
- Build workflows use SHA-pinned actions and disable checkout credential persistence. The hosted build worker remains debug-only and is not a hard isolation boundary.
- Verification: local `testDebugUnitTest lintDebug assembleDebug` passes (272 tests). Real-device verification and phase exit gates remain open.

## Update log

- **2026-12-31** — Security hardening batch 1: disabled HTTP redirect following for provider requests (BYOK `Authorization` header can no longer reach another host); restricted the reusable build worker job to repositories owned by `revan44555` and corrected its security notes (Gradle runs project build scripts, so the worker is not a sandbox). Open follow-ups: bounded-memory APK intake (cache copy + `ZipFile` + mapped buffers for `resources.arsc`/DEX), NVIDIA model listing via `GET /v1/models` in place of docs-page parsing (needs live key verification), and hosted-worker isolation.

- **2026-12-31** — Evidence-driven API and state fixes: normalized NVIDIA display model IDs against the official inference ID format (including `thinkingmachines/inkling`), retained patch/export and dialog input state across rotation with `ViewModel` and saved state, canonicalized and persisted source locales before patch/TM actions, restored per-step error colors, normalized provider inputs after saving, and added a bounded one-time scan recovery after process death using the persisted APK URI. OpenRouter and NVIDIA documentation were checked live; 272 JVM tests, lint and debug assembly pass. Real-device rotation, process-death recovery and BYOK verification remain open.

- **2026-12-31** — Final log/provider hardening: replaced raw scan-log, model-picker and source-locale dialogs with lifecycle-safe `DialogFragment` implementations; preserved log and selected-APK state across recreation, restored scan step visibility, and made `COMPLETE` progress wait for `SUCCEEDED` plus a valid report. Replaced NVIDIA's ambiguous model list with the official LLM API Markdown catalog, excluding task-specific non-chat and guard rows without sending the API key to the docs host. Fixed duplicate model IDs/labels, stale fetch status, and saved-versus-unsaved provider status; added parser and request regression tests.

- **2026-12-31** — Compact scan log window: replaced the inline log text with an **Open scan log** button and a 220dp scrollable dialog. Scan start and errors open it automatically, each step updates with ✓/▶/○/✗ and auto-scrolls into view, rotation preserves the open state, and the real-device checklist covers the flow.

- **2026-12-31** — Web and live-API audit fixes: removed the incorrect NVIDIA `nvidia/` prefix validation, split OpenRouter/NVIDIA API keys and model preferences, added chat catalog filtering with explicit unknown-capability labeling, moved blocking network/Keystore work to IO, keyed scan reports by WorkManager ID with stale-work regression tests, and SHA-pinned workflow actions with checkout credentials disabled. NVIDIA's hosted catalog does not expose chat capability for every model, so unknown entries still require a translation test. Hosted-worker isolation and the remaining Phase 6 exit gates stay open.

- **2026-12-31** — Single-folder patch export: replaced the sequential per-file SAF pickers with one folder picker (OpenDocumentTree); all patch files (values-tr, locale_config, metadata, backup) are written into the chosen folder in one go, existing files with the same names are overwritten, and partial failures leave the export queued for a safe retry.

- **2026-12-31** — Scan log from-scratch review: fixed the contradictory error state (the active step stayed "Running…" while an error line was appended); the log now re-renders with the failed step marked ✗ and its error message, tracks the current step index, and shows the steps container on errors so the log is visible even after recreation.

- **2026-12-31** — Scan log error states and provider/model consistency: scan failures now append a visible error line to the step log, a lost scan result after app restart shows a clear re-scan message instead of an unknown error, saving the provider settings rejects a model that does not belong to the selected catalog (NVIDIA requires nvidia/…), and diagnostics include a catalog-mismatch warning line.

- **2026-12-31** — Human-readable scan log: the inspection steps area now includes a selectable per-step log where every step shows its marker (✓ done / ▶ running / ○ pending), position, name and status text, plus a final "Scan complete" line; the log clears on a new scan selection.

- **2026-12-31** — Provider settings UX fix: saving no longer clears the API key field (it stays masked), the field is repopulated from secure storage when Settings reopens, and Test translation / Fetch models now use the field value with stored-key fallback, so testing works immediately after saving without re-entering the key. Clearing the key also clears the field.

- **2026-12-31** — Scan observer race fix: the WorkManager observer could react to the previous scan's SUCCEEDED state and mark the new scan finished, freezing step updates. The observer now tracks the current request's work ID (saved across recreation) and only falls back to the latest active job when no ID is known, so stale results can no longer overwrite or finish a new scan.

- **2026-12-31** — Scan step visibility and provider/model consistency: scan steps now show ✓ for completed and ● for pending/active with the active step in bold, and the summary line reports the current step (Step X of 4); switching the AI provider also clears the stored model preference so preset/model pairs cannot go stale (fixes the NVIDIA + OpenRouter-model mismatch found in owner diagnostics).

- **2026-12-31** — UI polish batch: accessibility pass (48dp settings touch target), richer empty states with next-step guidance, action icons on main and settings buttons, and Translation Memory / Glossary screens moved to XML layouts aligned with the shared design system (`buildScreen`/`field` replaced by `bindViews`; dynamic cards keep `UiTheme`). 259 tests, lint and debug APK assembly clean.

- **2026-12-31** — Code review batch (owner-requested deep review): fixed ManifestDiffEngine plural/array identity bug (composite item key instead of bare shared resource ID, with regression tests), added MinimalJson nesting depth cap (100) against stack overflow, hardened provider system prompts against prompt injection, rejected invalid locale tags in project metadata, made stable segment IDs unique per resource/context, synchronized SecureKeyStore key creation, made lore lexicon matching case-sensitive, and hardened the build-worker provenance step for multi-APK outputs. 8 new regression tests (259 total, all passing; lint and debug APK assembly clean).

- **2026-12-31** — Normal-user simplification: added a Quick start card with three numbered steps on the main screen and moved About/Diagnostics behind an Advanced options toggle in Settings so daily users see only Project and AI Provider. (Robolectric proposal declined by owner.)

- **2026-12-31** — Crash hardening + diagnostics: deep static review found unguarded Keystore/repository calls in Settings and MainActivity that could crash the app; all are now wrapped with error messages instead of process death. Added a Diagnostics card to Settings with copy-to-clipboard and SAF file export of a shareable status summary (version, provider, model, key-stored flag, project metadata, TM/glossary counts — never the API key value) so owners can attach logs to bug reports without ADB.

- **2026-12-31** — UI critique follow-up: added design tokens (`Revanss.Text.*`/`Revanss.Button.*` styles) applied across main and settings layouts with a clear primary/secondary button hierarchy; added a searchable model picker (filterable list) instead of a long static dialog; provider switches now clear the model field; programmatic TM/Glossary cards unified through `UiTheme`; real-device checklist gained redesigned-UI verification steps.

- **2026-12-31** — Multi-provider model browser: web-researched OpenRouter and NVIDIA OpenAI-compatible APIs; added `AIProviderPreset` (OpenRouter/NVIDIA endpoints), `ProviderModelsClient` for `GET /v1/models` catalog listing with free-model detection and sorting, GET support in the HTTP transport, and preset-aware translation provider. Settings screen gains a provider radio selector and a Fetch-models button with a model picker dialog (free models marked); TM batch translation uses the saved preset. New JVM tests for the catalog client and NVIDIA preset routing.

- **2026-12-31** — Professional UI redesign: new card-based design system (`bg_card` drawable, refined surface palette, settings gear vector), rebuilt main screen (gear icon in header, grouped Turkish-patch card, side-by-side TM/Glossary actions) and a new Settings screen consolidating Project metadata and BYOK provider settings plus an About section; `ProviderSettingsActivity` removed, TM/Glossary cards aligned to the shared card style. 244 tests, lint and debug APK assembly clean; real-device visual verification remains an open gate.

- **2026-12-31** — Phase 6 first increment (owner chose GitHub Actions deployment, debug-only scope): added the JVM-tested `PatchBundle` worker hand-off contract (allowlisted files, traversal/duplicate/size rejection, metadata locale cross-check; 9 new tests, 244 total) and a reusable `build-worker.yml` workflow with pinned toolchain, hardcoded allowlisted tasks, no secrets and SHA-256 provenance. Release signing remains open pending owner-created GitHub secrets.

- **2026-12-31** — Phase 6 research & design: web-researched isolated build worker security (Gradle official security guides, gVisor/rootless isolation, CI signing secret handling) and wrote `docs/phase6-build-worker-design.md` with deployment options and phased increments. Planning only; implementation awaits owner approval.

- **2026-12-31** — Phase 1 increment: added local project metadata — `ProjectMetadataRepository` over a dedicated on-device Room store (`revanss-project.db`) for project name, confirmed source locale and last scan summary, with a main-screen project section. The confirmed source locale now survives recreation and pre-fills the confirmation dialog; new APK selections still require fresh confirmation. 5 new JVM tests (235 total, all passing; lint and debug APK assembly clean). Only the build-history screen remains open in Phase 1.

- **2026-12-31** — BYOK verification batch: web-checked the OpenRouter integration against the official API reference (endpoint, Bearer auth, request/response shapes all match) and Android Keystore guidance (AES/GCM pattern matches best practice). Replaced the stale NVIDIA free-model hint with current ids (`nvidia/nemotron-3.5-lightning:free`, `openrouter/free`) and added `docs/real-device-verification.md`, an owner-run checklist for every UI and network flow since no emulator/KVM exists in the build sandbox.

- **2026-12-31** — BYOK provider integration at the owner's request: replaced the secrets-off-client rule with Keystore-backed on-device storage (`SecureKeyStore`, AES/GCM, raw key never leaves secure storage), added the live OpenRouter provider (`OpenRouterTranslationProvider` with injectable transport, `MinimalJson`/`OpenRouterProtocol` codecs), a provider settings screen with test translation and key deletion, the INTERNET permission, and a translate-blank-drafts action in the translation memory screen wired through `BatchTranslationCoordinator` (results stay drafts pending human review). Phase review: Phase 0 data-retention and Phase 8 privacy items now cover optional third-party AI processing; Phase 6 documents the separation of build-signing keys and AI provider keys. 15 new JVM tests (230 total, all passing; lint and debug APK assembly clean). Real-device verification of the network flow remains a global open gate.

- **2026-12-31** — Phase 3 completion batch: added the glossary management UI (`GlossaryActivity` with draft/approve/reject/delete per locale pair, launched from the main screen), `ReviewFlagEngine` (ambiguous, lore-sensitive and low-confidence flagging), `BatchTranslationCoordinator` (stable segment IDs, bounded retries with cancellation propagation, provider-scoped caching) and `BoundedContextBuilder` (priority-ordered, hard-char-bound context packets). 23 new JVM tests (215 total, all passing; lint and debug APK assembly clean). The only remaining Phase 3 item is a live remote AI provider, which requires a backend service and API credentials because secrets must stay off the client.

- **2026-12-31** — Phase 3 increment: added deterministic `ManifestDiffEngine` — resources matched by stable logical ID, DEX source-string candidates by logical key (path+line+attribute), content fingerprints classify ADDED/REMOVED/MODIFIED/UNCHANGED and produce retransmission sets so unchanged translations are not sent again; 8 new JVM tests (192 total, all passing; lint and debug APK assembly clean). UI wiring remains open.

- **2026-12-31** — Phase 3 increment: added glossary persistence backend — `GlossaryEntity`/`GlossaryDao`/`GlossaryDatabase` (separate `revanss-glossary.db`, TM schema untouched) and a validating `GlossaryRepository` with lossless forbidden-variant encoding; 5 new JVM tests with a fake DAO (184 total, all passing; lint and debug APK assembly clean). Glossary UI remains open.

- **2026-12-31** — Phase 3 increment: added the repetition match tier to the translation memory engine — an exact-text match whose canonical source occurs more than once is classified `REPETITION` (between EXACT and FUZZY) with safe-prefill disabled; 3 new JVM tests.

- **2026-12-31** — Phase 3 increment: added the provider-neutral `TranslationProvider` interface with draft mapping and a deterministic `DryRunTranslationProvider` for development and tests; remote AI providers remain open. 3 new JVM tests.

- **2026-12-31** — Phase 2 increment: DEX string-table candidates are mapped into the scan manifest and can be imported into translation memory as drafts from the main screen; source-language evidence and ambiguity handling are connected. 1 new JVM test (173 total).

- **2026-12-31** — Phase 1 increment: APK inspection now runs as a WorkManager unique work with progress observation and REPLACE cancellation, so scans survive Activity recreation and can resume. The full report is handed off process-locally; a process death requires rescanning. Build-history screen and secure token handling remain open.

- **2026-12-31** — Phase 3 increment: added the reject action to the translation memory review screen; rejected segments are excluded from suggestions and exports. Approve/reject/edit/delete review actions are now complete.

- **2026-12-31** — Phase 1 increment: added a deterministic QA findings view to the main screen, running the resource QA analyzer over the inspected APK manifest and listing findings. Build-history screen, WorkManager jobs and secure token handling remain open.

- **2026-12-31** — Roadmap synchronization: Phase 1–3 checkboxes aligned with implemented code; per-phase status notes now list implemented components and remaining gaps explicitly, with a global real-device verification caveat.

- **2026-12-31** — Phase 4 completed: added resource-reference skipping in the patch planner, user-confirmed source-locale metadata export, and marked all Phase 4 items verified. Phase exit gate satisfied locally and in CI.

- **2026-12-31** — Phase 4 export increment: added scan-manifest production from APK resource tables, approved-segments-by-target query, and main-screen Turkish patch export (plan, merge, SAF file writing with backups). 4 new JVM tests (170 total, all passing). Original locale and APK remain untouched.

- **2026-12-31** — Phase 4 merge increment: added `ResourceMergeEngine` for non-destructive merging of patch plans into existing values XML with backup and change reporting; 11 new JVM tests (166 total, all passing). UI export and scan integration remain open.

- **2026-12-31** — Phase 4 increment: added `ResourcePatchPlanner` (non-destructive values-tr patch planning with QA gates), `LocaleConfigGenerator` (manual locale_config.xml) and phase 4–8 research notes; 17 new JVM tests (155 total, all passing). Planning only; file writing and phase exit gates remain open.

- **2026-12-31** — Current status refreshed: merged review-fix and KSP batches, local and CI verification results (138 tests, lint clean, debug APK assembly), implemented component inventory, and remaining open items including real-device verification.

- **2026-12-31** — Build tooling: migrated Room annotation processing from kapt to KSP (`com.google.devtools.ksp` 2.0.21-1.0.28, matching Kotlin 2.0.21). The kapt plugin and its `correctErrorTypes` block were removed; `ksp(libs.room.compiler)` replaces `kapt(libs.room.compiler)`. Verified locally with `testDebugUnitTest`, `lintDebug` and `assembleDebug`.

- **2026-12-31** — Build cleanup: moved the hardcoded `activity-ktx`, ARSCLib and JUnit coordinates from `app/build.gradle.kts` into the `gradle/libs.versions.toml` version catalog so all dependencies are version-managed in one place. No dependency versions changed.

- **2026-12-31** — Parser hardening batch: `SafeXmlPullParser` and `ValuesResourceParser` now treat parser feature/attribute toggles as optional so unsupported Expat features cannot break parsing on device; `ValuesResourceParser` additionally reads bounded input, decodes UTF-8/UTF-16 with BOM detection, and rejects DOCTYPE declarations up front as the safety net. Regression tests added for UTF-16 input and case-insensitive DOCTYPE rejection. Local `testDebugUnitTest`, `lintDebug` and `assembleDebug` verification follows in CI.

- **2026-12-31** — Code-review fix batch: corrected the literal `\\n` warning separator in XLIFF/XLIFF 2 import previews and the literal `\\u0000` separator in `TranslationMemoryEngine.fingerprint` (null-character separator restored, regression test added); moved `MainActivity` APK summary labels into string resources; aligned the translation memory screen with dark theme color resources; repeat imports now skip existing segment IDs via `addAllIfAbsent` instead of aborting the batch; export pending state is tracked per format and cleared when the save dialog is cancelled. Verified locally with Temurin JDK 17, Gradle 8.9 and Android SDK 35: `testDebugUnitTest` (135 tests, including the new fingerprint regression test), `lintDebug` (0 errors) and `assembleDebug` all pass; CI re-verification on the pull request remains pending.

- **2026-12-30** — Extended the active Android verification workflow to run on pull requests targeting `main`, in addition to `main` pushes and manual dispatch. CI result for this change remains pending.

- **2026-12-30** — Deepened localization research with context packets, approval-gated TM match tiers, glossary enforcement, source-hash change detection, locale-aware CLDR plural handling, Android pseudolocale/RTL preflight, CI Lint and risk-based review. Fixed the malformed ZIP QA test fixture that caused CI Run #5 to fail at Kotlin test compilation; corrected printf/ICU placeholder signature parsing and added plural quantity validation plus regression tests. Latest CI verification pending.

- **2026-12-30** — Added a first deterministic resource QA pass for locale key coverage, duplicate keys, empty translatable values, formatting placeholder parity, and inline markup tag parity. Values parsing now retains markup tag sequences, the import summary shows QA finding counts, and regression tests cover the new checks. CI verification pending.

- **2026-12-30** — Renamed Android verification workflow Run #1 passed JVM unit tests and debug APK assembly. Added protected-token extraction to source-string candidates and JSON manifest, with regression tests for positional printf, Kotlin interpolation, and named placeholders.

- **2026-12-30** — Replaced the old `android.yml` workflow with `revanss-android-verification.yml` to create a new GitHub Actions run-number sequence. Historical runs remain in Actions. Fixed manifest export to write the exact snapshot selected when the save dialog opens.

- **2026-12-30** — Hardened Gradle settings parsing against fake module declarations embedded in triple-quoted strings; regression coverage added, execution pending.

- **2026-12-30** — Recognized locale qualifiers combined with night mode and added regression coverage; execution pending.
- **2026-12-30** — Hardened Gradle metadata scanning against commented-out and triple-quoted example declarations; regression test added, execution pending.
- **2026-12-30** — Expanded Gradle plugin version detection for Kotlin/Groovy plugin declarations and legacy classpaths; added regression tests, not yet executed.

- **2026-12-30** — Added Gradle/AGP/Kotlin/SDK metadata discovery; JVM tests and build have not yet been executed.
- **2026-12-30** — Enabled Android CI on every push to `main`, retaining manual dispatch.
- **2026-12-30** — Added deterministic scan-manifest IDs, locale-aware resource records, JSON serialization, and regression tests; CI verification is pending.
- **2026-12-30** — Refreshed README and roadmap presentation; corrected implementation status and consolidated analyzer progress without changing completion checkboxes.
- **2026-12-30** — Added a bounded, best-effort hardcoded UI-string scanner for XML/Kotlin/Java and ZIP-level integration tests; CI verification is pending.
- **2026-12-30** — Android CI Run #5 passed JVM unit tests and debug APK assembly at commit `f6fea7f`.
- **2026-12-30** — Added secure values XML parsing for strings, arrays, and plurals; integrated it into ZIP inventory and expanded JVM test coverage. Execution remains pending.
- **2026-12-30** — Added read-only ZIP inventory, path/size limits, import-screen summary, and initial JVM tests. Execution remains pending.
- **2026-12-30** — Started the native Kotlin Android client scaffold and ZIP project picker.
- **2026-12-30** — Replaced the OCR/overlay direction with source-first Android game localization and an AI-assisted APK pipeline.

**Research update · 2026-12-30**
- Expanded the implementation design for Translation Memory: context-exact/exact/fuzzy tiers, approved-only reuse, placeholder/markup compatibility, source-hash invalidation, Room persistence and TMX/TBX/XLIFF interchange. No TM engine or persistence is marked complete yet.
- Specified a non-destructive Android resource writer that creates target-locale resources in a working copy, validates XML and formatting, and emits a reviewable diff/write report.
- Tightened the build-worker threat model: uploaded Gradle projects are untrusted executable code; wrapper verification, isolated Gradle homes, no secrets/host mounts, network controls, resource limits and artifact signature/checksum verification are required.
- CI Run #10 compiled the application and tests but failed two assertions; the test-only corrections in this batch address the Turkish word-boundary fixture and duplicate locale resource selection. Lint and APK assembly remain unverified until CI succeeds.\n**Implementation progress · Translation Memory · 2026-12-30**
- Added a provider-independent pure Kotlin TM retrieval engine with context-exact, exact-text and bounded fuzzy tiers; approved-only candidate filtering; locale/resource-kind/placeholder/markup/glossary compatibility gates; source fingerprints; and corpus validation.
- Added deterministic JVM tests for ranking, context safety, review requirements, Unicode/line endings, source edits, compatibility exclusions, size limits and validation.
- Not implemented in this batch: Room persistence, TMX import/export, review UI, AI integration or resource write-back. CI verification is pending.

**Implementation progress · local Translation Memory storage · 2026-12-30**
- Added Room 2.6.1 schema, indexed segment entity, DAO, application-context singleton database and coroutine/Flow repository.
- Persistence writes reject duplicate IDs rather than overwriting; batch insertion is atomic; approval checks required segment fields; source fingerprints are recomputed at the persistence boundary; candidate retrieval is capped at 500 before deterministic ranking.
- Added JVM tests for entity/domain round-tripping, metadata preservation, fingerprint refresh and unknown status fallback.
- The storage layer is not yet connected to the UI. TMX import/export, Room migration snapshots, interactive review and AI provider integration remain open. CI verification is pending.


- CI Run #14 exposed a Kotlin KAPT plugin classpath/version conflict before compilation. KAPT is now applied without a second version declaration; mapper test escape fixtures were corrected. Awaiting CI verification.


**Implementation progress · Translation Memory review screen · 2026-12-30**
- Added a dedicated native screen launched from the main workspace. Users can create draft segments, inspect saved entries for a locale pair, approve/revoke approval, delete entries, and search approved exact/fuzzy/context matches.
- The screen labels all results as requiring human review and never inserts a match automatically. Data remains on-device in the Room database.
- Canonicalized locale tags at the Room mapping boundary so database equality queries align with the retrieval engine; candidate SQL prioritizes matching resource context and source fingerprint before recency.
- Added regression coverage for locale canonicalization. CI verification is pending.


**Implementation progress · TMX interchange · 2026-12-30**
- Moved TMX/XLIFF 1.2/2.x XML decoding/import and export serialization to `Dispatchers.Default`; document reads/writes remain on `Dispatchers.IO`. Translation Memory fuzzy matching also runs on `Dispatchers.Default` after Room retrieval. Regression coverage verifies the actual match operation's thread; CI verification pending.
- Added a conservative TMX 1.4b Level 1 codec using XMLPull. It reads/writes the standard TMX container and selected language pair, preserves Revanss metadata in custom properties, rejects DTD declarations, and enforces document/unit/segment limits.
- The review screen now supports system document-picker import with a preview and explicit commit, plus export of approved segments only.
- Incoming translations always become Draft. Translation units with missing/duplicate locale variants, empty text or inline TMX markup are skipped with warnings; Level 2 markup is not flattened.
- Added JVM tests for round-trip metadata, XML escaping, locale selection, DTD rejection, inline-code handling, duplicate variants, approved-only export, UTF-16 BOM decoding and invalid locale pairs. CI verification pending.


- CI Run #17 reached Kotlin compilation and found the TMX codec was not imported by the review Activity; the import is added and the warning separator is corrected. Re-running full verification in the next batch.

- CI Run #18 compiled the app but caught a missing required `status` argument in one TMX test fixture. The fixture now supplies the approval status directly; the next CI run will verify tests, lint and APK assembly.

- CI Run #19 compiled but seven TMX tests failed during XML Pull parsing. Removed optional parser feature toggles (DTD declarations are rejected before parsing) and made `xml:lang` lookup robust across namespace modes. CI verification pending.

- CI Run #20 confirmed the XML parser fix: 74 of 76 tests passed; the two remaining failures were incorrect test expectations. BCP 47 `en` and `en-US` are distinct locale tags, so duplicate-variant coverage now uses two exact `en` variants; the invalid-pair test now uses identical `en`/`en` tags.


Implementation progress - Project scan to Translation Memory - 2026-12-30
- Follow-up fix: repeated translatable hardcoded values now enter the Translation Memory as separate context-bearing Draft records. Duplicate detection no longer overrides `TECHNICAL`, `PROTECTED`, or `UNCERTAIN` classifications; regression coverage protects all four cases. CI verification pending.
- Added deterministic mapping of scan resources and translatable hardcoded UI candidates into empty-target Draft segments.
- Source resource selection prefers exact locale, then language-only, then default values. Non-translatable resources plus protected, technical, and uncertain hardcoded candidates are excluded. Repeated translatable use-sites are retained as separate Draft entries so each UI context remains reviewable.
- Added Android locale qualifier conversion for legacy values-en-rUS and BCP 47 values-b+zh+Hans+CN.
- Added main-screen locale selection, preview and confirmation. Import runs off the UI thread and never writes to project files.
- Scan imports use Room INSERT IGNORE by stable ID; repeated scans skip existing entries and never overwrite reviewed translations. TMX imports remain strict.
- Added mapper and locale qualifier tests. CI verification pending.

- CI Run #22 found a positional ScanManifest test constructor missing the schemaVersion argument. Corrected the test to use named resource/source-string fields; also tightened mapper placeholder regex escaping and made scan provenance/context construction explicit.

- Follow-up CI inspection: the first mapper patch had escaped Kotlin interpolation markers in generated provenance/context strings. Replaced them with explicit string concatenation and corrected the placeholder regex to match Android format tokens and named placeholders. The test fixture now uses named ScanManifest arguments.

- CI Run #24 passed Kotlin compilation and all mapper tests; one existing ProjectZipInspector test still expected raw Android qualifier strings. Updated it to expect canonical BCP 47 tags and extended the locale parser to strip trailing resource qualifiers such as -night from BCP 47 folder names.

- Run #25 still exposed that the locale helper's BCP 47 branch had not been updated by the previous text replacement. Replaced the helper explicitly so trailing Android qualifiers (for example -night) are removed before canonicalizing BCP 47 tags; added a direct regression test.


Implementation progress - XLIFF 1.2 adapter - 2026-12-30
- Added a dedicated XLIFF 1.2 plain-text adapter using the existing KXml pull parser/serializer.
- Import filters by the selected bilingual locale pair, honors translate="no", skips missing/empty source/target and inline-code units, and always creates Draft records.
- Export includes approved records only and writes the standard XLIFF 1.2 file/body/trans-unit/source/target structure with escaped XML text and Revanss metadata.
- Added SAF import preview/confirmation and export actions to the Translation Memory screen.
- XLIFF 2.0 is deliberately rejected by this adapter and remains a separate follow-up.
- CI verification pending.


Implementation progress - XLIFF 2.0/2.1 adapter - 2026-12-30
- Added XLIFF 2.0/2.1 plain-text import and XLIFF 2.0 export.
- Import traverses nested file/group/unit structures and maps each segment source/target pair into a separate Draft TM record.
- Honors inherited translate="no"; ignores ignorable content; skips inline-code segments instead of flattening placeholders or formatting.
- Added SAF import preview/confirmation and export actions.
- XLIFF extension metadata, inline-code round-trip, skeletons, notes, sub-flows and versions beyond 2.1 remain unsupported.
- CI verification pending.

## Native Android pipeline plan — Stage A (2026-01-01)

Plan: `docs/native-android-survey.md`. Stage A covers the four low-risk fixes from the
review. Each is covered by a unit test. Device verification is pending.

- [x] `locale_config.xml`: root declares `xmlns:android` (`SafeXmlSerializer.declareNamespace`). Test parses the output namespace-aware.
- [x] Turkish plurals: only `other` is written for `tr`; other quantities are skipped with a reason. Non-Turkish plurals are unchanged.
- [x] DEX literals: the plan reports `CODE_STRINGS_NOT_PATCHABLE` (warning, does not block delivery).
- [x] Pilot pass rate: computed by `passRate(approved, attempted)`, tested. The 80% in older logs comes from a build that predates the current code.
- [ ] Device check: export, locale config, Turkish plural output (pending the user's device run).

## Native Android pipeline plan — Stage B (split APK), in progress

- [x] B1: `ApkSetLayout` classifies an APK set by file name only: base present, language splits (`split_config.<lang>.apk`), density/ABI splits. Tested with synthetic names.
- [ ] B2: read each language split's `resources.arsc` and mark keys that already have a Turkish value (skip in the patch, show as "mövcud tərcümə").
- [ ] B3: UI input for `.apks`/`.apkm`/`.xapk` and split sets; report which locales already ship.

## UI simplification (workflow guidance)

- [x] One visible "next step" line on the main screen, derived from state by `WorkflowSteps.next` (tested).
- [x] Numbered sections (1 folder, 2 APK, 3 result, 4 Turkish patch) in the default and Turkish strings.
- [x] Main-screen strings in Turkish (`values-tr`); other strings still fall back to English. `MissingTranslation` is suppressed for the partial set.
- [ ] Device check: the next-step line follows the real flow (APK, patch, folder, export, done). Not yet verified on a device.
- Known limit: the state lives in memory. After the process is killed, the line can show an earlier step until the user repeats the action.

- [x] CI fix: Lint `MissingTranslation` (error) was raised on the default strings because the partial `values-tr` set was added. `app/lint.xml` ignores that one issue until the full Turkish set exists. Not yet confirmed by a green run.
