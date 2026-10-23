# Parkinson’s Tracker — Android 0.12

Voice-first medication and symptom logging, extending the verified native Android WebRTC voice prototype.

## Implemented
- Required-field validation is shared by draft tool results, the review form, and saving. Medication requires name, reported dose amount and reported time; symptoms require description and reported time. Missing fields produce one next question and disable Save until complete.
- Explicit second-dose references can link a new draft to an existing saved medication entry. Only the medication name is reused by default; dose amount requires a fresh report or explicit same-dose confirmation. Old time and original history entry are preserved.
- Saved receipts display readable summaries; legacy raw JSON save receipts are also converted for display.
- Corrections can omit kind when a draft is open; failed validation leaves existing draft values unchanged. Tool calls execute only from completed responses.
- Native, selectable scrolling conversation text, retained with the encrypted records across restarts (last 200 completed lines).
- User transcription enabled; longer 1.8-second pauses before ending a speech turn.
- Existing draft, ten recent saved entries and twelve recent conversation lines supplied to new voice sessions.
- Tool calls handled on completed function arguments with response-completion fallback and call-ID deduplication.
- Visible draft/error messages and an app-generated save receipt after local storage succeeds.
- Large buttons for talking, medication logging, symptom logging, stopping, and history.
- Agent prepares an editable draft through `prepare_entry`; user can correct fields by voice or touch.
- Only the user’s Save action confirms a draft into history. Preparing a draft does not confirm an entry.
- Drafts, remembered name, and history persist as an AES-GCM encrypted AtomicFile under `noBackupFilesDir`, using a separate Android Keystore key. No cloud record sync or backup.
- Review and edit saved entries. App-private data survives an in-place update; uninstalling removes it.
- Existing encrypted access-token storage and native WebRTC audio path retained.
- One short question at a time; no unsupported reminder promises or medication-change recommendations.

Voice conversation and entry context are processed by the existing OpenAI-backed session service. Device-local storage is not an offline voice service. This is a test prototype, not a clinical system.

## Build
GitHub Actions builds and verifies the release APK using the existing persistent signing configuration. Application ID is unchanged; versionCode is 12 and versionName is 0.12. Install as an update without uninstalling.

## Required Fold 6 acceptance checks
1. Update from 0.8; existing access token still works without re-entry.
2. Hear the greeting; report a fictional medication, dose, and time. Verify that the agent fills the correct fields and describes them as a draft.
3. Correct the dose by voice, then correct another field by touch. Verify the displayed values before Save.
4. Save and verify history contains one entry. Close/reopen; verify values remain. Edit the entry and confirm history is updated without duplication.
5. Create a symptom draft, leave without saving, reopen, and verify the draft is retained separately from history.
6. Ask for a reminder; verify the assistant explains reminders are unavailable and does not claim an alarm exists.
7. Deny microphone permission or interrupt the network; verify saved history remains accessible.
8. Pause within a sentence; verify it is captured as one turn. Stop/restart and reopen the app: transcript and draft must remain visible.
9. Confirm a tool call produces one draft update, without duplicate entries or repeated continuation responses.
10. Report symptoms without a time. Verify the form identifies time as missing, Save is disabled, and the assistant asks when rather than offering Save. Report 'today' and verify it records day-level wording without inventing a clock time.
11. Report a second dose using an earlier medication as an explicit reference. Verify a new draft ID, correct medication, no copied time, and no copied amount until explicitly confirmed. Save and verify both doses remain in history.
12. Read a saved receipt and retained legacy conversation: readable summaries must appear instead of raw record JSON.

Scheduled doses, actual dose times, and entry creation times must remain distinct in the next reminder milestone. Reminders are not implemented in 0.12.

Compilation and APK signature verification do not establish that these device acceptance checks passed. Usage measurement and pricing are a subsequent milestone. iOS has not been updated by this Android change.

