# ExitSense Release File & Privacy Policy Guide

## App & Build Metadata
- **Application ID:** `com.rajsv.exitsense`
- **Version:** `1.0.0` (`versionCode = 2`)
- **SDK Targets:** `compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`
- **Repository:** `https://github.com/rajsvmahendra/ExitSense` (`main` branch)

---

## Hosted Privacy Policy (GitHub Pages)
- **Pages Configuration:** Branch `main`, folder `/docs` (`docs/.nojekyll` present)
- **Privacy Policy URL (Play Console):** `https://rajsvmahendra.github.io/ExitSense/privacy-policy.html`
- **Pages Root Landing URL:** `https://rajsvmahendra.github.io/ExitSense/`
- **Repository Files:**
  - `docs/privacy-policy.html` — Public, mobile-friendly privacy policy HTML page
  - `docs/index.html` — Landing page linking directly to `privacy-policy.html`
  - `docs/.nojekyll` — Disables Jekyll processing for static HTML serving
- **Privacy Contact Email:** `rajsvmahendra@gmail.com`

---

## Local Release Artifacts (Git-Ignored — Never Committed)
- **Release Android App Bundle:** `app/build/outputs/bundle/release/app-release.aab`
- **R8 / ProGuard Deobfuscation Mapping:** `app/build/outputs/mapping/release/mapping.txt`
- **Git-Ignored Config Files:** `keystore.properties`, `local.properties`, `app/google-services.json`, and local `.keystore`/`.jks` files remain outside version control per `.gitignore`.

---

## Audit Notes & Follow-Up Items Before Production Launch
1. **In-App Privacy Policy Linking & Email Alignment (App UI Not Modified in This Pass):**
   - `LoginScreen.kt` (lines 172–191, 362–371) and `SettingsScreen.kt` (lines 625–632, 1525–1564) currently open static in-app dialogs instead of opening `https://rajsvmahendra.github.io/ExitSense/privacy-policy.html` in a browser.
   - `SettingsScreen.kt` lines 1552 and 1610 currently display `rajasvmahendra@gmail.com`, whereas the hosted privacy policy uses `rajsvmahendra@gmail.com`.
2. **External Web Account-Deletion Portal (Play Console Requirement):**
   - In-app deletion (`Settings > Account > Delete Account`) executes client-side cleanup via `AccountDeletionRepository`.
   - Privileged Admin SDK cleanup (`functions/index.js`, `functions/deletionService.js`) is not yet deployed, and a separate hosted HTTPS web account-deletion portal still needs to be deployed before completing Play Console's Web Account Deletion URL declaration (an email address alone does not satisfy that requirement).
3. **Firebase Rules & Other Console Deliverables:**
   - Refer to `docs/GOOGLE_PLAY_SUBMISSION_GUIDE.md` for Firestore/Storage rules deployment status, store listing copy, and Background Location declaration video requirements.
