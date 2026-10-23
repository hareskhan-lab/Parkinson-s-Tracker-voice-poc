# Parkinson’s Tracker — Android 0.13

A native voice-first tracker with a dark, high-contrast Home / Medications / History / Assistant interface.

## Implemented
- One-time, encrypted medication profiles: confirmed name, strength, amount per dose, frequency, and optional planned clock times.
- Combination strengths remain separate from amount taken. For example, `70-280 mg` is retained and represented as two ingredient strengths; `2 capsules` is a separate value.
- A US reference catalog of 29 brand/formulation names with generic names, based on APDA. Crexont’s four strength choices are sourced from its DailyMed label. This is a reference catalog, not a claim of worldwide completeness or current product availability. Other strengths and unlisted medications accept manual entry. No dosing recommendations are generated.
- Subsequent dose drafts use saved profiles, needing the reported actual time rather than asking for strength, amount and frequency again. A reported one-dose exception does not change setup. Each saved dose snapshots the profile’s strength, amount and version.
- Real voice tools for saving the current reviewed draft and discarding a specifically confirmed draft. Saving requires explicit confirmation, current draft ID and current draft version; only successful storage permits a saved confirmation.
- Different draft types are parked and restored when switching between symptoms, doses and setup. Switching does not authorize discarding work.
- Home shows explicitly configured planned times. Planned times and actual reported times are separate; a scheduled occurrence is only shown taken when a saved dose is explicitly linked to it. No nearest-time inference or silent taken status.
- Readable conversation receipts, editable history, retained native WebRTC voice capture, encrypted access-token persistence and greeting on launch.
- Manual setup, manual dose logging, catalog selection and history remain usable without a voice connection.

## Storage and upgrade behavior
The existing AES-GCM encrypted AtomicFile and Android Keystore aliases are retained. The application ID is unchanged, versionCode is 13, and versionName is 0.13. Install as an update without uninstalling. Existing entries, conversation, remembered name and token are retained. Old dose strings are not silently converted into a medication profile because earlier test records may be inaccurate; setup requires user review once. Profiles and parked drafts are additive data fields.

Records remain on this phone, without cloud sync or backup. The voice service processes audio and provided tracker context. Reminder notifications, clinical advice and iOS changes are not included in this Android release.

## Validation
GitHub Actions runs domain regression tests, builds and verifies the consistently signed APK, then runs an emulator smoke flow at phone and unfolded dimensions. The native smoke flow adds a catalog medication, chooses combination strength, enters amount/frequency/planned times, saves the profile, logs a dose, verifies history and profile persistence after restart, and captures UI screenshots. These checks do not establish live speech accuracy on the Fold 6.

## Physical Fold 6 acceptance
1. Update from 0.12 without uninstalling; verify prior history and access token remain available.
2. Set up a fictional medication using catalog or voice. Confirm strength, amount per dose and frequency once; review the saved profile.
3. Log two separate doses by reporting their times. Verify the assistant reuses the confirmed profile and both events appear in history.
4. Say “save it” for a complete reviewed draft. Verify an app-generated save receipt and a new history entry. Confirm incomplete or stale drafts cannot be falsely reported saved.
5. Report a one-time amount exception; verify that entry changes but the medication profile and other dose records do not.
6. Switch from an unfinished symptom entry to medication and back. Verify both drafts remain and no unsupported discard claim occurs.
7. Record an actual dose against a planned occurrence. Verify both planned and actual times remain visible; other occurrences remain unconfirmed.
8. Close/reopen, fold/unfold, increase system text size, interrupt network, and test microphone permissions. Confirm history and setup remain accessible.
9. Request a reminder; verify no notification or alarm is promised. Notifications remain a separate milestone.

## Sources reviewed 2026-10-23
- https://www.apdaparkinson.org/living-with-parkinsons-disease/treatment-medication/medication/
- https://dailymed.nlm.nih.gov/dailymed/lookup.cfm?setid=095a08b6-b0b8-4f88-b759-67e8b87287a0
