# Parkinson’s Tracker — Android 0.16

A native voice-first tracker with a dark, high-contrast Home / Medications / History / Assistant interface.

## Implemented
- Tap-only guided medication setup replaces the text form: medication, label strength, amount per dose, frequency, optional planned times, and editable review. Large choices, progress indication and Back controls keep one question visible at a time. Selecting simple answers advances; saving remains explicit.
- Medication names can be browsed by alphabet groups, without typing a search. Every listed medication has product-specific label strength choices with FDA/DailyMed source URLs. Amantadine separately offers 100 mg capsules, 100 mg tablets, and 50 mg / 5 mL liquid. Strength selection has no generic number, unit or ingredient-count controls; unmatched labels go to voice assistance. Changing form clears the old amount and selects the appropriate amount unit.
- Amounts, units, frequencies and intervals are selected through buttons and selectors. Clock selectors use spinner mode with keyboard focus blocked. There are no editable text inputs in medication setup. Unlisted medications can be provided through the existing voice assistant instead of a keyboard.
- Guided answers and step progress are retained in the encrypted draft. Reopening or editing existing setup returns to the saved step or review. Switching medications clears old strength, amount, frequency and planned times before another review.
- One-time, encrypted medication profiles: confirmed name, strength, amount per dose, frequency, and optional planned clock times.
- Combination strengths remain separate from amount taken. For example, `70-280 mg` is retained and represented as two ingredient strengths; `2 capsules` is a separate value.
- A US reference catalog of 29 brand/formulation names with generic names, based on APDA. Strength choices are sourced from product labels in MedicationStrengths.kt; source URLs and review date accompany the choices. This is a reference catalog, not a claim of worldwide completeness or current product availability. Other strengths and unlisted medications use assisted voice entry. No dosing recommendations are generated.
- Subsequent dose drafts use saved profiles, needing the reported actual time rather than asking for strength, amount and frequency again. A reported one-dose exception does not change setup. Each saved dose snapshots the profile’s strength, amount and version.
- Real voice tools for saving the current reviewed draft and discarding a specifically confirmed draft. Saving requires explicit confirmation, current draft ID and current draft version; only successful storage permits a saved confirmation.
- Different draft types are parked and restored when switching between symptoms, doses and setup. Switching does not authorize discarding work.
- Home shows explicitly configured planned times. Planned times and actual reported times are separate; a scheduled occurrence is only shown taken when a saved dose is explicitly linked to it. No nearest-time inference or silent taken status.
- Readable conversation receipts, editable history, retained native WebRTC voice capture, encrypted access-token persistence and greeting on launch.
- Manual setup, manual dose logging, catalog selection and history remain usable without a voice connection.

## Storage and upgrade behavior
The existing AES-GCM encrypted AtomicFile and Android Keystore aliases are retained. The application ID is unchanged, versionCode is 16, and versionName is 0.16. Install as an update without uninstalling. Existing entries, conversation, remembered name and token are retained. Old dose strings are not silently converted into a medication profile because earlier test records may be inaccurate; setup requires user review once. Profiles and parked drafts are additive data fields.

Records remain on this phone, without cloud sync or backup. The voice service processes audio and provided tracker context. Reminder notifications, clinical advice and iOS changes are not included in this Android release.

## Validation
GitHub Actions runs domain regression tests, builds and verifies the consistently signed APK, then runs an emulator smoke flow at phone and unfolded dimensions. The native smoke flow uses taps only to choose a catalog medication, combination strength, amount, frequency and a clock time; edits and restores an unfinished review; saves the profile; logs a dose; verifies history and persistence after restart; and captures UI screenshots. It checks that the system keyboard stays closed and contains no keyboard text-entry commands. These checks do not establish live speech accuracy on the Fold 6.

## Physical Fold 6 acceptance
1. Update from 0.13 without uninstalling; verify prior history and access token remain available.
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

## Input-flow reference
The Liven public site describes one-question-at-a-time onboarding (https://theliven.com/mental-tests). Its public quiz opening was visually inspected on 2026-10-23: it presents large choice cards. Inspection stopped before its first selection because that selection accepts its terms and policies. No user health data was entered into Liven. The tracker adapts the large-choice and progressive-question pattern; it does not copy Liven branding, questions, marketing or subscription flow.
