# Test report — 14 December 2026

## Delivered build

- Installable development APK: `artifacts/BalMitraAI-debug.apk`
- Package `in.balmitra.ai`, version `0.1.0-demo`, code `1`; min SDK 24, target/compile SDK 36.
- **28,015,507 bytes** (26.72 MiB).
- SHA-256: `acddc8e402876a1466f64ddb63a99ee8181002854484e7b60ac30c688bc8b1d0`.
- `apksigner verify --print-certs`: passed; Android Debug certificate. Public fingerprints are in `artifacts/apk-signature.txt`. No production release key was supplied or created.
- Final `adb install -r`: **Success** on API 36; `am start -W`: **Status: ok**, cold launch completed. Evidence: `artifacts/apk-install.txt`.
- Earlier APKs also installed and ran during API 24 and API 37 tests. No physical device was connected; physical-device installation is not claimed.

## Final automated results

| Check | Result | Evidence |
| --- | --- | --- |
| Backend clean `npm ci` using portable Node 24.24.0 | Passed; lockfile reproducible | `artifacts/backend-clean-install.log` |
| Backend TypeScript typecheck, ESLint, build | Passed | Repository scripts executed after final backend edits |
| Backend unit, HTTP integration, mock private-audio transport | **43 passed** | `artifacts/backend-tests.json` |
| Firestore deny-all rules in local emulator 1.22.0 | **2 passed** | `artifacts/firestore-tests-final.log` |
| Android `:app:assembleDebug` | Passed | `artifacts/android-api36-final.log`, APK exists and signature verifies |
| Android `:app:testDebugUnitTest` | **5 passed** | `android/app/build/test-results/testDebugUnitTest/` |
| Android `:app:lintDebug` | **0 errors, 44 warnings** | `artifacts/android-final-build.log`, `android/app/build/reports/lint-results-debug.html` |
| API 24 / Android 7, Nexus 5 profile, 360 dp width, 1 GB configured RAM | **7 passed** | `artifacts/android-api24-final.log`, `artifacts/test-results/api24/` |
| API 36 / Android 16, Pixel profile | **7 passed** | `artifacts/android-api36-final.log`, `artifacts/test-results/api36/` |
| Existing API 37 / Android 17 Medium Phone emulator | **7 passed** | `artifacts/android-ui-corrected.log`, `artifacts/test-results/api37/` |
| Runtime npm dependency audit | **0 vulnerabilities** | `artifacts/npm-audit-production.json` |
| Full npm dependency audit | **13 moderate, 0 high, 0 critical** (Firebase CLI development dependencies) | `artifacts/npm-audit.json` |
| Source/APK credential-pattern scan; resource parity | **No credential findings; all 196 strings in all three languages** | `artifacts/source-audit.json` |
| Compiled backend local startup / health | `npm start` started synthetic mode; `/health` returned `{"status":"ok"}` | Observed tool output; server stopped after smoke check |

The normal backend suite intentionally skips the two emulator-only rule cases; both were run separately and passed. Android final suites have no skipped or failed cases. APK license assets were inspected inside the archive: artwork CC0 and both font OFL notices are included.

## What the tests exercise

Backend tests cover real-login/consent blocking, forbidden provider flags, disabled remote narration, forged verified consent, ownership, profile limits, PII/injection/multiple-topic rejection, legitimate biology, all 36 authored topic/language/level variants, invalid contracts and answer IDs, deterministic scoring, quota races/cooldown/daily reset, idempotency conflicts/replay, cache expiry, durable restart, withdrawal, owner-only deletion status, descendant cleanup and retry, corrupt/large images, resize and EXIF stripping. Mock audio tests cover signing lifetime, expired lessons, bad origins and upstream failure without real storage credentials or provider credits.

Android tests exercise language choice before login and persistence across recreation, English/Hindi/Marathi rendering, full synthetic onboarding, typed lesson, three-question feedback/scoring, saved history/progress, camera synthetic preview/rotate/crop without granting camera permission, profile switching/isolation/deletion, Room persistence, cache replay, clock rollback and bounded image export. Core unit tests cover expiry boundaries, input policy, class levels, quiz IDs and Unicode normalization. Screenshots were visually inspected; no child data was used.

## Errors found and resolved

Initial missing resources and a Compose annotation/import error were fixed during implementation. Lint found API 31-only calls/style attributes and Windows property escaping; those were corrected with runtime/versioned-resource guards and proper SDK path escaping. API 37 initially exposed old Espresso input-reflection incompatibility; stable AndroidX test 1.7/Espresso 3.7 fixed it. Expanded camera testing caught a lost activity-result owner caused by the localized context; an explicit owner now fixes camera/mic launchers. Test setup was corrected to clear synthetic data before activity launch rather than restoring stale navigation, and tests now await asynchronous profile saves. API 24/36 first-boot offline/package-service failures were rerun after verified boot readiness. Final results above supersede those diagnostic failed runs.

Dependency scanning found vulnerabilities in initially chosen packages. Runtime packages were upgraded; the Firebase CLI's tar dependency was pinned to a patched version. Remaining moderate advisories are confined to development tooling and are disclosed. Lint warnings include newer available tool/dependency versions, the supported API 36 target versus the latest SDK, unused future-facing resources, KAPT/KSP guidance, formatting and optional KTX suggestions. They have not been hidden by a lint baseline.

## Explicitly unverified / blocked

No live Google/Firebase login, real parental verification, child AI traffic, multimodal OCR, Gemini model output/timeout/repair, ElevenLabs synthesis/credits/pronunciation, actual Supabase signing/upload/expiry, deployed Render endpoint, external scheduler, physical cloud deletion or production Firebase Auth deletion was tested. Those integrations are disabled or unconfigured. No real child profiles, photos or recordings were used. The private audio tests use mocked transport only.

A human educator/translator/pronunciation review, live on-device speech recognition in all three languages, full microphone/camera permission-denial and gallery matrix, actual missing/installed TTS voice combinations, TalkBack audit, 200% font-scale audit, tablet/landscape review, sustained low-memory/process-death tests, network-loss recovery on deployed infrastructure and a real physical-device smoke test remain unexecuted. This demo is **not production-ready**.

See [acceptance coverage](acceptance-coverage.md), [provider gate](provider-limits.md), [privacy/security](privacy-security.md) and [deployment](deployment.md) for the exact boundaries and next owner steps.
