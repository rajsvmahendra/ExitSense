<p align="center">
  <img src="app/src/main/res/drawable/ic_logo.webp" width="96" alt="ExitSense Logo" />
</p>

<h1 align="center">ExitSense</h1>

<p align="center">
  <strong>Smart reminders before you leave.</strong>
</p>

<p align="center">
  An Android application built with Kotlin and Jetpack Compose that pairs location geofences with everyday essentials, local tourist safety tools, a voice/text assistant, and a Lost &amp; Found Recovery Network.
</p>

---

## Overview

ExitSense helps users remember essential items such as ID cards, keys, laptops, chargers, and documents before leaving saved places such as home, hostels, offices, or classrooms. Core checklist, geofencing, safety zone, and Digital Tourist ID data is stored locally in Preferences DataStore, while optional Google Sign-In enables cloud-synced Recovery Network participation with masked identities.

---

## Features

- **Geofenced Exit Reminders**: Evaluates location transitions with Google Play Services Location geofencing, dispatches alerts across dedicated Android notification channels (`Exit Reminders`, `Account & Welcome`, `Tourist Safety Alerts`), and supports Text-to-Speech voice output. Exit reminder prioritization (`AIRepository`) can use `OPENAI_API_KEY` when configured and falls back deterministically to `NotificationHelper` templates if unavailable.
- **Essentials, Places & Habit Tracking**: Manage reminder items with importance levels and triggers, configure geofenced places, review reminder outcomes in Activity History, and track completion/streak metrics in Stats.
- **Guest Mode & Google Account Isolation**: Supports Guest mode alongside Firebase Google Sign-In, scoping saved items, places, history, safety zones, and Digital Tourist ID storage per signed-in account (`AccountScope`) without mutating pre-existing legacy local records.
- **Tourist Safety & Digital Tourist ID**: Create local safety zones with risk levels (`SAFE`, `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`) and zone-crossing alerts, plus an offline Digital Tourist ID pass with a generated QR code (`EXT-YYYY-XXXXX`).
- **Voice & Text Assistant**: Supports text and microphone input (`SpeechRecognizer`) for checklist queries, safety lookups, and multi-turn item additions. When the external AI Gateway is off (or for fast-path/multi-turn commands), queries run locally via rule-based `AssistantTools`. When an external OpenAI-compatible gateway is enabled in Settings, non-fast-path queries are sent to that gateway and display a gateway error if the endpoint fails or is unreachable.
- **Recovery Network (Lost & Found)**: Signed-in users can post approximate-area (`~1 km` rounded coordinates) lost/found listings using masked public IDs (`EXT-...XXXX`), message in private 1-on-1 threads, and record mutual two-party handover confirmations in Cloud Firestore.
- **Client-Side Account Deletion**: Settings provides a multi-step account deletion flow that cancels active `PENDING` handovers, closes/anonymizes (`"Deleted User"`) shared Recovery posts tied to conversations or handovers, deletes unreferenced posts, scrubs PII fields on `/users/{uid}`, deletes the Firebase Auth user, and clears local app stores. Terminal `RETURNED` handovers and `/public_ids` records cannot be deleted by client security rules; a server-side Cloud Functions deletion service is prepared locally in `functions/` but is **not yet deployed**.
- **Debug-Only Developer Tools**: Debug builds (`BuildConfig.DEBUG`) include a **Developer tools** screen under Settings for testing notifications, simulating exit reminders on saved places, and inspecting live OS notification channel settings.

---

## Screenshots

| Home (Light) | Home (Dark) | History (Dark) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home_light.png" width="240" alt="ExitSense Home Screen Light" /> | <img src="docs/screenshots/home_dark.png" width="240" alt="ExitSense Home Screen Dark" /> | <img src="docs/screenshots/history_dark.png" width="240" alt="ExitSense History Screen Dark" /> |

| Stats (Dark) | Assistant (Light) | Recovery Feed (Dark) | Recovery Detail (Dark) |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/stats_dark.png" width="200" alt="ExitSense Stats Screen" /> | <img src="docs/screenshots/assistant_light.png" width="200" alt="ExitSense AI Assistant" /> | <img src="docs/screenshots/recovery_feed_dark.png" width="200" alt="Recovery Network Feed" /> | <img src="docs/screenshots/recovery_detail_dark.png" width="200" alt="Recovery Item Detail" /> |

---

## Technology Stack

- **Language & UI**: Kotlin `2.2.10`, Jetpack Compose (BOM `2026.02.01`), Material 3, Navigation Compose (`2.7.6`), Core KTX (`1.10.1`), Activity Compose (`1.8.0`), Material Icons Extended (`1.6.0`)
- **State & Local Persistence**: Lifecycle ViewModel/Runtime Compose (`2.7.0`), Preferences DataStore (`1.0.0`), Gson (`2.10.1`)
- **Location & Security**: Google Play Services Location (`21.1.0`), AndroidX Biometric (`1.1.0`)
- **Cloud & Auth**: Firebase BOM (`33.10.0` — Authentication, Cloud Firestore, Storage dependency declared), Google Sign-In (`play-services-auth` `21.3.0`)
- **Media, Networking & QR**: OkHttp (`4.12.0`), Coil Compose (`2.5.0`), ZXing Core (`3.5.3`)
- **Backend Helpers (Local / Undeployed)**: Node.js Cloud Functions deletion module (`functions/`), Firestore & Storage security rules (`firestore.rules`, `storage.rules`)
- **Build Tooling**: Gradle `9.7.1`, Android Gradle Plugin `9.5.3`, Google Services Plugin `4.4.4`, Compile/Target SDK `35`, Min SDK `24`

