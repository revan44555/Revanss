# Real-device verification checklist

Global open gate: no emulator/KVM is available in the build sandbox, so every UI
and network flow below must be verified on a physical device or emulator by the
project owner. minSdk is 24 (Android 7.0+).

## Prerequisites

- A device or emulator running Android 7.0 or later.
- An OpenRouter API key (https://openrouter.ai/keys) and, optionally, an NVIDIA
  API key from NVIDIA Build. Use model IDs from the selected provider catalog.
- A sample APK to inspect (use an app you own or are authorized to test).

## Test cases

### 1. APK import and scan

1. Open the app and tap **Add APK file**.
2. Select a valid APK: the archive, metadata, resources and report steps turn
   green and a summary appears. The compact scan log opens automatically and
   updates each step with ✓, ▶ or ○; **Open scan log** reopens it after closing.
3. Select a non-APK file: a persistent red error stays until another file is
   selected, and the scan log reopens with the failed step and error message.
4. Rotate the device during a scan with the log open: the WorkManager job
   continues, the selected APK and step visibility are restored, the result is
   restored while the process remains alive, and the log window is restored by
   DialogFragment. Rotate again after preparing a patch: pending export files,
   the loaded values XML and the patch summary remain available. After process
   death, one bounded recovery scan is attempted with the persisted APK URI;
   if permission or the result cannot be restored, scan the APK again.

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
2. Paste an OpenRouter key and a model id: the status shows unsaved changes.
   Tap **Save settings**: the masked key field remains populated and the status
   shows `Key stored`, including when the entered values had surrounding
   whitespace.
3. Tap **Test translation**: the result shows a Turkish translation of "Hello".
   The call goes directly from the device to the selected provider.
4. Switch to NVIDIA and save a separate NVIDIA key/model. Switch back: each
   provider's saved key and model are restored independently.
5. Tap **Delete stored key**: only the selected provider's key is removed.

### 5. AI translation of drafts

1. In **Translation memory**, create drafts with blank target text.
2. Tap **Translate blank drafts with AI provider**.
3. Translated targets appear as drafts with `PROVIDER:openrouter/...`
   provenance; failed items are reported in the message.
4. Approve the reviewed drafts; they become available for patch planning.

### 6. Turkish patch export

1. Inspect an APK, confirm the source language when asked. Blank or invalid
   input keeps the dialog open with an error; rotating with it open restores
   the typed value. TM import also asks for confirmation instead of assuming
   English.
2. **Prepare Turkish patch** plans translations from approved TM segments.
   Rotate after preparation: pending export files and the summary remain.
3. **Export Turkish resources** opens a folder picker: choose a folder and all
   files (values-tr, locale_config.xml, patch metadata and backups) are written
   into it in one go; existing files with the same names are overwritten.
4. The original APK and default locale files remain untouched.

### 7. Redesigned UI and settings

1. Main screen: the header gear icon opens Settings; TM and Glossary actions
   sit side by side; patch actions are grouped in one card with a clear
   primary (accent) export button versus secondary buttons.
2. Settings: save a project name; switch the provider radio between OpenRouter
   and NVIDIA. Each provider keeps its own model. Tap **Models** to fetch the
   catalog, type in the search field to filter, and pick a model — the model
   field fills with the chosen id. Rotate with the picker open; its search text
   and dialog are restored without duplication. OpenRouter filters the chat
   endpoint; NVIDIA uses the official LLM API catalog, normalizes display IDs
   such as `thinking machines / inkling` to `thinkingmachines/inkling`, and
   excludes task-specific non-chat entries. Manual model IDs can be checked
   with **Test translation**.
3. Visual check: cards, typography tokens and button hierarchy render
   correctly in the dark theme on your device and screen size.

## Security notes

- Each provider's API key is encrypted with Android Keystore AES/GCM under a
  provider-specific storage key; raw keys are never written to preferences,
  logs or exports. NVIDIA catalog requests go only to the official documentation
  host and never include the API key.
- The provider status distinguishes saved configuration from unsaved edits;
  install the latest APK before testing a saved key/model flow.
- Translation requests send source strings to the selected provider only when
  you explicitly run a translation or a test.
- Free OpenRouter models may be rate-limited; retry from the app uses bounded
  retries with caching.
