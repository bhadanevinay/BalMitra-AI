# BalMitra AI

**Capture. Listen. Understand.** A native Kotlin/Compose educational app inspired by the supplied lavender, cartoon-led UI reference.

This delivery is an explicitly labeled **synthetic offline demo**. Real child onboarding and cloud AI/remote narration are blocked by provider eligibility and missing compliant parental verification. No paid billing, cloud resources or live AI requests have been activated. See [provider decisions](docs/provider-limits.md) and [known limitations](docs/privacy-security.md).

## Try the app

Install `artifacts/BalMitraAI-debug.apk` on Android 7.0/API 24 or later. Choose English, हिन्दी or मराठी → Continue → Explore the offline demo → read the privacy notice → Continue with synthetic data → choose a standard, language and companion → finish/skip the tutorial.

Use **Type a Topic** or the offline discovery shelf for **water cycle, fractions, solar system or plants** in any of the three languages. Other topics give an explicit demo-boundary error. CameraX/Photo Picker supports a local preview, crop and rotation; **Use a synthetic sample** opens the bundled water-cycle lesson, clearly without claiming OCR. Push-to-talk uses on-device recognition if available; otherwise edit/type the transcript. Narration uses a matching installed offline device voice; no voice downloads or audio playback start automatically.

Each lesson includes examples, recap and three questions. Answer cards give explanatory feedback. History/progress reflect actual actions, remain separate across up to three fictional profiles, and expire after 15 days. Replay and quiz retry use no new slot. The demo parent dashboard changes profile settings and app language, deletes data and withdraws/reset demo consent. Its controls explicitly affect synthetic data; they are not a real adult-verification mechanism.

## Source and build on Windows

Open **`android/`** in your existing Android Studio. This machine's SDK is `C:\Users\bhada\AppData\Local\Android\Sdk`. `android/local.properties` is generated locally and excluded from Git. Elsewhere, let Android Studio generate it or set `sdk.dir` using escaped Windows drive separators.

The checked-in wrapper uses Gradle 8.13 / AGP 8.13.2, Kotlin 2.1.20 and stable compile/target API 36; minimum API 24. Existing JDK 21 runs the build, with Java/Kotlin bytecode target 17. No replacement Android Studio installation is needed.

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest  # with a booted emulator/device
.\gradlew.bat :app:signingReport
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

The native output is `android/app/build/outputs/apk/debug/app-debug.apk`; the delivery copy is `artifacts/BalMitraAI-debug.apk`. Package: `in.balmitra.ai`, version `0.1.0-demo` / code 1. A production release APK requires the owner's external release keystore and signing configuration. Debug signing is for development only.

## Backend and infrastructure

`backend/` contains the runnable Express/TypeScript API, strict schemas, Firebase authorization, transaction-backed quotas/idempotency, synthetic provider, private audio URL/deletion client and cleanup jobs. The Android demo intentionally runs locally without backend synchronization.

Use Node 24 LTS **>=24.12**. This workspace has checksum-verified portable Node 24.24.0 under ignored `tools/runtime/node-v24.24.0-win-x64`; the older system Node has not been replaced. For this session:

```powershell
$env:PATH = 'D:\BalMitra Ai\tools\runtime\node-v24.24.0-win-x64;' + $env:PATH
cd backend
npm.cmd ci
npm.cmd run typecheck
npm.cmd run lint
npm.cmd test
npm.cmd run test:rules
npm.cmd run build
```

Copy root `.env.example` to `backend/.env`; populate separate random demo/session and cleanup secrets. Leave provider flags **false** and both provider budgets **0**. `npm.cmd start` loads that private file. Use `.env` server-only secrets; Android build properties accept only a backend HTTPS URL and public Firebase client configuration.

[Deployment instructions](docs/deployment.md) cover Firebase Spark, OAuth fingerprints, Supabase private bucket, free Render deployment, authenticated deletion scheduler and signing. No owner accounts/credentials are present and no deployment is claimed.

## Repository guide

- `android/`: frontend, Room/DataStore, camera, voice/TTS, Compose and policy tests.
- `backend/src/`, `backend/tests/`, `backend/content/`: API, providers, durable stores and synthetic educational fixtures.
- `infra/`: deny-all Firestore rules/indexes and private Supabase bucket SQL.
- `tools/generate_assets.py`, `tools/generate_content.py`, `tools/generate_fonts.py`: reproducible original art, localized resources/content and OFL static font instancing.
- `assets/manifest.json`, `assets/LICENSE.txt`, `assets/licenses/`: 14 original illustrations (CC0) and bundled font licenses (OFL).
- `docs/`: architecture, provider eligibility, privacy, deployment, test report and acceptance coverage.
- `artifacts/`: APK, checksum, test evidence and screenshots. Old failed-run logs remain as diagnostic evidence; the test report identifies the final results.

Run the artwork/content scripts with Python 3.12 and Pillow; font instancing also needs fonttools. Regeneration is optional for Android builds because the assets are bundled. There are no remote stock-image dependencies, paid image APIs, analytics or ads.
