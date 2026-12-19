# OpenMini Crash Reporting Design

**Date:** 2026-12-19  
**Repository:** snowgemm/openmini

## Intent

OpenMini currently exits to the Android launcher when the user taps Send. The native/FFI crash is not yet diagnosed, and the user cannot collect ADB logs. Add an on-device diagnostic pipeline that records a previous process failure after the next launch and, only after explicit opt-in, submits a minimal sanitized report to a Cloudflare Worker. The Worker creates or updates a public GitHub Issue in this repository so maintainers can investigate and prioritize real device failures.

## Goals

- Detect prior app process exits on Android 11+ using ActivityManager.getHistoricalProcessExitReasons().
- Identify Java crash, native crash, ANR, and initialization failure; ignore normal exits and system/user-requested stops.
- Persist a bounded queue of report metadata so temporary network failures do not lose reports.
- Offer an explicit opt-in setting. The setting must explain that uploaded reports become public GitHub Issues.
- Send only allowlisted metadata: app version, version code, Android API level, ABI, exit category, timestamp, and whether a system trace was available.
- Use a Cloudflare Worker as the only public endpoint; GitHub credentials remain in a Worker secret.
- Deduplicate repeated reports by a deterministic fingerprint and rate-limit incoming requests.
- Keep an offline diagnostics view and never require ADB.

## Non-goals

- Do not change the Send, Kotlin-to-UniFFI, Rust streaming, or callback code while the crash cause is unknown.
- Do not upload raw tombstone protobufs, stack dumps, arbitrary exception descriptions, logcat, conversation text, prompts, model output, API keys, endpoint credentials, account identifiers, or device-unique identifiers.
- Do not add Firebase Crashlytics, Sentry, or another telemetry vendor.
- Do not promise historical crash collection on Android 8–10 (API 26–29), where this platform API is unavailable.

## Approaches considered

1. **GitHub API directly from the APK:** rejected. It would require shipping a GitHub credential in a public APK, where it can be extracted and abused.
2. **Cloudflare Worker → GitHub Issues:** selected. The APK contains only a public HTTPS endpoint; the Worker validates a strict payload, applies rate limiting, uses a server-side fine-grained GitHub token, and writes to the fixed repository. This directly supports the requested development workflow.
3. **Third-party crash telemetry:** rejected for this iteration. It adds another data processor and dashboard when GitHub Issues is the required destination.

## Android behavior

- Android API 30+: read a bounded number of historical exit records for this package and filter only reportable crash categories.
- Android API 31+: system tombstone availability for native crashes may be detected, but the raw trace must remain local and must not be uploaded automatically.
- Android API 26–29: show that historical process-exit diagnostics are unsupported.
- Use a persistent, bounded queue and remember processed exit timestamps to avoid duplicate collection after every app launch.
- Automatic upload is disabled by default. Enabling it requires an explicit confirmation that the report will be public. Users may disable it at any time.
- Upload on an IO dispatcher with bounded request timeouts; retain pending reports on failure and retry on a later launch. Never block app startup or message sending.
- Do not install a process-wide uncaught-exception handler in this iteration; Android's exit history is the source of truth for native and Java process deaths.

## Report contract and privacy

The Android client sends a versioned JSON payload containing only:
- schemaVersion
- appVersion (strictly bounded printable version string)
- versionCode
- androidApi
- abi (one value from Android's supported ABI list)
- reason (fixed enum: java_crash, native_crash, anr, initialization_failure)
- occurredAt (Unix milliseconds)
- traceAvailable (boolean)

The Worker rejects unknown keys, over-sized requests, invalid enum values, malformed timestamps, and invalid metadata. It never forwards request headers, IP addresses, or arbitrary client text into the GitHub issue. A deterministic fingerprint groups the same app-version/category/platform combination; no unique install ID is collected. The Worker uses a Cloudflare Rate Limiting binding (best-effort per Cloudflare location) before contacting GitHub.

## GitHub behavior

- Fixed target: snowgemm/openmini; never accept repository name, issue title, labels, or body supplied by the client.
- Require a server-side GITHUB_TOKEN secret, a fine-grained token scoped only to snowgemm/openmini with Issues read/write permission.
- Create an issue with the bug and crash-report labels when no matching fingerprint exists; otherwise add a minimal occurrence comment to the existing issue.
- If GitHub credentials are absent, return a safe service-unavailable response and do not persist request data.
- A public repository means issue content is public. The content is limited to the allowlisted fields above.

## Deployment and configuration

- Worker source and Wrangler configuration live in infra/cloudflare/crash-reporter/.
- The app's Worker URL is a non-secret Gradle/BuildConfig value. It must not contain any credential.
- The Worker URL is configured only after the Worker is deployed. Deployment is not considered complete until the public endpoint responds correctly and GITHUB_TOKEN is installed as a Worker secret.
- The GitHub token is never placed in Git, app resources, BuildConfig, workflow logs, or the APK.

## Verification

- Unit tests cover crash-reason filtering, unsupported API behavior, payload bounds, fingerprint stability, and queue deduplication where practical.
- Worker tests cover strict schema validation, unknown-field rejection, malformed payloads, missing credentials, rate limiting, GitHub issue creation, and duplicate grouping.
- GitHub Actions must run the Android unit tests/build and Worker Node tests on the feature PR.
- Run the security scanner on the public repository and changed Worker/Kotlin code.
- Do not call the original Send crash fixed. This feature only provides diagnostics; the actual crash remains unverified until a real report identifies it.
