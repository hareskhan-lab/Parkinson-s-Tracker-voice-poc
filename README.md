# Parkinson’s Tracker — Android 0.18

Native, device-local dose reminders and tap-based activity, sleep and meal records.

- Home → Reminders enables alerts per medication. Both Android notification and Alarms & reminders permissions are required. Nothing is enabled automatically. Scheduled alerts require fixed daily times; weekly/as-needed/interval profiles are not silently treated as daily.
- High-importance alarm channel uses the alarm sound and vibration, with Log dose, Snooze 10 min and Dismiss. Insistent sound stops when dismissed/opened/snoozed; notification timeout is 30 minutes. Alarm volume, Do Not Disturb, notification/channel settings and Android restrictions still apply. No full-screen takeover or DND override is claimed. Test now and test in one minute support physical-device checks.
- Alarm-clock alarms wake through idle. Rebuild on launch/resume, data changes, boot, package update, exact-alarm permission grant and time/timezone changes. Snoozed dose/meal events persist across restart/reboot. Logging the linked dose cancels its dose/before-meal alarm and snooze. Changing the actual time moves the after-meal reminder. A small rolling queue avoids vendor alarm-count limits.
- Optional meal reminder modes: Off (default), Before scheduled dose, After recorded taken dose, Both. Defaults are 180 minutes before / 60 minutes after; tap choices allow changes per medication. A reminder is a preference, never medical permission to eat. Nearby planned doses add a conflict notice. An ambiguous natural-language taken time does not generate an after-meal alarm; use Choose taken date and time.
- Day tab: start/finish activity; night sleep and naps; earlier/editable start/end dates and analog times; meal type, optional food categories and optional protein grams. Unknown protein is distinct from zero. No food-name-to-protein inference. Records remain in the existing encrypted atomic store and also appear in History; running sessions survive process restart. Duration uses elapsed timestamps across midnight.
- Generic Log a dose asks which unconfirmed planned dose to link, or Unscheduled dose. This prevents a guessed occurrence from being marked taken. A notification opens a review draft and never saves a dose by itself. Completed linked doses move to Completed today.
- Product-specific strength choices and analog medication time picker from 0.16–0.17 remain.

Application ID, persistent signing identity, encrypted file and Android Keystore aliases are unchanged. Version code 18 / version 0.18. Install as Update without uninstalling.

Validation: unit tests cover reminder defaults, cross-midnight offsets, exact actual times, cancellation by occurrence, unsupported recurrence, conflicting dose times and invalid activity/sleep/meal values. CI builds/tests/signs, verifies the APK, and runs phone/unfolded tap flows plus a background one-minute alarm delivery and snooze check. CI results must be inspected before claiming these checks passed. Physical Fold 6 locked-screen sound/vibration, DND/channel choices, battery restrictions and reboot behavior remain device acceptance checks.

Voice transport and credentials are unchanged. Voice context can read recent daily logs; new daily logs are entered through taps in this release.


## Daily rhythm and navigation — Android 0.21

The Home screen uses stacked icon/title/status/chevron rows. Activity, Meals and
Sleep are separate destinations. The native rhythm canvas projects a translucent
cylinder with perspective, colored observations, actual-dose checkpoints, day
navigation, pinch zoom and a dose-interval picker. Focused intervals use an open
arc so both endpoint doses remain distinct. Viewing, rotation, pinch and cancelled
gestures never record a feeling. The day/window/yaw survive Activity recreation.

Watches & health reads steps, heart-rate summaries, exercise and sleep from the
Android 14+ Health Connect framework after explicit read permissions. It imports
seven days on demand, keeps source IDs, handles pagination, refreshes deleted
source records and stores results separately from manual logs. Records from
multiple sources are not added together. Imported health data is excluded from
voice context. Physical-device permission and vendor synchronization tests remain
required. Apple Watch/HealthKit integration is not implemented in this Android app.

MyChart medications supports local FHIR R4 JSON Bundle, MedicationRequest and
MedicationStatement exports. Only supported active records for one patient enter
an encrypted review inbox. Referenced medication resources are resolved only
inside the file; remote reference URLs are never fetched. Every medication needs
manual review and confirmed strength/amount/frequency before being added. The
import does not record a taken dose, overwrite saved medication profiles or enable
reminders. Direct MyChart OAuth requires a registered patient-facing Epic client
and provider configuration and is not implemented in this build.

The debug design preview installs as `com.hareskhan.parkinsonvoicepoc.preview`,
labeled Parkinson’s Preview. It has its own records and does not upgrade the
installed tracker. Use it to review the design and gestures. Reuse the private
preview signing keystore for later preview builds via `PARKINSON_PREVIEW_KEYSTORE`;
the retained support file is named `ParkinsonPreview-test-signing.keystore`.
Never commit that keystore or replace the persistent release signing key.

Validation includes pure ledger/FHIR/window tests and native Robolectric graphics
at phone/unfolded dimensions. Sample graph fixtures are illustrative and are never
seeded into installed application data. The existing release workflow retains the
original application ID and persistent signing configuration.

## Rush registration and native authorization — Android 0.22

Rush's public SMART configuration and FHIR R4 capability statement were verified on
October 25, 2026. The app now contains a gated read-only connection using AppAuth,
external-browser authorization, PKCE S256, state validation and separate release /
preview redirect schemes. Client registration is not complete and no real patient
connection has been tested. See `docs/epic-rush-registration.md` for the prepared
registration fields and `docs/privacy-disclosure-draft.md` for owner review.

