# APK-first pipeline

## Product decision
APK is the primary input. Android Gradle project ZIP import remains a separate compatibility path.

The first milestone is inspection and localization planning, not APK rebuilding. Rebuild and signing are deliberately the final product phase.

## Execution split
- Android client: Storage Access Framework intake, streaming archive inventory, metadata display, cancellation, translation review, local persistence, and reports.
- GitHub Actions: build and test the Revanss Android application from trusted repository source. Run JVM tests, Android Lint, and assemble the app. Publish its debug APK as a CI artifact when required.
- Later isolated worker: process user game APKs only when remote processing is needed. Do not use a general-purpose Actions runner to execute arbitrary uploaded game code or Gradle scripts. Untrusted processing requires resource limits, no secrets, no privileged access, and explicit artifact retention/deletion.

## APK-first milestones
1. Intake and archive safety: accept one APK; stream without extraction; enforce entry count, per-entry and total expanded-size limits; reject absolute/traversal/backslash/NUL/duplicate paths; inventory manifest, resources, DEX, native libraries and assets; compute SHA-256; report partial inputs honestly.
2. Android metadata: decode binary AndroidManifest.xml and resources.arsc; record package, version, SDK levels, split name, label and signing certificate. The first bounded binary-XML parser now extracts package/split/version, SDK declarations, application label literals/resource references, and permission names. Resource references remain unresolved until the resource-table phase.
3. Resource discovery: a read-only ARSCLib 1.4.0 adapter inventories resource IDs, package/type/name, configuration-qualified variants, scalar and complex strings, configuration-aware resolved references, raw map keys, plural quantity names and array item indices. Each value is paired with its own configuration. Resource parsing checks cancellation between entries and map values; ARSCLib's internal table read itself remains non-interruptible. TMX/XLIFF import uses a bounded SAX-backed event reader instead of KXML, avoiding duplicate XmlPull classes. DTDs and external entities are rejected; input size, nesting, event count, text and attribute counts are bounded. Full arrays/plurals round-trip, binary XML (layouts, menus and XML resources), and differential tests against AAPT2/Apktool remain open (see docs/apk-parser-research.md).
4. DEX and asset discovery: the native read-only DEX string-table reader is integrated into APK intake. It decodes MUTF-8 strings from DEX 035 and 037–040 under per-file and APK-wide byte/string/character budgets, and reports strings by DEX path. DEX 041 containers, method/class usage context, UI-string classification and known-format asset adapters remain open. No DEX instructions are executed or rewritten.
5. Translation and review: reuse Translation Memory and glossary; keep stable IDs and source fingerprints; require human approval; preserve original locale and emit reversible patch manifest.
6. Patch validation: validate XML, references, placeholders, markup, plural categories and locale fallback; compare resource IDs; produce dry-run diff.
7. APK rebuild and delivery — last: add an isolated rebuild worker only after previous phases are stable; align, sign, verify package metadata/certificate and checksums. Never silently replace original certificate.

## Safety boundaries
Never bypass DRM, anti-cheat, anti-tamper, licensing or integrity protections. Do not rewrite native libraries or DEX in the MVP. Unsupported split packages, protected games, encrypted assets and native incompatibilities must be explicit blockers, not guessed around.

## GitHub Actions policy
Actions is appropriate for building Revanss from trusted repository source. It is not the default runtime for uploaded game APK processing. Never expose signing keys or provider secrets to workflows processing untrusted files.

## First milestone acceptance criteria
- Valid APK inventory completes without extraction.
- Binary AndroidManifest.xml metadata is decoded with explicit size/chunk/string/attribute bounds; UTF-8 and UTF-16 string pools are covered by JVM tests.
- SHA-256 is deterministic.
- Duplicate and unsafe entry names are rejected.
- Entry-count and expanded-size limits stop processing predictably.
- DEX, native ABI, manifest and resource-table presence are reported; supported DEX string tables are decoded within configured budgets.
- Missing core entries produce explicit warnings.
- Cancellation is checked during streaming.
- JVM tests cover normal, malformed, adversarial and limit cases.
