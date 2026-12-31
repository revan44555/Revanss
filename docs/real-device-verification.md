# Real-device verification checklist

Global open gate: no emulator/KVM is available in the build sandbox, so every UI
and network flow below must be verified on a physical device or emulator by the
project owner. minSdk is 24 (Android 7.0+).

## Prerequisites

- A device or emulator running Android 7.0 or later.
- An OpenRouter API key (https://openrouter.ai/keys) and a free model id, for
  example `nvidia/nemotron-3.5-lightning:free` or `openrouter/free`.
- A sample APK to inspect (use an app you own or are authorized to test).

## Test cases

### 1. APK import and scan

1. Open the app and tap **Add APK file**.
2. Select a valid APK: the archive, metadata, resources and report steps turn
   green and a summary appears.
3. Select a non-APK file: a persistent red error stays until another file is
   selected.
4. Rotate the device during a scan: the WorkManager job continues and the
   result is restored.

### 2. Translation memory

1. Open **Translation memory**, add a segment as draft.
2. Edit it, then approve, reject and delete it; each action updates the list.
3. **Find approved matches** returns only approved segments.
4. Import and export TMX/XLIFF round-trip keeps segments intact.

### 3. Glossary

1. Open **Glossary**, add a term as draft, then approve it.
2. Forbidden variants and preserve-as-is are stored and shown on the card.
3. Terms are listed per locale pair; delete works.

### 4. BYOK provider settings

1. Open **AI provider settings** from the main screen.
2. Paste an OpenRouter key and a model id, tap **Save settings**: the key field
   clears and the status shows `Key stored`.
3. Tap **Test translation**: the result shows a Turkish translation of "Hello".
   The call goes directly from the device to OpenRouter.
4. Tap **Delete stored key**: the status returns to empty.

### 5. AI translation of drafts

1. In **Translation memory**, create drafts with blank target text.
2. Tap **Translate blank drafts with AI provider**.
3. Translated targets appear as drafts with `PROVIDER:openrouter/...`
   provenance; failed items are reported in the message.
4. Approve the reviewed drafts; they become available for patch planning.

### 6. Turkish patch export

1. Inspect an APK, confirm the source language when asked.
2. **Prepare Turkish patch** plans translations from approved TM segments.
3. **Export Turkish resources** opens a folder picker: choose a folder and all
   files (values-tr, locale_config.xml, patch metadata and backups) are written
   into it in one go; existing files with the same names are overwritten.
4. The original APK and default locale files remain untouched.

### 7. Redesigned UI and settings

1. Main screen: the header gear icon opens Settings; TM and Glossary actions
   sit side by side; patch actions are grouped in one card with a clear
   primary (accent) export button versus secondary buttons.
2. Settings: save a project name; switch the provider radio between OpenRouter
   and NVIDIA (the model field must clear on switch); tap **Models** to fetch
   the catalog, type in the search field to filter, and pick a model — the
   model field fills with the chosen id.
3. Visual check: cards, typography tokens and button hierarchy render
   correctly in the dark theme on your device and screen size.

## Security notes

- The API key is encrypted with Android Keystore AES/GCM; the raw key is never
  written to preferences, logs or exports.
- Translation requests send source strings to the selected provider only when
  you explicitly run a translation or a test.
- Free OpenRouter models may be rate-limited; retry from the app uses bounded
  retries with caching.
