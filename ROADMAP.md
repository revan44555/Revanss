# Revanss roadmap

Last updated: 2026-12-30

**Product:** source-first Android game localization workbench. Native client: classic Android/Kotlin. Output: localized, signed APK plus audit report.

Legend: [x] completed · [ ] not started. Durations are planning estimates, not commitments.

## Product rules

- Source project is the primary supported input.
- Detect the source locale, but never silently change or overwrite the original language.
- Turkish is an additional locale (tr), normally under res/values-tr/.
- AI suggestions are reviewable; deterministic validation gates the build.
- APK-only reverse engineering is an optional, restricted best-effort mode, not the MVP.
- Only user-owned or authorized projects are accepted.
- Never bypass DRM, anti-cheat, anti-tamper, licensing, or signature checks.
- Every roadmap change must be committed with the corresponding code/docs change.
- Batch related implementation files, tests, and roadmap updates into one coherent change and one commit/push whenever practical; avoid noisy one-file commits for a single feature.
- Do not create separate GitHub Actions workflows or automation for every small task. Add CI/Actions only when a roadmap requirement calls for it or it materially improves project verification.
- Before pushing a batch, review the complete diff and run the relevant available checks; report checks that could not be run instead of implying they passed.

## Roadmap execution and status integrity

- The roadmap is the single source of truth for project scope, sequence, progress, and completion status.
- Every implementation task must map to an existing roadmap item. Work must follow the roadmap's order and exit gates unless the roadmap is deliberately revised first.
- Keep the roadmap integrated with the actual project at all times: when code, tests, architecture, or documentation changes, update the relevant roadmap item/status in the same change or commit.
- Mark an item [x] only after the work is actually implemented and its stated acceptance criteria/exit gate have been verified. Planning, partial implementation, or untested code is not completion.
- If a step is only partly done, leave it [ ] and add a short progress note describing what is done and what remains; do not report it as completed.
- After each completed step, update the checkbox and add concise evidence where useful (for example, test/build command and result).
- At the end of each work session, reconcile the roadmap with the repository: no completed implementation may be missing from the roadmap, and no unchecked item may be described as done.
- User-facing progress reports must use the same status as the committed roadmap. Say “completed/done” only for [x] items; clearly label ongoing, blocked, and planned work.
- If implementation reveals a necessary scope or sequence change, revise the roadmap first (including rationale and impact), then proceed. Never silently drift away from it.

## Phase 0 — Product reset and research

- [x] Replace live-screen OCR/overlay product definition with source-first localization.
- [x] Research Android resource localization, locale configuration, lint, Gradle APK builds, signing, JADX and Apktool.
- [x] Define source-first scope and APK-only limitations.
- [x] Document architecture, threat model, QA gates, and APK signing constraints.
- [ ] Confirm first supported input contract: ZIP project upload (MVP), then Git URL/workspace.
- [ ] Confirm project authorization/ownership acknowledgement and data retention policy.

## Phase 1 — Native Kotlin client shell

- [ ] Create a standard Android Studio Kotlin project (XML Views, not a cross-platform shell).
- [ ] Add project picker/import flow using Storage Access Framework.
- [ ] Add project workspace, scan progress, findings, translation review, build history screens.
- [ ] Add WorkManager-backed jobs with resumable state and cancellation.
- [ ] Define API/client contract for an isolated build worker.
- [ ] Add local project metadata and secure token handling; never store build secrets in source control.

**Exit gate:** client imports a sample project, displays modules/files, and can start/cancel a scan job.

## Phase 2 — Project ingestion and deterministic analyzer

- [ ] Safely unpack ZIPs (path traversal, symlink, size and decompression-bomb protections).
- [ ] Identify Gradle root, modules, wrapper, AGP, Kotlin, compile/target SDK and manifests.
- [ ] Inventory resource folders and existing locale qualifiers.
- [ ] Parse values*/strings.xml, string arrays, plurals, formatting and translatable flags.

**Progress (2026-12-30):** Added a hardened values XML parser for strings, arrays, and plural items, preserving names, values, quantity, translatable/formatted flags, and markup presence. ZIP inventory now parses bounded values XML entries and reports extracted resource entries. JVM tests cover resource types and reject DOCTYPE/external-entity payloads. Full format-placeholder validation and broader Android fixture verification remain open.
- [ ] Scan Kotlin/Java/XML/Compose for likely hardcoded user-facing strings.
- [ ] Classify candidates: translatable, protected, technical, duplicate, uncertain.
- [ ] Generate source-language evidence and confidence; require confirmation if ambiguous.
- [ ] Produce a machine-readable scan manifest and human-readable report.

**Progress (2026-12-30):** Added a read-only ZIP stream inspector with path validation and entry/uncompressed-size limits, plus initial JVM tests for inventory, traversal rejection, and entry-count limits. The Android import screen now invokes the inspector and displays a basic inventory summary. This is not yet the complete Phase 2 analyzer: module parsing, XML resource semantics, hardcoded-string scanning, source-locale confidence, and full fixture verification remain open.

**Exit gate:** analyzer accurately inventories a fixture project and never edits source files.

## Phase 3 — Translation memory, glossary and AI localization

