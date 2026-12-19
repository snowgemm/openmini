# OpenMini Crash Reporting Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (- [ ] ) syntax for tracking.

**Goal:** Add opt-in Android crash diagnostics that safely submit metadata to a Cloudflare Worker and create deduplicated GitHub Issues in snowgemm/openmini.

**Architecture:** Android reads the system's historical process-exit records on the next launch, persists only a bounded allowlisted report queue, and submits reports only after the user explicitly enables public reporting. A Cloudflare Worker strictly validates and rate-limits submissions, then uses a server-side fine-grained GitHub token to create or update a public issue in the fixed repository.

**Tech Stack:** Kotlin, Android SDK minSdk 26 / compileSdk 35, Jetpack Compose, AndroidX lifecycle/coroutines already in the repo, JUnit 4, Cloudflare Workers (ES modules), Node.js built-in test runner, GitHub REST API.

**Spec:** docs/superpowers/specs/2026-12-19-openmini-crash-reporting-design.md

## Global Constraints

- Never change Rust streaming, UniFFI callbacks, or the Send path in this diagnostics-only change.
- Keep API keys, chat content, prompts, arbitrary exception text, raw tombstones, and device-unique identifiers out of all outbound reports.
- Android API 30 is the minimum for historical process-exit records; API 26–29 must show unsupported, not fabricate data.
- Native tombstone traces are available from API 31 in supported cases but remain local and are never automatically uploaded.
- Auto-report is opt-in and clearly warns that GitHub Issues are public.
- GitHub credential exists only as Cloudflare Worker secret GITHUB_TOKEN; minimum permission is Issues read/write on snowgemm/openmini.
- The Worker fixes the repository and labels server-side; clients cannot submit arbitrary GitHub content.
- No new runtime dependency unless an existing platform API cannot meet the requirement.
- Preserve existing CI and require tests/builds to pass before merge.

## Review Focus

- Android API 26–29: no call to API 30 methods and a clear unsupported status.
- Android API 30: Java crash / ANR metadata can be collected when trace is absent.
- Android API 31+: native crash can be reported without uploading protobuf tombstone bytes.
- Multiple launches: the same exit timestamp must not enter the pending queue repeatedly.
- Network failure / missing Worker credentials: app remains usable and reports remain pending without exposing sensitive content.

---

### Task 1: Crash report policy and tests

**Files:**
- Create: android/app/src/main/java/com/snowgemm/openmini/diagnostics/CrashReportPolicy.kt
- Create: android/app/src/test/java/com/snowgemm/openmini/diagnostics/CrashReportPolicyTest.kt
- Modify: android/app/build.gradle.kts only if JUnit 4 is not already available.

**Interfaces:**
- CrashReportPolicy.reasonForExit(reason: Int): CrashReason?
- CrashReportPolicy.isSupported(apiLevel: Int): Boolean
- CrashReportPolicy.fingerprint(report: CrashReport): String
- CrashReport contains only the allowlisted fields defined in the spec.

- [ ] **Step 1: Write failing unit tests** for reportable reason mapping, ignored normal/system exits, API 29 unsupported vs API 30 supported, and stable fingerprint generation.
- [ ] **Step 2: Run** gradle --no-daemon :app:testDebugUnitTest in android/; verify failures are caused by missing policy types/functions.
- [ ] **Step 3: Implement** the minimal pure Kotlin policy and bounded data model without Android service calls.
- [ ] **Step 4: Re-run** the targeted unit tests and confirm they pass.

### Task 2: Android collection, queue, and explicit opt-in UI

**Files:**
- Create: android/app/src/main/java/com/snowgemm/openmini/diagnostics/CrashDiagnosticsRepository.kt
- Create: android/app/src/main/java/com/snowgemm/openmini/diagnostics/CrashReportUploader.kt
- Modify: android/app/src/main/java/com/snowgemm/openmini/MainActivity.kt
- Modify: android/app/src/main/java/com/snowgemm/openmini/ui/screens/SettingsScreen.kt
- Modify: android/app/build.gradle.kts for a non-secret BuildConfig endpoint field if needed.

**Interfaces:**
- CrashDiagnosticsRepository.collectPreviousExits() records only filtered exits on API 30+ and deduplicates by timestamp.
- CrashDiagnosticsRepository.setAutoUploadEnabled(Boolean) persists explicit consent.
- CrashDiagnosticsRepository.pendingReports() returns at most 10 sanitized reports.
- CrashReportUploader.uploadPending() sends a strict JSON payload over HTTPS on IO; successful report IDs are removed, failures remain queued.
- MainActivity triggers collection and upload asynchronously without blocking startup or Send.

