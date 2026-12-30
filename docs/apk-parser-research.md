# APK parser research and implementation decision

## Parser options

### AAPT2
- Official Android build-tools component.
- aapt2 dump badging reads package and manifest information.
- aapt2 dump resources inspects the compiled resource table.
- aapt2 dump xmltree inspects compiled binary XML.
- Best use: trusted CI/build-worker diagnostics and differential test oracle.
- Not the default in-app parser: the SDK ships host executables, not a portable Android library that can simply be invoked by an Android app.

Official reference: https://developer.android.com/tools/aapt2

### ARSCLib
- Java library based on AOSP androidfw/ResourceTypes.h.
- Supports reading/writing resources.arsc and compiled binary XML.
- Project states that it runs on Java-supported platforms including Android.
- Apache-2.0 license; Maven Central release io.github.reandroid:ARSCLib:1.4.0.
- Best candidate for the next native resource-table implementation, subject to compatibility, memory, malformed-input, and regression testing. Do not adopt dynamic + dependency versions.

References:
- https://github.com/REAndroid/ARSCLib
- https://central.sonatype.com/artifact/io.github.reandroid/ARSCLib/1.4.0

### apk-parser
- Java library with binary XML, APK metadata, DEX class and signing-info helpers.
- Maven Central net.dongliu:apk-parser:2.6.10 dates to 2019.
- Too old to select as the core parser without a substantial compatibility and security audit. It may still be useful as a comparison oracle for older APK samples.

References:
- https://github.com/hsiafan/apk-parser
- https://central.sonatype.com/artifact/net.dongliu/apk-parser

### Apktool
- Strong reference implementation for decoding compiled resources, manifests and XML to readable source form.
- Better suited as a desktop/CI comparison tool than a dependency inside the native Android client.
- Use it to build a fixture corpus and compare decoded output against Revanss.

Reference: https://apktool.org/docs/the-basics/intro/

## XML interchange parser decision

The TMX and XLIFF codecs use a bounded pull-style event facade backed by the platform SAX parser. This avoids shipping KXML's `org.xmlpull.v1` classes alongside ARSCLib, which already contains those classes and caused duplicate-class failures during D8 packaging.

Security and Android compatibility constraints:
- Read at most 10 MiB of XML characters before parsing.
- Reject DOCTYPE declarations before the SAX parser sees the document.
- Disable external general and parameter entities and reject external entity resolution.
- Bound structural events, nesting depth, total text, per-element attributes and total attributes.
- Preserve namespace URI/local-name data; CDATA is treated as ordinary text.
- The XML writer validates XML 1.0 code points, escapes text/attributes, and prevents namespace-prefix collisions.
- Android's SAX implementation is Expat-backed and does not expose every Xerces/JAXP feature. Do not require unsupported `FEATURE_SECURE_PROCESSING` or Xerces-only DOCTYPE toggles on Android; use supported entity features plus the explicit pre-parse DOCTYPE gate.

References:
- https://android.googlesource.com/platform/libcore/+/master/luni/src/main/java/org/apache/harmony/xml/ExpatReader.java
- https://developer.android.com/reference/javax/xml/parsers/SAXParserFactory
- https://cheatsheetseries.owasp.org/cheatsheets/XML_External_Entity_Prevention_Cheat_Sheet.html

## DEX string-table reader decision

DEX is a structured binary format. The string table consists of a fixed-width `string_ids` section whose entries point to variable-length `string_data_item` records in the data section. Each string-data record begins with a ULEB128 UTF-16 code-unit count and stores null-terminated Modified UTF-8 (MUTF-8).

The first in-app implementation is a small native read-only parser rather than an immediate dexlib2 dependency:
- Supports DEX versions 035 and 037–040; DEX 041 container format and reverse-endian files are rejected explicitly.
- Reads only the header, string_ids table and referenced string_data items.
- Validates file/header sizes, table/data bounds, offsets, ULEB128 values, MUTF-8 sequences and declared UTF-16 lengths.
- Bounds each DEX to 32 MiB, APK-wide DEX scan input to 64 MiB, APK-wide strings to 500,000 and decoded text to 4 MiB.
- Does not parse instructions, infer method usage, execute bytecode or modify DEX.
- String IDs include descriptors, method names, debug metadata and technical constants, not only player-visible text. Context attribution and candidate classification are a separate next step.

For future method-level usage context, the Google-maintained smali fork publishes `com.android.tools.smali:smali-dexlib2` through Google Maven. The older `org.smali:dexlib2:2.5.2` artifact is from 2021. The Google fork changed package namespaces and continues to release updates, but its dependency graph must be audited before adoption; the 3.0.10 artifact currently brings Guava 31.1-android, so do not add it without reviewing and overriding vulnerable transitive versions.

References:
- https://source.android.com/docs/core/runtime/dex-format
- https://github.com/google/smali
- https://mvnrepository.com/artifact/com.android.tools.smali/smali-dexlib2/3.0.10
- https://mvnrepository.com/artifact/org.smali/dexlib2/2.5.2

## Resource-table complexity that the implementation must handle

resources.arsc is a chunked little-endian binary format, not a flat string list. A complete parser needs to account for:
- Table header and global value string pool.
- One or more package blocks, package IDs, type/key string pools.
- Type-spec and type chunks with configuration-qualified variants.
- Dense, sparse and compact entry-offset encodings.
- Simple scalar values and complex map entries.
- Configuration-aware scalar and complex string-reference resolution.
- String references, resource references, dynamic references and staged aliases.
- Locale, region, script, density, SDK, orientation and other configuration qualifiers.
- Plurals and arrays as complex map entries rather than ordinary scalar strings.
- Unknown chunks and newer format extensions, which must be preserved or reported, never silently discarded.

AOSP structure reference: https://android.googlesource.com/platform/frameworks/base/+/master/libs/androidfw/include/androidfw/ResourceTypes.h

## Recommended implementation contract

Keep the archive reader independent from the resource parser. The parser receives a bounded byte array or bounded stream for one named entry and returns immutable records:

- Resource ID and package ID.
- Resource type and entry name, if available.
- Configuration qualifier and locale.
- Value kind (string, reference, integer, boolean, complex map, unsupported).
- Raw and resolved text where safe and available.
- Original source path and stable provenance.
- translatable, formatted, markup and placeholder metadata when the source XML provides it.
- Explicit warnings for unresolved references, obfuscated names, unsupported chunks and truncated input.

Do not infer a resource's translatability from its type alone. string resources may be technical identifiers; layouts and menus can contain UI text; arrays/plurals need structural preservation.

## Security requirements before enabling a third-party parser

- Parse only after ZIP entry and expanded-size checks.
- Set hard limits for table bytes, chunk count, package count, string count, resource count and total decoded characters.
- Check every chunk boundary and offset before handing buffers to parser code.
- Treat library exceptions as per-entry parse failures, not app crashes.
- Fuzz malformed tables and binary XML; include real APK fixtures from multiple Android build eras.
- Compare results against AAPT2 and Apktool, recording differences.
- Never run the APK, its DEX, native libraries, embedded scripts or Gradle content during analysis.
- Keep the parser read-only until the separate reversible patching milestone.

## Split package policy

A single APK may be a base APK or a configuration/feature split. A .apks file is a bundletool ZIP containing a table of contents and multiple APKs; it is not itself a directly installable APK. Initial APK intake should identify split metadata and warn when required splits are absent. Add .apks / split-set import as a separate milestone after single-APK analysis is stable.

Bundletool reference: https://developer.android.com/tools/bundletool
