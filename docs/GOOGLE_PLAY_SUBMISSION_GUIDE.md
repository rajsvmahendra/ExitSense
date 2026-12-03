# ExitSense — Google Play Store Preparation & Submission Guide

**Package ID:** `com.rajsv.exitsense`
**Version Name:** `1.0.0` (`versionCode = 1`)
**Compile / Target SDK:** API 35 (Android 15) • **Min SDK:** API 24 (Android 7.0)
**AGP / Gradle:** Android Gradle Plugin `9.5.3` on Gradle `9.7.1`

---

## 1. Pre-Publish Blockers Requiring Explicit Owner Action

1. **Release Signing Keystore (`keystore.properties`)**
   - `app/build.gradle.kts` reads release signing credentials conditionally from a git-ignored root `keystore.properties` file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).
   - Without `keystore.properties`, `.\gradlew.bat bundleRelease` produces an **unsigned** `app-release.aab` intentionally (debug signing is disabled on `release`).
   - Supply/generate an upload keystore only after approval, add its SHA-1 (plus Play App Signing certificate SHA-1) in Firebase Console, refresh `app/google-services.json`, and run `.\gradlew.bat bundleRelease`.
2. **Firebase Security Rules Deployment (Not Yet Deployed)**
   - Production Firestore rules (`firestore.rules`) and Storage rules (`storage.rules`) are **not** deployed. Deploy `firestore.rules` (`firebase deploy --only firestore:rules`) prior to live two-account testing or production launch.
3. **Firebase Storage Provisioning (Deferred — Not Provisioned)**
   - Direct probes on `exitsense-545c8a7d.firebasestorage.app` and `exitsense-545c8a7d.appspot.com` returned HTTP `404`.
   - Photo uploads in Recovery posts remain **deferred/disabled** in UI (`imageUrls = emptyList()`), preserving optional photo-free posting without enabling Blaze billing.
4. **Hosted Privacy Policy & Web Account-Deletion Endpoint (Undeployed Local Backend Ready)**
   - Google Play requires public HTTPS URLs for both the Privacy Policy and an external Web Account-Deletion request page. Neither URL is hosted yet; do not invent or submit placeholder links.
   - A local Admin SDK Cloud Functions deletion module (`functions/index.js`, `functions/deletionService.js`) and HTTP/HTTPS web deletion handler (`webAccountDeletionRequest`) have been implemented and unit-tested locally, but **have NOT been deployed** because Firebase Functions / public Hosting require upgrading to Blaze billing and provisioning/hosting a public domain/page.
   - Server-side Admin SDK cleanup is also required to purge historical pre-Phase 3F `posterDisplayName` strings on already-`RETURNED` posts and `/public_ids/{publicId}` mappings because client `firestore.rules` enforce immutability on `RETURNED` handovers and `allow delete: if false` on `/public_ids` and `/users`.
5. **Google Play Background Location Declaration**
   - Prepare and upload a short walkthrough video demonstrating the prominent in-app `BackgroundLocationDisclosureDialog` and Saved Places leave-behind reminder workflow in both `LocationsScreen` and `AddLocationScreen`.

---

## 2. Implemented Data Collection, Storage & Third-Party Behavior

### Local-Only Storage (`DataStore` / `Room`, Excluded from Cloud Backups)
- Checklist Items, Reminder triggers & History (`HistoryRepository`), Saved Places (`LocationsRepository`), Safety Zones (`SafetyZonesRepository`), Settings & Biometric lock flag, local Digital Tourist ID (`TouristIdRepository`), and user-configured AI Gateway settings (`AiApiConfig`).
- `AndroidManifest.xml` sets `android:allowBackup="false"`, and `backup_rules.xml` / `data_extraction_rules.xml` exclude `sharedpref`, `database`, and `file datastore`.

