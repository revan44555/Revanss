# Revanss

<div align="center">

**Localize Android games. Preserve the original. Ship a Turkish build.**

An APK-first workbench for inspecting Android games, preparing context-aware translations, validating resources, and planning a safe Turkish localization. Rebuild and signing are intentionally the final stage.

[![Platform](https://img.shields.io/badge/platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/) [![Language](https://img.shields.io/badge/language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/) [![Status](https://img.shields.io/badge/status-in%20development-f0b44d?style=flat-square)](ROADMAP.md)

</div>

---

## The workflow

```mermaid
flowchart LR
    A[Game APK] --> B[Inspect safely]
    B --> C[Discover resources and text]
    C --> D[Translate with context]
    D --> E[Review and validate]
    E --> F[Patch plan]
    F --> G[Rebuild APK last]
```

## What Revanss is building

| | Capability |
|---|---|
| **01 · Import** | Open an authorized Android game APK. Source-project ZIP remains an optional compatibility input. |
| **02 · Analyze** | Inventory APK entries, manifest/resource-table presence, DEX files, native ABIs, and assets. |
| **03 · Understand** | Detect the original language and collect translation context. |
| **04 · Localize** | Prepare Turkish resources with a game-specific glossary and translation memory. |
| **05 · Verify** | Check placeholders, XML, plurals, missing keys, and layout risks. |
| **06 · Deliver** | Produce a reversible patch plan and validation report; APK rebuild/signing comes last. |

## Current build

<sub>Implementation is incremental. The roadmap is the source of truth.</sub>

- **Native client:** Kotlin Android app with a primary APK picker and a secondary source-project ZIP picker.
- **APK intake:** bounded, read-only streaming inventory with SHA-256, duplicate/path checks, entry and expanded-size limits, DEX/native/assets inventory, and cancellation support. No extraction or patching occurs in this first stage.
- **APK metadata:** bounded AndroidManifest.xml and resources.arsc inspection, plus DEX string extraction for supported DEX versions. Reconstruction remains best-effort.
- **Project inspection:** read-only ZIP inventory with path and size limits. The earlier ZIP sample was an old project and has been discarded; it is not a current validation fixture. ZIP support remains a secondary compatibility path.
- **Resource parsing:** bounded XML parsing for strings, string arrays, integer arrays, and plurals, including inline markup tag sequences. Android parser-feature compatibility still needs device verification.
- **Resource QA:** configuration-aware first-pass checks for locale key coverage, duplicate and empty resources, printf/ICU placeholders, markup parity, and plural quantity categories; findings appear in the scan summary.
- **Hardcoded text discovery:** first-pass scanner for common XML/Kotlin/Java UI text sinks, including positional and named Compose `Text`/`BasicText` arguments, with bounded source scanning, confidence labels, and heuristic translatable/protected/technical/duplicate/uncertain classifications.
- **Scan manifest:** deterministic resource/source-string IDs and a versioned JSON manifest are generated from each inspection; locale variants of the same logical resource share an ID. The Android client can export the manifest through the system document picker.
- **Translation memory:** on-device Room storage, scan import, review actions, and TMX/XLIFF interchange are present. Draft editing and TM query/validation alignment remain follow-ups.
- **Verification:** the Android workflow defines JVM tests, Android Lint, and debug APK assembly for pushes to `main`, pull requests targeting `main`, and manual dispatch. Local Java/Gradle were unavailable in this review, and current-head Actions verification was not confirmed.

<sub>Static code-review snapshot: `3eee821`. Phase 1 and Phase 2 exit gates have not been verified. See [Current status](ROADMAP.md#current-status) for code-level findings and follow-ups.</sub>

## Design principles

- **Preserve first.** The original locale and source files are never silently overwritten.
- **Reviewable AI.** Suggestions remain editable; deterministic checks gate delivery.
- **Safe by design.** Uploaded projects are untrusted input and builds belong in an isolated worker.
- **Honest compatibility.** APK-only reconstruction is experimental and cannot restore an exact original source project.

## Architecture

```text
Native Android client
        │
        ▼
APK intake and deterministic inspection
        │
        ▼
Resource / DEX / asset discovery
        │
        ▼
Translation Memory + glossary + review
        │
        ▼
Turkish resource patch plan + QA
        │
        ▼
Isolated rebuild and signing worker (final phase)
        │
        ▼
APK · localization diff · validation report
```

## Scope and safety

Revanss is intended for projects you own or are authorized to modify. It will not bypass DRM, anti-cheat, anti-tamper, licensing, or integrity checks.

The primary input is an Android game APK. Source-project ZIP import remains available as a secondary compatibility path; the earlier ZIP sample was an old project and has been discarded, so it is not a current validation fixture. APK resource reconstruction is best-effort and must report unsupported structures instead of guessing. Rebuild/signing is deferred until inspection, translation review, and patch validation are complete. A rebuilt APK normally needs the original signing key to update an existing installation.

## Project map

- [Roadmap & implementation status](ROADMAP.md)
- [Technical research](docs/arastirma.md)
- [Architecture](docs/architecture.md)

---

<div align="center"><sub>Built carefully. One verified step at a time.</sub></div>
