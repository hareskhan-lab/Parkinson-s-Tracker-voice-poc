# Parkinson’s Tracker — privacy disclosure draft

**Draft for owner review. Not published, submitted, or accepted by Epic or Rush.**
Owner/publisher, contact address, public URL, effective date and any legal terms
must be completed and approved before production use.

The current app records subjective wellbeing, medication profiles, actual doses,
activity, meals, sleep and optional imported health information. These records are
stored encrypted in Android app-private storage on the phone. Android backups are
disabled. Uninstalling the app removes app-private records; the app currently does
not provide a general account/cloud backup or a complete export/delete-account flow.

## Optional Rush connection

When enabled after registration, you initiate a connection and sign in through
Rush's website in your browser. You select a patient account and review Rush's
access request. The app requests read-only access to medication requests and related
medication details. It does not request offline/background access or write access
to Rush. The current implementation does not store access or refresh tokens on disk;
reconnect to import another list. Browser sign-in cookies are managed by your browser.

Imported items first enter a local review inbox after you confirm they are yours.
You review strength, amount and frequency before adding a medication profile. An
import is not a record that you took a dose and does not change your reminders.
You may remove imported inbox items. Revoking linked-app access in MyChart prevents
future authorized reads but is distinct from removing local copies already imported.

## Optional voice AI

Voice is a separate feature you choose to use. Audio, conversation and tracker
context can be processed by OpenAI's voice service. Tracker context includes saved
medication profiles, recent saved entries, recent manual daily logs and conversation.
This can include information imported from Rush after you save it as a medication
profile. A Cloudflare service brokers temporary voice sessions. Provider retention,
training and service terms must be reviewed for the actual deployment; this draft
does not make claims about those providers' data policies or legal compliance.

## Optional watch/Health Connect import

On supported Android versions you select read permissions and initiate imports of
steps, heart-rate summaries, sleep and exercise. Raw imported Health Connect records
stay encrypted locally, separate from manual logs, and are excluded from the voice
context. The Watches & health screen can remove imported Health Connect copies from
this app. Revoke future read access in Android's Health Connect settings.

## Current boundaries

The current app contains no advertising SDK or data-sale workflow. This statement
must be updated if the implementation or business model changes. There is no claim
of Epic/Rush endorsement, regulatory clearance or HIPAA certification. The app is a
personal diary; subjective feeling scores do not measure drug concentration or
recommend changes to a prescribed medication schedule.

Before publishing, the owner must confirm the app/backend behavior, support and
privacy contact details, actual deletion/export choices, service-provider practices,
app terms, distribution markets and required questionnaire disclosures.
