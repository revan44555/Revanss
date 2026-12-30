# Revanss

**Revanss is an AI-assisted Android game localization workbench.** It opens an authorized Android/Kotlin source project, audits its text, detects the original language, adds Turkish as an additional locale without replacing the original, proposes context-aware glossary translations, validates the result, and builds a new APK.

> Product direction (30 Dec 2026): source-first localization and APK generation. The previous live-screen OCR/overlay translator is no longer the product roadmap.

## What it should do

1. Open an Android Gradle source project from ZIP, workspace, or connected Git repository.
2. Inspect modules, manifests, Gradle configuration, resource folders, and source files.
3. Detect the original/default language from project metadata and existing resources; use language identification as supporting evidence and ask for confirmation when uncertain.
4. Inventory localizable text: Android string resources, arrays, plurals, Compose/UI literals, XML attributes, and selected structured assets.
5. Let AI translate with game context, a persistent glossary, protected names/terms, and translation memory.
6. Add res/values-tr/strings.xml and related Turkish resources while preserving original values/ resources and all existing locales.
7. Validate placeholders, XML, plurals, formatting, missing keys, layout length, and Android Lint results.
8. Build and sign an installable APK; return the artifact and a report of changes, warnings, and build logs.

## Important boundaries

- Source project is the supported primary input. Kotlin/Java literals and text embedded in images, audio, native libraries, remote content, or game engines need separate handling; they cannot all be safely converted into Android string resources automatically.
- APK-only input is a restricted, best-effort route. JADX can produce approximate Java from DEX and explicitly warns that it cannot decompile every app completely. Apktool can decode/rebuild resources and smali, but this is not restoration of the original Kotlin source or Gradle project.
- Rebuilding an APK changes its signing identity unless the owner supplies the original signing key. A differently signed APK generally cannot update the original installed app in place.
- Only process projects/APKs the user owns or is authorized to modify. Do not bypass DRM, anti-tamper, anti-cheat, license checks, or online integrity controls.
- Arbitrary Gradle builds must run in an isolated build worker, not inside the Android client app. Uploaded Gradle projects can execute build scripts and must be treated as untrusted input.

## Architecture

- **Client:** classic native Android app, Kotlin, XML Views, AndroidX, coroutines, WorkManager, Storage Access Framework.
- **Project analyzer:** deterministic parsers for Gradle, AndroidManifest.xml, resource XML, and source inventory; Android Lint plus targeted static analysis.
- **AI localization:** provider-neutral translation interface, context bundles, glossary, translation memory, human review.
- **Build worker:** isolated Linux/Android SDK/JDK/Gradle environment; executes approved build tasks, tests, signs, and packages APKs.
- **Output:** APK + localization diff + validation report + build log.

See:
- [Roadmap](ROADMAP.md)
- [Technical research and sources](docs/arastirma.md)
- [Architecture and pipeline](docs/architecture.md)

## MVP acceptance criteria

- Open a small, authorized Kotlin Android Gradle project.
- Detect and display the original locale with confidence and evidence.
- Extract all supported strings.xml, string-array, and plurals entries.
- Generate Turkish translations in a separate values-tr resource set; original text remains unchanged unless the user explicitly approves a refactor.
- Preserve placeholders, formatting tokens, XML escaping, comments, and translatable=false entries.
- Run resource validation, Android Lint, and a Gradle build.
- Produce a signed APK and a report. The report must distinguish translated, skipped, uncertain, and manually-review-required strings.

## Status

This repository currently contains planning and research documents. The product direction has been redesigned; the Kotlin client, analyzer, AI pipeline, and build worker have not yet been implemented.
