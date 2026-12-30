# Revanss architecture

## 1. System overview

~~~text
Kotlin Android client
  ├─ Import authorized project (ZIP / workspace / Git source)
  ├─ Project overview and scan report
  ├─ Original-language confirmation
  ├─ Translation review + glossary
  └─ Build history + APK download
          |
          v
Project API / job coordinator
  ├─ Safe archive intake
  ├─ Analyzer job
  ├─ Translation job
  └─ Build job
          |
          +--> Analyzer
          |     ├─ Gradle/module/manifest inventory
          |     ├─ Android resource XML parser
          |     ├─ Kotlin/Java/XML candidate scanner
          |     └─ Stable localization manifest
          |
          +--> AI localization
          |     ├─ Context packer
          |     ├─ Glossary + translation memory
          |     ├─ Provider adapter
          |     └─ Human review queue
          |
          +--> Isolated build worker
                ├─ Apply reversible resource patch
                ├─ Validate XML/placeholders/plurals
                ├─ Android Lint + tests
                ├─ Gradle APK build
                ├─ Sign + verify
                └─ Artifact + report
~~~

## 2. Native client

Use a conventional Android Studio application:
- Kotlin
- XML Views for the first UI (simple, stable native application structure)
- AndroidX AppCompat / Material Components
- Activity Result APIs + Storage Access Framework for file selection
- Coroutines and WorkManager for long-running jobs
- Room for local job metadata, glossary cache and recent projects
- DataStore for preferences
- HTTPS API for remote analysis/build jobs

The client is not a Gradle build environment. It uploads an authorized source archive or connects to a configured self-hosted worker, displays progress, and downloads the output.

## 3. Input contract

MVP input: ZIP containing a complete Android Gradle project, including wrapper files where available.

Validate before extraction:
- maximum compressed and expanded size;
- maximum file count and nesting depth;
- reject absolute paths, .. traversal and unsafe symlinks;
- ignore generated directories such as build/, .gradle/, local caches and secrets;
- detect likely keystore files and warn; never upload them by default;
- require user confirmation that they own or may modify the project.

Later input adapters: Git repository URL with explicit authorization, local desktop workspace, and APK-only experimental inspection.

## 4. Project analyzer output

Produce a stable JSON manifest (schema versioned) containing:
- project ID and content hash;
- modules, Gradle/AGP/Kotlin/SDK metadata;
- manifests and package/application IDs;
- existing locale folders and locale config;
- resource entries with stable IDs, source file, module, key, text, format signature, comments, references and translatable flag;
- hardcoded text candidates with source path, line, matched UI sink/call-site label and confidence;
- detected source locale, evidence and confidence;
- unsupported/uncertain assets;
- analyzer warnings.

Do not make edits during analysis. Analysis and patch application are separate jobs.

## 5. Localization data model

Each translation record should include:
- stable resource ID and source hash;
- source locale and target locale;
- source text and proposed target text;
- module/resource key;
- contextual metadata;
- glossary version and matched terms;
- provider/model and prompt-template version;
- status: proposed, approved, edited, rejected, skipped;
- structural validation results and reviewer timestamp.

Glossary entries support term category, approved Turkish equivalent, preserve-as-is, case/plural guidance and notes. Approved human translations take precedence over AI output.

## 6. Patch engine

- Copy project to an ephemeral working tree.
- Preserve all original files and locales.
- Merge only approved Turkish translations into res/values-tr/.
- Preserve XML comments where possible and produce a clear diff.
- Add/merge locale metadata only after source locale confirmation.
- Never remove an existing locale or replace res/values/.
- Hardcoded code changes are separate reviewed patches, not automatic bulk replacement.
- Save patch manifest and source/target checksums.

## 7. Validation gates

Blocking:
- malformed XML;
- duplicate resource names;
- missing base/default resources;
- placeholder/format signature mismatch;
- invalid plural structure;
- unbalanced markup;
- unresolved build failure;
- invalid or unverifiable APK signature.

Warnings requiring review:
- low-confidence source locale;
- untranslated or uncertain strings;
- long Turkish strings / likely clipping;
- hardcoded UI candidates;
- glossary conflict;
- strings embedded in assets or dynamic server content.

Run Android Lint and project tests in the isolated worker. Generate a machine-readable report and HTML report where available.

## 8. Build worker

Worker image pins:
- JDK compatible with project's Gradle/AGP;
- Android SDK platform/build tools required by project;
- Gradle wrapper policy and dependency cache policy.

Security:
- ephemeral unprivileged worker;
- no host filesystem mounts, Docker socket or production credentials;
- network restricted to approved dependency repositories;
- CPU, RAM, disk, process and wall-time limits;
- no arbitrary shell command API;
- do not execute Gradle init scripts from the host;
- scan plugins/dependencies and record build provenance;
- scrub secrets from logs;
- destroy workspace after configured retention period.

Build sequence:
1. inspect project and compatible toolchain;
2. apply reviewed localization patch;
3. run XML and structural validators;
4. run ./gradlew lint and project tests;
5. run ./gradlew assembleDebug for first installable artifact;
6. if release requested, use an owner-controlled signing key supplied through protected secret injection;
7. verify package metadata and signature;
8. calculate SHA-256 and store artifact/report.

## 9. APK signing and installation UX

Before signing, show:
- package/application ID;
- version name/code;
- source project fingerprint;
- whether original signing key is available;
- whether output can update the currently installed app.

If signing key differs, explain that Android will normally reject an in-place update over the original app. Warn user about uninstall/data-loss implications. Never attempt signature spoofing or bypass.

## 10. API job states

Suggested states:
uploaded → validating → scanning → awaiting_locale_confirmation → extracting → translating → awaiting_review → patching → validating_build → building → signing → verifying → completed

Terminal states:
failed, cancelled, blocked_unsupported, blocked_authorization.

Every state change should include timestamp, progress, warnings and a stable job ID. Long tasks must be resumable and idempotent.

## 11. MVP implementation order

1. Native Kotlin client shell and project ZIP picker.
2. Secure ZIP intake and project structure analyzer.
3. Resource XML parser and scan report.
4. Source locale evidence + confirmation.
5. Turkish translation editor and glossary.
6. Resource patcher and validators.
7. Isolated Gradle build worker.
8. APK delivery and signature report.
9. Hardcoded string refactor assistant.
10. APK-only experimental mode.
