# Crash reporting deployment

## Data and consent

The Android client reads historical process-exit metadata on Android 11 (API 30) and later. It retains at most 10 pending reports on-device. Automatic upload is **off by default** and is enabled only after an explicit confirmation in **Settings → Diagnostics**.

GitHub Issues in `snowgemm/openmini` are public. A submitted report contains only:

- OpenMini app version and version code
- Android API level and supported ABI
- One allowlisted exit reason
- Exit timestamp
- Whether Android exposed a local trace stream

The client never uploads the trace stream, stack traces, logcat, prompts, conversations, model responses, API keys, access tokens, account identifiers, or device identifiers. The Worker rejects unknown fields and fixes the repository and issue label server-side.

## Cloudflare Worker

The Worker name is `openmini-crash`; the account's `workers.dev` subdomain is `openmini-crash`. Its endpoint is:

`https://openmini-crash.openmini-crash.workers.dev/v1/crash-reports`

Deploy from `infra/cloudflare/crash-reporter` with Wrangler:

```sh
npx wrangler deploy
```

The Worker uses a Cloudflare Rate Limiting binding configured for 10 requests per 60 seconds per client IP key. Cloudflare documents this limit as approximate and scoped per Cloudflare location; it is not a strict global quota.

## GitHub credential

The Worker requires a Cloudflare secret named `GITHUB_TOKEN`. Create a GitHub Fine-grained personal access token restricted to:

- Repository access: only `snowgemm/openmini`
- Repository permissions: **Issues — Read and write**

Set it as a Worker secret from the Worker directory:

```sh
npx wrangler secret put GITHUB_TOKEN
```

Enter the token only into Wrangler's secure prompt. Never put it in Android, Gradle build variables, Git, source files, issue reports, or chat. The APK contains only the public Worker endpoint. Without the secret the Worker fails closed with HTTP 503 and the Android client retains the report locally.

## Validation

Worker unit/contract tests run with:

```sh
node --check src/index.mjs
node --test src/index.test.mjs
```

After deploying and setting the secret, test with a synthetic, allowlisted report only. Confirm the GitHub Issue contains only the fields listed above and that a repeat report updates the matching issue rather than creating another. Do not use a real device log or real conversation as a test payload.

## Disable reporting

Turn off **Settings → Diagnostics → Automatic GitHub reports** at any time. Pending reports remain local and will not be sent while this setting is off. They can be removed by clearing OpenMini's app storage.