`RUSH_EPIC_CLIENT_ID` supplies the public production client ID at build time. CI
reads it from the same-named GitHub repository variable. An empty value keeps the
Connect button disabled. No client secret belongs in the app. The native flow does
not request offline access or persist access/refresh tokens. Only after Rush consent
and a complete, same-patient import can the user add candidates to the review inbox.

FHIR bearer requests are pinned to Rush's HTTPS FHIR R4 path, do not follow HTTP
redirects, and reject cross-origin pagination/detail references. Patient context is
validated on every medication request; query-only pagination preserves the resource
path. The main and authorization Activities share one encrypted ledger instance so
the foreground import cannot be overwritten by an older MainActivity snapshot.



## Consolidated Android app — 0.23

Use the original-key-signed Tracker release as the single ongoing app. It updates
0.20 in place and includes the Preview design/features. Preview's separate test
identity is retained only for an optional one-time saved-record transfer update.
See [installation and migration](docs/app-consolidation.md). Do not uninstall
Tracker or Preview before verifying the corresponding records.


## Missing check-ins — Android 0.24

Adjacent reports more than 90 minutes apart now have a gray dotted connector,
without colored fill or synthetic report points. The longest visible gap is labeled
“No check-ins”; the chart legend distinguishes these intervals from solid report
connections. Rotation and zoom use the same cylinder projection for both styles.
The display does not close the day loop, extend past the last report or modify records.

## Feeling check-ins, clock controls and reminder timing — Android 0.25

Hourly feeling check-ins default to 08:00–22:00 local waking hours and can be
changed or disabled under Reminders → Hourly feeling check-ins. Foreground prompts
open the tap scale; background notifications open it on tap. Every saved check-in
is timestamped in the existing encrypted feeling ledger. Skips, quiet hours and
missed prompts never create a score. Android notification/alarms access and Do Not
Disturb affect delivery. Home also has Check in now.

Dose, meal and daily-log date/time controls are separate: time opens an analog
clock and retains the date; date opens a calendar and retains the time. The rhythm
axis marks each elapsed hour of the selected day/window (including DST days).
Actual dose checkpoints display medication names and exact times in bold.

Reminder timing is a per-medication option under Reminders → medication → Timing.
Existing medications retain fixed-clock behavior until Shift later reminders is
selected and saved. This mode preserves the original planned slot IDs and spacing,
shifts outstanding dose/before-meal notifications later when a linked dose is late,
and reanchors after each actual dose or correction. It never advances a reminder
before its original time, adds a dose, or changes the stored prescription times.
After-taken meal offsets continue to use the actual dose timestamp. Unknown times
and unlinked/unscheduled doses cannot be guessed into schedule anchors. Choose
this mode only for a regimen that permits interval-based timing. Verify the
settings and actual notification behavior on the physical phone.

## Home assistant controls and split graph film — Android 0.26

Home now has large labeled Start assistant / Stop assistant icon controls above
the daily rhythm chart. Starting there keeps Home visible; controls reflect the
existing voice session and guard duplicate starts/stops. Existing voice settings,
credentials and session cancellation are retained. The cylinder's upper wall
(0 to +100) has a very transparent light-green film and its lower wall (0 to −100)
has a very transparent light-red film. A neutral floor glow keeps the red region
from being tinted teal. Reports, timestamps, trace colors and missing-data dots
retain their meaning. Five launcher-icon concepts were previewed separately;
no launcher-icon replacement is included pending the user's selection.

## Selected Rhythm Glass launcher icon — Android 0.27

Applies the user's selected icon option 1: emerald/coral glass orb with a white
feeling wave on charcoal. Android adaptive and round launcher resources use an
inset transparent foreground to retain the orb inside system masks. Legacy density
assets and an Android 13+ themed monochrome emblem are included. The original
Tracker package ID and signing identity are retained for an in-place update.

## Daily rhythm declutter — Android 0.28

The rotating cylinder keeps faint green and red films, a clear feeling trace,
hourly tick marks, and fewer full-day time labels. Purple medication pills sit
below the circular time axis; tapping a pill or its bold actual time opens the
dose details. Medication names, gap explanations, repeated scale captions,
reference rings and vertical curtains no longer cover the trace. The reading
help and recorded-feeling history expand on demand.

The visible scale is −10 to +10. New tap, drag, exact-entry and hourly check-ins
use whole displayed numbers. Existing stored scores retain their precision:
+55 displays as +5.5. Correcting only an old entry's timestamp preserves its
original score. Internal storage remains on the original scale for compatibility.
Application ID and persistent signing identity stay unchanged; install as Update.

## Tremor-friendly tap and accessibility polish — Android 0.33

Home, check-in, voice confirm, Trends and the doctor report keep the same
encrypted records. Primary logging controls stay at least 64 dp, grow with large
type instead of clipping, show a press ripple and a short haptic, and ignore a
tremor bounce so a shaky second tap cannot double-log Taken, OFF, protein, or
immediately undo the meal that was just saved. Unfolded / wide screens keep a
readable content column. TalkBack labels cover the main logging buttons, charts,
stats and the voice confirm card. Version 0.33 / versionCode 33. Preview only.