---

## Architecture & Project Structure

ExitSense uses a single-activity (`MainActivity`) MVVM architecture with reactive `Flow`-backed repositories and explicit account-scope keys (`AccountScope` + `UserDataStore`). Background transition handling runs via non-exported geofence receivers (`ExitSenseGeofenceReceiver`, `SafetyGeofenceReceiver`) paired with `BOOT_COMPLETED` receivers.

```text
ExitSense/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/
│       │   └── java/com/rajsv/exitsense/
│       │       ├── data/           # Models, DataStore isolation, AI/Auth/Recovery/Safety repos
│       │       ├── navigation/     # Screen routes & NavGraph
│       │       ├── service/        # Geofencing, BootReceivers, Notifications, TTS VoiceHelper
│       │       └── ui/             # Compose screens, shared signal components & theme
│       ├── test/                   # JVM unit tests
│       └── androidTest/            # Compose UI & DataStore instrumentation tests
├── functions/                      # Undeployed Admin SDK account-deletion service + Node tests
├── docs/
│   ├── GOOGLE_PLAY_SUBMISSION_GUIDE.md
│   └── screenshots/                # Curated privacy-safe UI screenshots
├── firestore.rules
├── storage.rules
├── firebase.json
├── test_rules.mjs
└── build.gradle.kts
```

---

## Setup & Installation

### Prerequisites

- Android Studio (with Android SDK API 35 installed)
- JDK 21 toolchain (configured via `gradle/gradle-daemon-jvm.properties`; bytecode targets JVM 11)
- A Firebase project if building Google Sign-In and Recovery Network

### 1. Firebase Configuration

`app/google-services.json`, `local.properties`, and signing keystores are excluded from this repository.

1. Create a Firebase project in the [Firebase Console](https://console.firebase.google.com/) and register Android app `com.rajsv.exitsense`.
2. Enable **Authentication -> Sign-in method -> Google** and register your local debug keystore SHA-1 certificate.
3. Download `google-services.json` and place it at `app/google-services.json` (git-ignored). The Google Services Gradle plugin automatically generates `default_web_client_id` and Firebase resource strings during the build.
4. *(Optional)* Deploy `firestore.rules` (`firebase deploy --only firestore:rules`) before testing Recovery Network against live Cloud Firestore.

### 2. Optional AI Gateway Configuration

Checklist management and local assistant queries run on-device without any AI gateway configured. To enable external LLM handling:

- **In-app Assistant Gateway**: Open **Settings -> AI assistant gateway** to configure an OpenAI-compatible endpoint (`Base URL`, API key stored locally in Preferences DataStore, model, and timeout). Note that cleartext HTTP is permitted only for loopback (`localhost` / `10.0.2.2`) per `network_security_config.xml`; remote gateways require HTTPS, and gateway errors are surfaced directly in the Assistant UI rather than silently falling back offline.
- **Exit Reminder / Read Fallback OpenAI Key (optional)**: Add `OPENAI_API_KEY=your_key` to your git-ignored root `local.properties` file.

### 3. Build Instructions

```bash
# Clone the repository
git clone https://github.com/rajsvmahendra/ExitSense.git
cd ExitSense

# After adding app/google-services.json:
./gradlew assembleDebug

# Run JVM unit tests
./gradlew testDebugUnitTest

# Build unsigned release bundle (add git-ignored keystore.properties to sign)
./gradlew bundleRelease
```

---

## Permissions & Privacy

- **Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`)**: Used on-device for Saved Places exit geofencing and local Tourist Safety zones. Background location permission is gated by an in-app `BackgroundLocationDisclosureDialog`.
- **Notifications (`POST_NOTIFICATIONS`)**: Dispatches exit reminders, safety alerts, and account notifications.
- **Microphone (`RECORD_AUDIO`)**: Used on demand for voice queries in the Assistant via Android `SpeechRecognizer`.
- **Backup & Data Minimization**: `android:allowBackup="false"` and XML rules exclude DataStore preferences from cloud backup; Recovery listings accept rounded approximate coordinates (`~1 km`) and render masked public IDs (`EXT-...XXXX`). Further preparation notes are in [docs/GOOGLE_PLAY_SUBMISSION_GUIDE.md](docs/GOOGLE_PLAY_SUBMISSION_GUIDE.md).

---

## Current Limitations & Roadmap

- **Not Published to Google Play**: Hosted Privacy Policy URL, hosted Web Account-Deletion URL, and release signing keystore setup remain pending pre-publish requirements.
- **Server-Side Account Deletion Not Deployed**: Full Admin SDK deletion (`functions/deletionService.js` and `webAccountDeletionRequest`) is implemented and tested locally in `functions/`, but has **not been deployed** (requires Firebase Blaze billing and Hosting).
- **Photo Uploads Disabled**: Firebase Storage photo attachment in Recovery posts is deferred (`imageUrls` remains empty in UI) pending Firebase Storage provisioning.
- **Recent Auth & Notification Refinements**: Recent Login UI updates, Guest DataStore scoping, and debug Developer Tools were verified statically before publishing prep and await local build/device testing after checkout.
- **Future Work**: Deploy server-side Cloud Functions cleanup, enable Recovery photo attachments, capture updated Login/Guest screenshots, and evaluate future integration of separate offline safety/habit research models.

---

## License

All rights reserved unless a license file is explicitly added by the repository owner.
