# Revanss

<div align="center">

**Localize Android games. Preserve the original. Ship a Turkish build.**

A source-first workbench for inspecting Android projects, preparing context-aware translations, validating resources, and producing a localized APK.

[![Platform](https://img.shields.io/badge/platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/) [![Language](https://img.shields.io/badge/language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/) [![Status](https://img.shields.io/badge/status-in%20development-f0b44d?style=flat-square)](ROADMAP.md)

</div>

---

## The workflow

```mermaid
flowchart LR
    A[Android project] --> B[Inspect]
    B --> C[Find text]
    C --> D[Translate with context]
    D --> E[Validate]
    E --> F[Build APK]
```

## What Revanss is building

| | Capability |
|---|---|
| **01 · Import** | Open an authorized Android Gradle project from a ZIP. |
| **02 · Analyze** | Inspect modules, manifests, resources, locales, and source files. |
| **03 · Understand** | Detect the original language and collect translation context. |
| **04 · Localize** | Prepare Turkish resources with a game-specific glossary and translation memory. |
| **05 · Verify** | Check placeholders, XML, plurals, missing keys, and layout risks. |
| **06 · Deliver** | Build a signed APK with a clear change and validation report. |

## Current build

<sub>Implementation is incremental. The roadmap is the source of truth.</sub>

- **Native client:** Kotlin Android app scaffold with a ZIP project picker.
- **Project inspection:** read-only ZIP inventory with path and size limits.
- **Resource parsing:** secure parsing for strings, string arrays, integer arrays, and plurals, including inline markup tag sequences.
- **Resource QA:** first-pass checks for locale key coverage, duplicate and empty resources, printf/ICU placeholders, markup parity, and plural quantity categories; findings appear in the scan summary.
- **Hardcoded text discovery:** first-pass scanner for common XML/Kotlin/Java UI text sinks, including positional and named Compose `Text`/`BasicText` arguments, with bounded source scanning, confidence labels, and heuristic translatable/protected/technical/duplicate/uncertain classifications.
- **Scan manifest:** deterministic resource/source-string IDs and a versioned JSON manifest are generated from each inspection; locale variants of the same logical resource share an ID. The Android client can export the manifest through the system document picker.
- **Verification:** Android CI runs on every push to `main` and remains manually dispatchable. The latest workflow result is available in GitHub Actions; CI includes unit tests and debug APK assembly.

<sub>Phase 1 and Phase 2 are in progress. Their exit gates have not been met.</sub>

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
Project ingestion & deterministic analysis
        │
        ▼
Translation provider + game glossary
        │
        ▼
Turkish resource integration & QA
        │
        ▼
Isolated Android build worker
        │
        ▼
APK · localization diff · validation report
```

## Scope and safety

Revanss is intended for projects you own or are authorized to modify. It will not bypass DRM, anti-cheat, anti-tamper, licensing, or integrity checks.

The primary input is an Android source project. APK-only mode is a later, restricted best-effort feature. A rebuilt APK normally needs the original signing key to update an existing installation.

## Project map

- [Roadmap & implementation status](ROADMAP.md)
- [Technical research](docs/arastirma.md)
- [Architecture](docs/architecture.md)

---

<div align="center"><sub>Built carefully. One verified step at a time.</sub></div>
