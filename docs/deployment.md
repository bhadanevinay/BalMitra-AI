# Owner configuration and zero-cost deployment

Nothing has been deployed. Do not attach a billing account, upgrade Spark to Blaze, create paid cron services or enable automatic overage billing.

## Local backend on Windows

Use Node **24.12 or later within 24 LTS**. A verified portable Node 24.24.0 is under `tools/runtime/` on this machine (ignored by Git). Prepend its directory to the current PowerShell session PATH if the system Node is older. Do not overwrite system environment variables permanently.

From `backend`, run `npm ci`. Copy `../.env.example` to `.env`, generate different random secrets of at least 32 characters for `DEMO_SESSION_SECRET` and `CLEANUP_SECRET`, and keep the file private. Leave both provider flags false and both budgets zero. Run `npm run typecheck`, `npm run lint`, `npm test`, `npm run build`, then `npm start`. Demo health is `http://localhost:8080/health`. The APK demo is fully offline and does not require this server or cleartext Android networking.

Get a synthetic API session using `POST /v1/demo/session`. Use its token as `Authorization: Bearer …`; create one of the allowed fictional profiles, then submit a bundled topic with `synthetic:true` and a UUID `Idempotency-Key`. Lesson routes also require `?profileId=…`. See `backend/tests/api.test.ts` for executable request examples. Never use the demo server for child data. Render's demo JSON disk is ephemeral and can reset; it is not suitable for real retention or quota authority.

## Firebase Spark and Google parent authentication

In an owner-controlled Firebase **Spark** project, register Android package `in.balmitra.ai` (local application ID; Play package availability has not been verified). Enable Google Authentication only. Register the fingerprints from `android/gradlew.bat :app:signingReport`; register release fingerprints only from the owner's release keystore. Obtain the web OAuth client ID and public Firebase app ID/API key/project ID. Never use an Admin key in Android.

Put public Android values in untracked `android/gradle.properties` overrides via user-level Gradle properties or command-line `-P` arguments: `BACKEND_URL=https://…`, `FIREBASE_PROJECT_ID`, `FIREBASE_APP_ID`, `FIREBASE_API_KEY`, `GOOGLE_WEB_CLIENT_ID`. The `.env` server secret JSON belongs only in a deployment secret. The app initializes Firebase programmatically; no fabricated `google-services.json` is included.

Create one free Firestore database in an appropriate available region after reviewing data-location requirements. Deploy `infra/firestore.rules` and `infra/firestore.indexes.json` via owner CLI access. `cd backend; npm run test:rules` runs deny-all rule tests on a local emulator without a real project. Do not enable Firestore TTL, Cloud Functions or paid storage. Admin bypasses rules, so API ownership checks remain required.

Parent sign-in will become available after public configuration, but real student onboarding **stays blocked**. A signed-in parent sees the privacy/blocked-verification flow; it does not establish verified consent. Do not switch gates on to bypass this release's eligibility decision.

## Render and Supabase

`render.yaml` defines a **free synthetic demo** web service with provider flags false. An owner may connect a repository and choose Free. Confirm the dashboard plan and no chargeable add-ons. No paid disk or Render cron job is configured. Free sleep/cold starts are expected; no keep-alive automation is supplied. No provider credentials are needed for this synthetic deployment.

For a later eligible release, create an owner-controlled Supabase Free project; run `infra/supabase/storage.sql` against a dedicated bucket. Inspect all existing storage policies and verify `lesson-audio` is private. Keep `SUPABASE_SERVICE_ROLE_KEY` on the server. Never distribute it with an APK. Signing returns five-minute URLs limited by lesson expiry. Remote audio generation remains disabled here, so there are no uploaded audio files or tested live signed URLs.

## Retention scheduler

Provide a genuinely free external scheduler that supports secret HTTP headers and meets your jurisdictional/security needs. Availability is not verified for this owner. Configure a daily `POST https://YOUR_HOST/internal/cleanup` with `Authorization: Bearer CLEANUP_SECRET`. Use secret storage, not a public query-string secret. Reinvoke bounded batches while `more=true`, monitor `failed`, and alert on backlog. This is deletion work, not a hosting keep-alive. Do not enable production until this process and orphan cleanup have been verified. Expired reads are denied independently.

## Release signing

Only the development debug APK is supplied. Create/store a release keystore outside the repository and configure Gradle signing securely before any release build. Do not upload debug builds as production or treat debug keys as proof of publisher identity. No release key was created or exposed in this task.
