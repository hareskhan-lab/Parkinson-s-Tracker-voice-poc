# Epic registration worksheet — Rush medication import

Status: prepared, NOT submitted. No client ID has been issued to this project and
no patient account has been connected. Verified public metadata on October 25,
2026. This worksheet is not a representation of Epic or Rush approval.

## Proposed application registration

| Field | Prepared value |
| --- | --- |
| Working application name | Parkinson’s Tracker |
| App audience | Patients / patient-authorized consumer app |
| Launch mode | Standalone SMART on FHIR |
| Platform | Native Android public client |
| Authorization grant | Authorization code with PKCE S256 |
| Confidential client / client secret | No; do not create or embed a client secret |
| FHIR version | R4, 4.0.1 |
| Intended first provider | Rush University Medical Center |
| Production FHIR base / audience | https://epicproxy.rush.edu/fhir-prd/api/FHIR/R4 |
| SMART discovery | https://epicproxy.rush.edu/fhir-prd/api/FHIR/R4/.well-known/smart-configuration |
| Authorization endpoint | https://epicproxy.rush.edu/fhir-prd/oauth2/authorize |
| Token endpoint | https://epicproxy.rush.edu/fhir-prd/oauth2/token |
| Release redirect URI | com.hareskhan.parkinsonvoicepoc:/oauth2redirect/rush |
| Preview redirect URI | com.hareskhan.parkinsonvoicepoc.preview:/oauth2redirect/rush |
| Requested scopes | launch/patient patient/MedicationRequest.read patient/Medication.read |
| API operations to select | MedicationRequest search (R4); Medication read (R4) |
| Background / offline access | Not requested |
| Record writes | None; no write or delete scope |
| Owner / publisher | Requires the account owner’s actual identity; do not assume an incorporated company |
| Contact email / support URL | Must be supplied and verified by the owner |
| Public app website / privacy policy / terms URLs | Must be provided before production activation; drafts below are not published policies |

Rush's public capability statement advertises MedicationRequest search parameters
`patient` and `status`, and Medication reads. It does not advertise
MedicationStatement, so that API/scope is not requested for the Rush connection.
Discovery advertises public clients, standalone patient context and PKCE S256.
The discovery `scopes_supported` array is not a complete list of patient resource
scopes; API registration and an authorized end-to-end test must verify the exact
grants. Use a production client ID for Rush production, not a sandbox ID.

## Proposed description

Patient-directed Parkinson’s diary for recording subjective wellbeing, actual
medication doses, activity, meals and sleep. The optional Rush connection reads
active medication requests selected by the patient and puts them in a local review
inbox. The patient verifies current strength, amount and frequency before adding a
medication profile. The app does not prescribe, infer dose timing, write back to
Rush, mark a prescription as a taken dose, or automatically enable reminders.

## Data-use facts for the registration questionnaire

These describe the current code, not legal attestations. Review them against the
final deployed backend, business model and service-provider terms before submission.

- Medication import is initiated in the foreground by the patient. Rush credentials
  remain in the external browser. No access/refresh token is written to app storage;
  `offline_access` is not requested. Reconnect for another import.
- Imported medication candidates, saved medication profiles and diary records are
  stored encrypted in Android app-private storage. Backups are disabled. A review
  is required before adding a profile; no record is sent back to the provider.
- Optional voice AI is a separate user-initiated feature. Audio, conversation and
  tracker context, including saved medication profiles, can be sent to the OpenAI
  voice service. A Cloudflare endpoint brokers temporary voice sessions. Do NOT
  claim imported medication information is never processed by a third party once
  the user saves it as a profile and uses voice AI.
- Raw Health Connect imports are excluded from voice context. Manual daily logs
  and saved medication profiles are included in voice context.
- The current app contains no advertising SDK or sale/share-for-advertising flow.
  Do not attest to a future monetization model, provider retention/training policy,
  certification, HIPAA compliance or legal entity that has not been verified.
- Imported medication inbox items can be removed. Revoking Rush authorization is
  performed in MyChart's linked-app controls. Already imported local copies are
  distinct from provider access; describe actual deletion controls accurately.
- Production owner identity, support contact, public policies, funding declarations
  and any questionnaire attestations require the owner’s review.

## Developer steps after account sign-in

1. Create/review the patient-facing native app registration using the values above.
   Select only the actual read APIs. Confirm custom-scheme redirect support in the
   live form, and register BOTH redirect URIs if previews will be tested.
2. Complete required ownership, support and data-use fields truthfully. Publish
   owner-approved privacy/terms pages. Do not submit placeholder URLs.
3. Obtain the non-production and production client IDs. Review Epic's current
   distribution/activation process for patient-facing apps; do not assume that an
   issued client ID is immediately enabled at Rush.
4. Run a sandbox authorization/code-exchange/import test with synthetic data using
   sandbox-specific configuration. Do not send a sandbox identifier to Rush’s
   production patient endpoint. This build is pinned to Rush and does not have a
   sandbox mode yet.
5. Once production registration and Rush availability are confirmed, supply the
   production public client ID through `RUSH_EPIC_CLIENT_ID` at build time. This
   enables the Connect button. No client secret belongs in this Android app.
6. On the device, open MyChart medications → Connect to Rush MyChart. The user
   signs in at Rush, selects their own patient account and authorizes the requested
   medication access. Verify denial/cancellation as well as success.
7. Confirm imported data belongs to that patient; check multiple-page results,
   medication references, missing details, inactive orders and duplicate imports.
   Confirm the original medication schedules/reminders and taken history do not change.

## Still requiring account access or owner input

- Epic account sign-in/creation and registration submission.
- Real owner/publisher/contact details and approved public policy URLs.
- Production client ID and provider availability.
- Actual authorized Rush import and physical-device callback tests.

## Official references

- https://open.epic.com/DeveloperResources
- https://open.epic.com/Tutorial/PatientAuthentication
- https://open.epic.com/MyApps/Endpoints
- https://epicproxy.rush.edu/fhir-prd/api/FHIR/R4/.well-known/smart-configuration
- https://epicproxy.rush.edu/fhir-prd/api/FHIR/R4/metadata
- https://github.com/openid/AppAuth-Android
