# One installed Parkinson’s Tracker — Android 0.23

The 0.20 APK uses `com.hareskhan.parkinsonvoicepoc`. The 0.21 Preview APK
uses `com.hareskhan.parkinsonvoicepoc.preview`, signed with a different test key.
Android therefore installs them separately. The release variant retains the
original Tracker ID, original signing certificate, encrypted record filename/key
alias and encrypted voice-token filename/key alias. Version 23 updates version 20
without uninstalling. The release includes the daily-rhythm branch’s features.

## Installation and saved records

1. Install ParkinsonTracker-0.23.apk as an update to Tracker. Do not uninstall
   Tracker first. Verify existing history, medications, reminders and voice token.
2. Only if Preview contains saved records to retain: install
   ParkinsonPreview-Transfer-0.23.apk as an update to Preview. This temporary
   transfer helper uses Preview’s existing ID and test certificate.
3. In Tracker open Settings → Copy saved records from Preview. Confirm the copy
   in Preview, then confirm adding the records in Tracker. Nothing is deleted.
4. Review Tracker’s History, Daily rhythm, Activity, Meals, Sleep and medications.
   Existing IDs retain Tracker’s values. Repeated copies do not duplicate IDs.
   New medication profiles have dose and meal reminders off until reviewed.
5. Review unfinished drafts and conversations in Preview before removing it;
   those and Preview’s voice access token are excluded from transfer. If keeping
   Preview temporarily, disable its reminders to avoid alerts from both apps.
   Once verified, uninstall only Preview. Continue using Tracker for future builds.

No public file, clipboard or cloud transfer is used. Both app certificates are
checked against the recovered APKs. Preview’s export Activity accepts only calls
from the original-key-signed Tracker and requires user confirmation; it is not
exported in the Tracker release. A second Tracker confirmation precedes the atomic,
encrypted write. Malformed/oversized transfers are rejected without deleting data.
The current local Intent transfer has a 256 KiB JSON limit; if exceeded, keep
Preview installed for a future streaming migration.

The app cannot read another app’s Android Keystore files directly. Updating Tracker
alone preserves Tracker data but does not automatically copy Preview’s records.
Physical phone installation and record verification must be performed on the phone.
Rush registration and physical watch imports remain separate unfinished work.
