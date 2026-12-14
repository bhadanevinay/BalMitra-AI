# Privacy, security and launch limitations

The distributed debug build is a **synthetic offline demo**, not a public child-data service. No real child data was used in tests. There are no ads, analytics, crash-reporting SDKs, purchases, public profiles, feeds, rankings or streaks. Internet, camera, microphone and network-state are the only declared permissions; camera/microphone are optional and prompted when used. No contacts, location or broad storage access is requested.

## Enforced controls

- API Firebase identity/ownership checks; production consent and provider gates fail closed. Demo HMAC sessions have an isolated namespace and 24-hour expiry and are not Firebase identities.
- Strict Zod schemas and JSON/multipart limits; corrupt/oversized images rejected; no HTML execution; no raw prompt/photo/audio logs. Safe educational strings only are rendered.
- Atomic quotas, persistent idempotency fingerprints, one active generation/profile, cooldown and bounded leases. No external provider call or paid-resource activation is reachable.
- Deny-all Firestore client rules. Supabase private bucket with no anon/authenticated object policies. Service credentials stay on the server. Existing bucket policies must still be audited by the owner.
- HTTPS-only mobile networking, no cleartext exception, bounded requests and cancellation. Backend hosts behind platform TLS; localhost HTTP is used only by automated tests.
- No Android backups or device-transfer copies of the private database/preferences. SDK-managed auth storage, no custom token cryptography. Cache and histories clear on deletion; temporary capture files delete after use/cancel or stale-cache cleanup.
- Absolute 15-day expiry on server and device. A persisted clock watermark blocks saved content when the clock moves backward by more than two minutes. Production offline access is not enabled because stale consent cannot be safely validated.
- Withdrawal disables access before cleanup. Deletion failures remain pending for retry. Short-lived previously issued audio URLs may stay usable until object deletion or their brief expiry.

## Threats and remaining production work

Broken ownership, consent forgery, quota races, idempotency replay and expiry bypass have automated tests. Malicious file handling is bounded but no heuristic guarantees that a picture is complete, personal-data-free or readable. On-device Devanagari OCR/redaction has **not** been validated, so real photo forwarding is disabled. Free provider plans do not resolve their child-directed terms or retention obligations.

No compliant parent verifier, cloud credentials, eligible live education provider, remote voice license, storage/egress accounting, production scheduler or release keystore is available. Public launch is blocked. A consent checkbox, arithmetic puzzle, Google login or demo parent panel must never be repurposed as adult/authority verification. The demo parent gate explicitly describes its synthetic scope.

Before a production release, obtain qualified Indian DPDP/child-data legal review; establish a proportionate verifiable-consent process and withdrawal/expiry policy; independently review educational language/pronunciation; complete mobile authenticated cloud synchronization, privacy-safe OCR/redaction and provider output safety tests; implement provider-specific credit/token/egress ceilings and orphan-upload cleanup; provision scheduler monitoring; complete Firebase Auth account revocation/deletion; penetration-test and conduct physical-device/TalkBack/low-memory audits. Debug signing is not production signing.

Production logs should contain request IDs, route/error codes and aggregate operational counts only, with a short configured retention. Render free logs, Firebase auth records, provider logs and physical backups may have separate policies. Do not promise exact physical deletion until those are verified. The scheduler route returns counts only and never lesson content.
