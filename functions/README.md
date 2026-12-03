# ExitSense Cloud Functions — Account Deletion Architecture

**Status:** Local backend source implemented and unit-tested (`node --test`). **NOT deployed** (Blaze billing and Firebase Hosting have not been approved or enabled).

## Purpose
1. Hard-delete `/users/{uid}` and `/public_ids/{publicId}` via Firebase Admin SDK (client Firestore rules disallow deleting these records while an account is active).
2. Anonymize legacy `posterDisplayName` values even on retained `RETURNED` posts.
3. Cancel in-flight `PENDING` return handovers and close shared `ACTIVE`/`IN_CONTACT` posts safely so surviving peers never face orphaned conversations.
4. Provide `webAccountDeletionRequest` HTTPS handler for an externally hosted Google Play account-deletion web portal (required for users who have uninstalled the Android app).

## Hosting & Deployment Prerequisites (Pending Owner Approval)
- Firebase **Blaze** (Pay-as-you-go) billing plan enabled on project `exitsense-545c8a7d`.
- Configure `firebase.json` with `"functions": { "source": "functions" }` and `"hosting"` site for the web deletion request form + Privacy Policy URL.
- Deploy via `firebase deploy --only functions,hosting` after explicit owner approval.
