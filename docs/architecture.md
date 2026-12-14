# Implementation and decisions

BalMitra AI 0.1.0-demo is a native Android application with a runnable synthetic backend. The supplied reference inspired the lavender background, rounded elevated cards, colorful subjects, original cartoon companions, purple actions and floating navigation. It is not a reproduction of the reference.

## Android

Kotlin, Compose Material 3, Navigation Compose, MVVM, immutable StateFlow state and manual dependency injection. Room keeps separate profile histories and actual quiz results. DataStore persists language before login, selected profile, tutorial and demo consent state. CameraX and Photo Picker feed a private image pipeline with bounds checks, sampled decoding, EXIF orientation handling, crop, rotation, blur heuristic and fresh metadata-free JPEG encoding below 2 MiB/1920 px. Image decoding/encoding runs off the main thread. A real photo is never claimed to be OCR'd by this demo.

Speech uses Android's on-device recognizer only on supported devices (API 31+). Permission is requested after an explanation; input stops after 30 seconds and on lifecycle stop. The transcript is editable. Network recognition is intentionally unavailable without real consent. No raw recording is retained. Device narration selects an installed offline voice matching the language; missing voices lead to an explicit installer choice. TTS uses real sentence completion callbacks, sentence navigation, pause, replay and speed. It never pretends to have timestamp alignment or MP3 seeking. Media3 recorded-audio controls exist behind the remote-provider boundary, which is closed in this build.

All 196 interface strings have English/Hindi/Marathi resources. Bundled OFL fonts and 14 original procedural illustrations work without a network. Compose transitions are short and respect the system animation scale; there is no perpetual mascot animation. The light pastel theme is intentional; night mode does not invert lesson colors.

Only synthetic profiles (`Explorer`, `Mitra`, `Asha`) can be created in demo. The offline catalog has four original topics, three teaching levels per language (36 variants) plus alternate examples. Each lesson contains three validated questions with varied correct positions. Unsupported topics produce an explanation of the demo boundary. Saved lesson replay and quiz retry do not generate new content or extend expiry. Follow-up actions open authored variants; they are not cloud AI.

## Backend

Express 5, Node 24 LTS, TypeScript and Zod. Routes are under `/v1`; errors include a code, localization key, retryable flag and request ID. Firebase Admin verifies ID tokens/revocation. Parent identity and authorization derive from verified tokens, never body UID. Production onboarding is fail-closed, even if an operator inserts a `verified` Firestore record, because neither provider eligibility nor a compliant parent verifier exists.

`Store` provides atomic transactions. `FirestoreStore` stages writes after reads to respect Firestore transaction rules. `DemoStore` serializes transactions and atomically renames a private JSON file; it is exclusively for synthetic data. The Android demo uses Room locally and is independent of backend availability. It does **not** sync demo data to cloud.

Reservations atomically check profile, parent and synthetic global buckets and record idempotency fingerprints and 90-second leases. External work is outside transaction callbacks. Duplicate keys with changed requests are rejected. Attempted requests are not blindly retried/refunded. Pre-attempt cancellation refunds unspent reservations. Cache keys include parent/profile, normalized topic, standard, language, action and content version. No child-derived cross-account cache exists.

Fifteen-day expiry is absolute from creation. Server reads check expiry regardless of physical cleanup. Quiz results and progress use only unexpired lessons. Audio signing is owner/consent checked and limited to five minutes or remaining lesson life. Withdrawal revokes access immediately; durable cleanup jobs handle descendants and audio with retry. Account cleanup currently deletes application records; production Firebase Auth user deletion/revocation remains blocked and must be integrated with an eligible onboarding release.

## Hard boundaries

Gemini and ElevenLabs adapters return explicit eligibility failures/native fallback. They do not contain a hidden endpoint or a synthetic-account bypass to live APIs. No model ID, voice or credit factor has been guessed. A future eligible provider requires a reviewed adapter, privacy/redaction tests, atomic global RPM/RPD/token/credit budgets, an approved parent verifier, server-authorized mobile repository wiring and deployment validation. Those production capabilities are not claimed complete by this demo.

The first SDK inspection found API 34/35/36/37.0, Build Tools 34/36/37, JDK 21 and existing Gradle caches. Build uses installed stable API 36, min API 24, AGP 8.13.2, Gradle 8.13 and bytecode target 17 on the existing JDK 21. AGP downloaded Build Tools 35 into the existing SDK. [AGP's compatibility table](https://developer.android.com/build/releases/agp-8-13-0-release-notes) supports this toolchain; no Android Studio replacement was installed. Portable Node 24.24.0 was checksum verified from nodejs.org because updated Firebase test dependencies require Node >=24.12. The system Node installation is untouched.
