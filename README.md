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
