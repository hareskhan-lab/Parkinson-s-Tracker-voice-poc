# Parkinson’s Tracker — Android 0.9

Voice-first medication and symptom logging, extending the verified native Android WebRTC voice prototype.

## Implemented
- Large buttons for talking, medication logging, symptom logging, stopping, and history.
- Agent prepares an editable draft through `prepare_entry`; user can correct fields by voice or touch.
- Only the user’s Save action confirms a draft into history. Preparing a draft does not confirm an entry.
- Drafts, remembered name, and history persist as an AES-GCM encrypted AtomicFile under `noBackupFilesDir`, using a separate Android Keystore key. No cloud record sync or backup.
- Review and edit saved entries. App-private data survives an in-place update; uninstalling removes it.
- Existing encrypted access-token storage and native WebRTC audio path retained.
- One short question at a time; no unsupported reminder promises or medication-change recommendations.

Voice conversation and entry context are processed by the existing OpenAI-backed session service. Device-local storage is not an offline voice service. This is a test prototype, not a clinical system.

## Build
GitHub Actions builds and verifies the release APK using the existing persistent signing configuration. Application ID is unchanged; versionCode is 9 and versionName is 0.9. Install as an update without uninstalling.

## Required Fold 6 acceptance checks
1. Update from 0.8; existing access token still works without re-entry.
2. Hear the greeting; report a fictional medication, dose, and time. Verify that the agent fills the correct fields and describes them as a draft.
3. Correct the dose by voice, then correct another field by touch. Verify the displayed values before Save.
4. Save and verify history contains one entry. Close/reopen; verify values remain. Edit the entry and confirm history is updated without duplication.
5. Create a symptom draft, leave without saving, reopen, and verify the draft is retained separately from history.
6. Ask for a reminder; verify the assistant explains reminders are unavailable and does not claim an alarm exists.
7. Deny microphone permission or interrupt the network; verify saved history remains accessible.

Compilation and APK signature verification do not establish that these device acceptance checks passed. Usage measurement and pricing are a subsequent milestone. iOS has not been updated by this Android change.
