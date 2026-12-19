# OpenMini release and in-app updates

OpenMini's **Settings → Cập nhật** screen checks the GitHub Releases API for the selected Stable or Nightly channel. It downloads the APK and the updater manifest, verifies SHA-256, checks package name/version code, compares the APK signing certificate with the installed app, then opens Android's package installer. Android always asks the user to confirm installation.

## One-time signing setup

All installable updates must be signed with the **same private signing key**. Never generate a new key for each release, commit the keystore, or place its passwords in the repository.

Create a dedicated Android upload keystore in a safe location:

```bash
keytool -genkeypair -v \
  -keystore openmini-release.jks \
  -alias openmini-release \
  -keyalg RSA -keysize 4096 -validity 10000
```

Back up the keystore and passwords in a password manager/offline secure storage. Loss of this key prevents in-place updates signed with the old key.

Add these four **Repository Actions secrets** in GitHub → Settings → Secrets and variables → Actions:

- `OPENMINI_KEYSTORE_BASE64`: Base64 of the complete `openmini-release.jks` file.
- `OPENMINI_STORE_PASSWORD`: keystore password.
- `OPENMINI_KEY_ALIAS`: `openmini-release` (or the alias chosen above).
- `OPENMINI_KEY_PASSWORD`: key password.

Linux/macOS: `base64 -w 0 openmini-release.jks` (on macOS use `base64 < openmini-release.jks | tr -d '\\n'`). PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("openmini-release.jks"))`.

Do not paste the keystore or passwords into chat, source files, workflow logs, or commits.

## Publish a release

Open Actions → **Publish OpenMini Release** → Run workflow.

For Stable:
- Tag: `v0.2.1`
- Version name: `0.2.1`
- Version code: a number greater than every previously published build, e.g. `3`
- Channel: `stable`

For Nightly:
- Tag: `nightly-20261219.1`
- Version name: `0.2.1-nightly.20261219.1`
- Version code: the next globally increasing number
- Channel: `nightly`

Version code must increase across **both** channels; Android does not allow installing an APK with a lower version code over a newer one. Stable releases are regular GitHub Releases. Nightly releases are marked as prereleases. The workflow publishes the signed APK plus `openmini-update.json`, which contains the package, version, channel, minimum SDK, APK asset name, and SHA-256 digest.

Do not re-use an existing tag or release. Publish a new version code for every update.

## First install / migration from Debug

Existing CI Debug APKs are signed with a debug certificate, not the persistent Release key. Android will not permit a Release APK to update such an installation. The updater detects this and refuses the install instead of silently failing.

For the first transition, install the first signed Release APK manually after removing the old Debug app. **Uninstalling the Debug app deletes its private app data**, including local chat history and preferences. Export any data that you need before uninstalling; the current settings JSON backup does not include chat history or API keys. After the first signed Release is installed, subsequent Stable/Nightly builds signed with the same key can update in place.

## Security behavior

- HTTPS-only GitHub API and asset downloads.
- Only GitHub release asset hosts are accepted, including GitHub's asset redirect host.
- APK size is capped at 250 MB; partial downloads are discarded.
- SHA-256 must match the release manifest.
- Package name and version code are checked against the manifest.
- Installed and downloaded APK signing certificates must match.
- The APK is stored only in the app's cache directory and exposed to Android Installer using a scoped FileProvider URI.
- No silent installation: Android's installer confirmation remains required.

## Current availability

The repository may have no Releases until the signing secrets are configured and the first release workflow has been run. The updater reports this clearly; a successful Debug build alone does not create an installable update feed.