### Firebase Authentication & Cloud Firestore (Recovery Network)
- **Authentication**: Optional Google Sign-In via Firebase Auth (`AuthRepository`). Guest mode works without Firebase sign-in for local reminders, Places, Safety scores, and Tourist ID.
- **Public Identity Masking & Strict `/public_ids` Privacy**: Each Recovery user receives a unique `/public_ids/{publicId}` (`EXT-YYYY-XXXXX`) mapped privately in `/users/{uid}`. Firestore rules enforce `allow get: if isAuthenticated() && resource.data.uid == request.auth.uid; allow list: if false;` on `/public_ids`, preventing third parties from enumerating or resolving masked public IDs back to Firebase UIDs while allowing server-side rules to validate reservation ownership during profile creation. Recovery UI (`RecoveryFeedScreen`, `RecoveryPostDetailScreen`, `RecoveryConversationsScreen`, `RecoveryChatScreen`) renders **masked Public IDs only (`EXT-••XXXX`)** and does **not** display Google Account `displayName`, email addresses, phone numbers, or Firebase UIDs publicly. New/edited posts store `"ExitSense Member"` as the placeholder `posterDisplayName`.
- **Lost & Found Posts (`/lost_found_posts`)**: Stores title, category, description, rounded approximate area (`~1 km` coordinates, ~2 decimal places + neighborhood label), event timestamp, status (`ACTIVE`, `IN_CONTACT`, `RETURNED`, `CLOSED`), and masked/pseudonymous creator ID. Uses foreground balanced-power location only when user taps *"Use Current Area"* — never background location.
- **Conversations & Messages (`/conversations/{id}/messages`)**: Private 1:1 threads readable/writable strictly by the two participant UIDs. Server-authoritative timestamps and atomic preview batches apply. Surviving participants can close or archive conversations when the parent post is `RETURNED`, `CLOSED`, or missing (`!postExists`). **Legacy/User-Typed PII Caveat**: Free-text messages typed by users inside chat remain immutable and readable by the other thread participant; client rules forbid message edits/deletes.
- **Two-Party Handover (`/return_records`)**: Requires independent confirmation from both Reporter and Finder before atomically updating `ReturnRecord -> CONFIRMED` and `LostAndFoundPost -> RETURNED`.
- **Account Deletion (Settings → Account → Delete Account)**:
  - Performs two-step confirmation + Firebase recent-login reauthentication when needed.
  - Cancels any caller `PENDING` return records (`status = CANCELLED`), closes and anonymizes (`status = CLOSED`, `posterDisplayName = "Deleted User"`) any `ACTIVE`/`IN_CONTACT` Recovery posts referenced by existing conversations or return records (never orphaning peer threads), deletes only unshared `ACTIVE`/`CLOSED` posts, and preserves `RETURNED` posts + `CONFIRMED` handover records.
  - Scrubs optional PII fields on `/users/{uid}` (`displayName = "Deleted User"`, `email/name/photoUrl/phoneNumber/emergencyContact/nationality = null`).
  - Deletes the Firebase Authentication user and wipes local DataStore data, custom AI Gateway credentials (`SettingsDataStore.resetAiConfig` clears custom URL/API key/model and disables AI Gateway), Room/local repos, and geofences **only after** Auth and cloud steps succeed (preserving global UI theme/language flags cleanly).
  - **Known Client-Only Limits**: Historical pre-Phase 3F `posterDisplayName` values on already-`RETURNED` posts and `/public_ids` reservations require running the privileged Admin SDK deletion handler (`functions/deletionService.js`), which exists locally in the repository and has not been deployed.

