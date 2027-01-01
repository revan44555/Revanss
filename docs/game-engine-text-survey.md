# Game engine text survey

Status: research reference. Not an implementation plan for a specific game.
Purpose: describe where player-facing text lives in Android game packages, how each
engine stores it, and what Revanss can and cannot read today. Use it to choose
adapters, not to assume that every APK has DEX + `resources.arsc` text.

## 1. What the current pipeline reads

| Source in APK | Read today | Used for |
|---|---|---|
| `classes*.dex` | yes, string table only (`DexStringTableInspector`) | hardcoded UI strings, also library strings |
| `resources.arsc` | yes, default configuration only (`ArscResourceTableInspector`) | `values/` strings and plurals |
| `assets/**` | no, only listed and counted (`assetFiles`) | nothing |
| `lib/<abi>/*.so` | no, only ABI names and a warning | nothing |

Any text that lives in assets, native libraries, or a separate engine file is invisible
to the pipeline. A game can look "scanned" while most of its dialogue is missing.

## 2. Where text lives, by engine

Detection hints are file names that can be read from `unzip -l` without extracting.

### Native Android (Java/Kotlin, no engine)
- Text: DEX string constants and `res/values*/strings.xml` compiled into `resources.arsc`.
- Detection: `classes.dex` and `resources.arsc`, no `libunity`, `libapp.so`, `assets/game/`.
- Coverage today: good, but library resources (Firebase, React Native, ExoPlayer, Google
  Play services) are mixed in and must be filtered.

### Unity, IL2CPP (the common mobile build)
- Text: C# string literals are not in DEX. They sit in
  `assets/bin/Data/Managed/Metadata/global-metadata.dat`, and the code is in
  `lib/<abi>/libil2cpp.so`. [source: guardingpearsoftware, dev.moe]
- Localized UI text from the Unity Localization package is stored as String Table assets.
  They are built into bundles or, for the Addressables default path, placed in
  `StreamingAssets` or a remote bundle. [source: docs.unity3d.com Localization, docs.unity.cn]
- Unity also keeps serialized data in `.assets` and `.resS` files (for example
  `resources.assets`, `sharedassets0.assets`). Text in ScriptableObjects and prefabs lives
  there. [source: Unity-Game-Hacking]
- Detection: `lib/*/libil2cpp.so`, `assets/bin/Data/`, `libunity.so`.
- Coverage today: none for C# literals or bundles. DEX scanning sees only the Java side.

### Unity, Mono (older builds)
- Text: `Assembly-CSharp.dll` in `assets/bin/Data/Managed/` (managed DLLs, not DEX).
- Detection: `Managed/*.dll`, `libmono.so`.

### Ren'Py (visual novels, Android)
- Text: `.rpy` source or compiled `.rpyc` in a `game/` folder. On Android the game is
  often packed as `assets/game/` or `assets/x-game/`, and sometimes as an `.rpa` archive.
  [source: GameTranslator-AI, RenPy-Android-Port]
- Many shipped games contain only `.rpyc`, so the source is not readable without
  decompiling. [source: RenLocalizer FAQ]
- Translations are stored as `game/tl/<language>/*.rpy` blocks, with `translate <lang>
  strings:` and `old`/`new` pairs, and ids like `translate <lang> <id>:`. Identifiers must
  match the script, so a generated file must not reorder or rename them. [source: renpy docs,
  argentgames blog]
- Detection: `assets/game/`, `assets/x-game/`, `*.rpa`, `*.rpyc`, `renpy` binaries.
- Coverage today: none.

### Godot 4
- Text: `.tscn`/`.tres` scene resources, and translation catalogs as CSV, PO, or compiled
  `.translation` / `.lcat` files. The CSV importer expects UTF-8 without BOM. [source: Godot docs
  4.4, Godot wiki]
- The project is packed into `.pck`. Godot exports CSV catalogs only if the resource filter
  includes them, otherwise they are missing on Android. [source: Godot forum]
- Detection: `assets/*.pck`, `libgodot_android.so`, `lib/*/libgodot*.so`.
- Coverage today: none.

### Flutter
- Text: Dart string literals compiled into `lib/<abi>/libapp.so` (machine code, but literal
  strings remain readable), and asset files such as `.json` or `.arb` in
  `assets/flutter_assets/`. Android resources (`strings.xml`) are separate. [source: Cobalt,
  Shorebird docs]
- Detection: `lib/*/libflutter.so`, `lib/*/libapp.so`, `assets/flutter_assets/`.
- Coverage today: none for `libapp.so`; `flutter_assets` files are not read.

### RPG Maker MV / MZ (HTML5 wrapped in WebView)
- Text: plain JSON in `www/data/` (MV) or `data/` (MZ). Dialogue is in `Map*.json` as nested
  command arrays, the database is in `Actors.json`, `Items.json`, and so on, and terms and
  title are in `System.json`. [source: RuneTranslate file formats, Hugging Face dataset]
- Detection: `assets/www/data/*.json`, `assets/www/js/rpg_*.js`, `rpgmvp` packed images.
- Coverage today: none. This is the easiest engine to support: plain JSON, no compilation.