- [ ] Define provider-neutral TranslationProvider interface.
- [ ] Create per-game glossary with character names, item names, skills, places, UI terms and do-not-translate rules.
- [ ] Create translation memory keyed by source locale, target locale, stable resource key, source text and glossary version.
- [ ] Send AI bounded context: game synopsis supplied/approved by user, neighboring strings, resource name, screen/module hints, glossary.
- [ ] Batch translations with stable IDs; retry safely and cache results.
- [ ] Preserve printf placeholders (%1$s, %d), ICU/MessageFormat arguments, XML markup, whitespace and escaped characters.
- [ ] Translate plurals by quantity category, not as a single plain sentence.
- [ ] Mark uncertain lore/context, short ambiguous labels, names, and low-confidence output for human review.
- [ ] Add side-by-side source/Turkish editor and approve/reject/edit actions.
- [ ] Keep API keys on the worker or use user-provided credentials; do not embed provider secrets in APK/client.

**Exit gate:** all extracted resource entries have stable IDs and status; no original locale is overwritten.

## Phase 4 — Safe Turkish resource integration

- [ ] Create/merge res/values-tr/strings.xml without deleting existing translations.
- [ ] Preserve default res/values/ as complete fallback resources.
- [ ] Add resources.properties with the detected original locale only after user confirmation.
- [ ] Configure AGP generated LocaleConfig where supported; otherwise generate/merge manifest locale config safely.
- [ ] Add Turkish to Android 13+ per-app language settings when the target project supports it.
- [ ] Handle arrays, plurals, string formatting, styled strings, resource references and XML escaping.
- [ ] Never rewrite hardcoded Kotlin/Java literals automatically in MVP; report them and offer reviewed refactor patches.
- [ ] Keep a reversible patch/diff and original-file backup.

**Exit gate:** source locale remains unchanged; Turkish locale resolves every translated resource and missing keys fall back safely.

## Phase 5 — Localization QA and build validation

- [ ] Validate XML well-formedness and duplicate resource names.
- [ ] Compare source/target key sets; detect missing, extra and empty translations.
- [ ] Validate placeholders, format specifiers, plural categories and markup balance.
- [ ] Run Android Lint and collect HTML/XML reports.
- [ ] Run unit tests and project-defined tests in the isolated worker.
- [ ] Build debug APK first; install/smoke-test on emulator where available.
- [ ] Check Turkish glyph coverage, text overflow, clipping, RTL-sensitive layouts and screenshots.
- [ ] Fail release build on critical validation errors; allow explicit documented overrides for warnings.

**Exit gate:** reproducible build succeeds and QA report contains no unresolved critical errors.

## Phase 6 — Isolated build worker and APK delivery

- [ ] Implement ephemeral Linux worker with pinned JDK, Android SDK, Gradle wrapper policy and resource limits.
- [ ] Run build scripts without privileged host access, secrets, Docker socket, or unrestricted network.
- [ ] Allowlist build tasks; block arbitrary shell commands and suspicious Gradle init scripts/plugins.
- [ ] Build APK using the project's compatible Gradle wrapper/AGP.
- [ ] Support debug signing for private testing and release signing only with explicit owner-controlled key.
- [ ] Keep keystore/password out of Git and logs; use short-lived secret injection.
- [ ] Verify APK signature, package ID, version, min SDK, target SDK and artifact checksum.
- [ ] Return APK, patch, QA report, build log and warnings; delete temporary workspaces by retention policy.

**Exit gate:** authorized sample project produces a verified installable APK and full audit bundle.

## Phase 7 — APK-only compatibility (later, restricted)

- [ ] Accept APK only after rights/authorization acknowledgement.
- [ ] Inspect manifest/resources and estimate localization coverage before modification.
- [ ] Use Apktool for resource/smali inspection and rebuild where technically feasible.
- [ ] Use JADX only for code understanding; never promise exact source recovery.
- [ ] Detect obfuscation, native code, dynamic strings, packed assets, split APKs and integrity checks.
- [ ] Refuse or stop when DRM, anti-cheat, anti-tamper or licensing bypass would be required.
- [ ] Warn that a newly signed APK cannot normally update the original installation without the original signing key.
- [ ] Keep APK-only results explicitly labelled experimental and lower confidence.

## Phase 8 — Release readiness

- [ ] Threat model, privacy policy, retention controls and deletion workflow.
- [ ] License and third-party notices for all tools, models and dependencies.
- [ ] Test matrix across Android versions, game UI types and low-memory devices.
- [ ] Build provenance, dependency pinning, SBOM and vulnerability scan.
- [ ] User documentation and supported-project compatibility matrix.

## Current status

A native Android/Kotlin app scaffold and ZIP project picker are present. The picker now starts a read-only ZIP inventory scan, including bounded values XML parsing. Initial JVM tests cover ZIP inventory and values resource parsing, but neither the Android build nor unit tests have been executed in this environment; Phase 1 and Phase 2 remain in progress and their exit gates are not met. No AI provider, isolated build worker, or APK pipeline has been implemented yet.

## Update log

- 2026-12-30: Added mandatory roadmap execution/status integrity and cohesive batch delivery rules: related code/tests/docs are grouped into one reviewed commit/push; avoid unnecessary tiny commits and unnecessary GitHub Actions workflows.
- 2026-12-30: Started Phase 1 with a native Kotlin Android app scaffold and ZIP project picker; build verification remains pending.
- 2026-12-30: Added a read-only ZIP inventory inspector, basic resource/locale/manifest detection, import-screen scan summary, and initial JVM tests; execution of build/tests remains pending.
- 2026-12-30: Added secure values XML parsing for strings, arrays and plurals, integrated it into ZIP inventory, and expanded JVM test coverage; execution remains pending.
- 2026-12-30: Replaced screen OCR/overlay roadmap with source-first Android game localization, AI glossary translation, validation, and APK build pipeline.