### Location Permissions & Geofencing
- **Saved Places Exit Reminders (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`)**: Evaluates geofence transitions locally via Play Services `GeofencingClient` to remind users of checklist items even when the app is closed. Both `LocationsScreen` and `AddLocationScreen` require explicit acknowledgment of `BackgroundLocationDisclosureDialog` prior to requesting `ACCESS_BACKGROUND_LOCATION`.
- **Tourist Safety (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, local Safety Zones)**: Evaluates local `SafetyZone` boundaries and geofence alerts via isolated `SafetyGeofenceReceiver`.
- **Receiver Hardening**: `BOOT_COMPLETED` handling is separated into `ExitSenseBootReceiver` and `SafetyBootReceiver` (`android:exported="true"`), while `ExitSenseGeofenceReceiver` and `SafetyGeofenceReceiver` are `android:exported="false"` to prevent third-party broadcast spoofing.

### Optional AI Assistant, OpenAI & Microphone
- **Text / Context Transmission**: When the user invokes the AI Assistant and connects an AI backend (either OpenAI when `OPENAI_API_KEY` is configured or a developer/user-configured gateway in `AiSettingsScreen`), assistant prompts and relevant checklist/exit context are sent over HTTPS (or loopback `localhost`/`10.0.2.2` HTTP if locally hosted per `network_security_config.xml`) to that configured endpoint.
- **Microphone (`RECORD_AUDIO`)**: Used solely on demand when the user activates voice input for the AI Assistant via Android `SpeechRecognizer`.

---

## 3. Google Play Data Safety Matrix (Verified Against Code)

| Category | Data Type | Collected / Shared | Destination & Purpose | Encrypted in Transit | User Control |
|---|---|---|---|---|---|
| Personal Info | Google Account UID, email, name (on Sign-In) | Collected (Firebase Auth & `/users/{uid}`); **Not Shared** in Recovery UI | Authentication; Recovery `/users` profile is owner-read-only | Yes (HTTPS / TLS) | Optional (Guest mode available); in-app Delete Account |
| Community Identity | Pseudonymous Public ID (`EXT-••XXXX`) | Collected (`/public_ids`); Shared masked in Recovery posts/chats | Spam prevention & anonymous Recovery attribution | Yes (HTTPS / TLS) | Opt-in upon using Recovery Network |
| Location | Precise Location | Collected locally when permitted; **Not Uploaded** by Places/Safety | Saved Places exit geofences (including background if approved) & Tourist Safety zones | N/A (On-device) | Runtime permissions + prominent disclosure + Settings toggle |
| Location | Approximate Location (~1 km rounded) | Collected when creating Recovery post; Shared with signed-in Recovery users | Displaying approximate item loss/found neighborhood | Yes (HTTPS / TLS) | User-editable / optional manual area label |
| Messages | 1:1 Recovery Chat Text | Collected (`/conversations/*/messages`); Shared strictly between 2 thread participants | Coordinating item return & two-party confirmation | Yes (HTTPS / TLS) | Participant-only rules; close thread after handover |
| AI Prompts / Context | Assistant queries & checklist summary | Sent **only when AI Assistant Gateway is used** | Generating reminder/safety guidance via configured AI gateway / OpenAI | Yes for HTTPS gateways (loopback HTTP allowed for localhost dev) | Optional; user configures/clears gateway |
| Audio | Speech-to-Text voice input (`RECORD_AUDIO`) | Processed on demand by Android `SpeechRecognizer`; **Not Stored** by ExitSense | Voice assistant queries | OS Speech API | Runtime mic permission |
| Photos / Media | Lost/Found Item Photos | **Not Collected** (Cloud Storage uploads disabled/deferred in v1.0.0) | Deferred until Firebase Storage provisioning | N/A | N/A |

---

## 4. Store Listing Copy

- **App Title (`<= 30 chars`):** `ExitSense: Smart Reminders`
- **Short Description (`<= 80 chars`):** `Geofenced leave-behind alerts, Tourist Safety & Lost/Found Recovery.`
- **Package / Version:** `com.rajsv.exitsense` • `1.0.0` (`versionCode = 1`)
- **Required Console Assets Before Upload:** `512x512` PNG launcher icon, `1024x500` feature graphic, Light/Dark phone & tablet screenshots, hosted Privacy Policy URL, hosted Web Account-Deletion URL, and `ACCESS_BACKGROUND_LOCATION` declaration video.