### Unreal Engine
- Text: localized strings in `.locres`, cooked `.uasset` files, and `.pak` containers in
  `Content/Paks/`. `_P.pak` files override base content. [source: RuneTranslate]
- Detection: `assets/*.pak`, `*.obb`.
- Coverage today: none. Mobile Unreal packaging is also frequently encrypted.

### Cocos2d-x / Cocos Creator
- Text: JavaScript or Lua scripts, and resource JSON, usually in `assets/`. Not yet verified
  in this survey; treat as a detection-only target until checked against real builds.

## 3. Detection order (for a future engine detector)

Check in this order and stop at the first confident match. Every check is a ZIP listing,
no extraction and no execution:

1. `lib/*/libil2cpp.so` or `assets/bin/Data/` → Unity IL2CPP
2. `assets/game/` or `assets/x-game/` or `*.rpa` → Ren'Py
3. `lib/*/libapp.so` + `assets/flutter_assets/` → Flutter
4. `assets/*.pck` or `libgodot*.so` → Godot
5. `assets/www/data/` or `assets/www/js/rpg_*` → RPG Maker
6. `assets/*.pak` → Unreal
7. otherwise → native Android (current pipeline)

Report the detected engine and the list of text-bearing files it found. If nothing is
readable, report that as unsupported instead of guessing, as the architecture already
requires (`docs/architecture.md`, "unsupported/uncertain assets").

## 4. Generalization rules for the pipeline

- One adapter per format. Each adapter reads the source and yields `(key, source text, context)`.
  Writing back is a separate capability and is not required for the first version.
- Keep identifiers exactly as found. Ren'Py and Godot key their translations by id or by
  source text; changing either breaks the game.
- Placeholder grammar differs per engine (`%1$s` for Android, `[name]` and `{b}` tags for
  Ren'Py, `{name}` for Godot and Unity Smart Strings, `%s` for some engines). The QA gate
  must learn the grammar per adapter. The current gate covers only Android-style `%` and
  brace forms plus `<tags>`.
- Turkish casing, plural forms (Turkish has one CLDR form: `other`) and siz/sen apply to all
  engines. The style guide belongs to the project, not to the adapter.
- Library filtering is engine-specific. Android has Firebase, React Native and ExoPlayer
  strings; Unity has its own packages. Prefix lists are fragile. Prefer a positive list of
  game-owned identifiers where the engine provides one.

## 5. Limits and safety

- Encrypted or packed assets (`.pak` with encryption, Ren'Py `.rpa` with custom keys,
  IL2CPP with obfuscation) must be reported as unsupported, not bypassed. This matches
  `docs/arastirma.md` and the ROADMAP rule against bypassing protections.
- Never run the APK, its scripts, or its native code during analysis.
- Dumping IL2CPP metadata or decompiling `.rpyc` is a reverse-engineering step. Keep it as an
  offline, owner-initiated tool, not a default path in the app, and only for games the user
  owns or is authorized to modify.
- Game text is copyrighted. Do not commit extracted game assets or translated dialogue to
  the repository.

## 6. Open questions

- Which engine the sample game uses. Needs the `unzip -l` listing of the APK.
- Whether Unity String Tables are present as `.asset` files inside bundles (Addressables
  format), which need a dedicated reader.
- Whether Cocos2d-x scripts are plain text or compiled in the target builds.

## Sources

- Unity Localization: String Tables manual (docs.unity3d.com, localization 1.5 and 1.1).
- Unity Localization: custom asset provider, Asset Bundle provider (docs.unity3d.com 6000.7).
- Unity StreamingAssets on Android (discussions.unity.com).
- IL2CPP metadata: guardingpearsoftware.com, dev.moe, 8ksec.io, github.com/gmh5225/awesome-game-security.
- Unity asset files: github.com/Virtual-World-RE/Unity-Game-Hacking.
- Ren'Py translation format: github.com/renpy/renpy (sphinx translation.rst, indepth_translations.rpy).
- Ren'Py on Android, APK layout: github.com/eren-coder07/RenPy-Android-Port,
  github.com/3592679781/GameTranslator-AI, github.com/DrDRR/RenPy-UnAPK,
  pypi.org/project/rpycdec.
- RenLocalizer wiki (github.com/Lord0fTurk/RenLocalizer): .rpyc-only games, TM from tl/.
- Godot localization: docs.godotengine.org 4.4 (importing translations), gettext page,
  github.com/TruelyMostWanted wiki (localization catalogs).
- Godot on Android exports: forum.godotengine.org (CSV not included without filter).
- Flutter: cobalt.io, docs.shorebird.dev, pub.dev/packages/flutter_key_audit,
  dev.to (flutterguard).
- RPG Maker data layout: huggingface.co/datasets/NintenHero/RPG-Maker-MV-Data,
  github.com/XiYueHura/RPGMakerToAndroid.
- Unreal and RPG Maker file formats: github.com/3nginius/RuneTranslatePublic.