- [ ] **Step 1: Add unit tests** for queue deduplication, bounded queue retention, consent default-off, and successful-vs-failed upload queue transitions where separable from Android framework calls.
- [ ] **Step 2: Run tests and confirm RED** for missing repository behavior.
- [ ] **Step 3: Implement** the repository using private SharedPreferences and Android's historical exit API behind an SDK guard. Inspect getTraceInputStream() only to record availability; never serialize trace bytes.
- [ ] **Step 4: Implement** a no-dependency HTTPS uploader with finite connect/read timeouts, strict request fields, no request logging, and retained pending entries on failure. A blank endpoint disables network upload.
- [ ] **Step 5: Integrate** asynchronous startup collection and a Diagnostics section in Settings with API support status, pending count, an explicit public-reporting consent dialog, and an enable/disable switch.
- [ ] **Step 6: Run** Android unit tests, debug build, and git diff --check.

### Task 3: Cloudflare Worker and contract tests

**Files:**
- Create: infra/cloudflare/crash-reporter/src/index.mjs
- Create: infra/cloudflare/crash-reporter/src/index.test.mjs
- Create: infra/cloudflare/crash-reporter/wrangler.toml

**Interfaces:**
- validateCrashReport(value) returns a canonical allowlisted report or a validation error.
- Worker accepts only POST /v1/crash-reports; unsupported methods/paths fail closed.
- GitHub repo, issue title, body template, and labels are fixed server-side.
- Rate limiter binding: 10 requests per 60 seconds per client IP key (Cloudflare per-location best-effort).
- GITHUB_TOKEN is read only from the Worker environment.

- [ ] **Step 1: Write Node built-in tests** for valid payload, unknown keys, arbitrary text rejection, invalid enum, invalid timestamp/version, oversized body, missing token, rate-limit rejection, issue creation, and duplicate fingerprint comment behavior.
- [ ] **Step 2: Run** node --test infra/cloudflare/crash-reporter/src/index.test.mjs; verify the test runner reaches the not-yet-implemented exports and fails.
- [ ] **Step 3: Implement** strict parsing and allowlisting; cap body size; apply rate limiter before GitHub calls; use only GitHub API calls to the fixed snowgemm/openmini repository.
- [ ] **Step 4: Re-run** Worker tests and confirm all paths pass. Verify no caller-supplied arbitrary content enters an issue.
- [ ] **Step 5: Set Wrangler configuration** with the fixed script name, compatibility date, and rate-limiter binding; no secrets or account IDs are committed.

### Task 4: CI, deployment configuration, and operator documentation

**Files:**
- Modify: .github/workflows/build-apk.yml
- Create: docs/CRASH_REPORTING.md
- Modify: README.md only to link the diagnostics guide if appropriate.

- [ ] **Step 1: Add a CI step** to run the Worker Node tests on pull requests before the Android debug build.
- [ ] **Step 2: Document** the Worker deployment, activating the workers.dev subdomain, adding GITHUB_TOKEN as a Cloudflare secret, the exact minimum GitHub token scope, public-data behavior, and manual endpoint verification.
- [ ] **Step 3: Verify** the docs never instruct users to put a token in Android, Git, chat, or build variables.
- [ ] **Step 4: Run** workflow syntax review and all test commands available.

### Task 5: Security review and pull request

**Files:** all changed files in this plan only.

- [ ] **Step 1: Run** git diff --check, review changed files and ensure no unrelated Rust/Send modifications.
- [ ] **Step 2: Run** VisionEdge AIScan on the public repository and scan changed Worker/Kotlin source where supported.
- [ ] **Step 3: Verify** Android PR workflow and Worker tests with actual GitHub Actions results. Record any blocked/unrun checks honestly.
- [ ] **Step 4: Create one coherent commit** on feature/crash-reporting and open a draft PR to main.
- [ ] **Step 5: Do not merge or claim live reporting until Cloudflare deployment, workers.dev URL, and server-side GITHUB_TOKEN are configured and an end-to-end sanitized test creates/updates a GitHub Issue.

## Deployment blockers to close after code review

- The `workers.dev` subdomain `openmini-crash` is already active; deploy the Worker before enabling client uploads.
- No GitHub Fine-grained PAT is available to this Worker yet. The repository owner must create a token scoped to snowgemm/openmini with Issues read/write and add it to the Worker as secret GITHUB_TOKEN. Never paste it into the repository or APK.
- The Worker must be deployed as `openmini-crash`; verify its route before enabling uploads.
