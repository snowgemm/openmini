# OpenMini Android updates

OpenMini uses the same two-stage release pipeline as Nexora:

1. **Build OpenMini Android** tests Rust and Android, builds signed ABI-specific APKs on trusted pushes, and uploads an immutable Actions artifact.
2. **Publish OpenMini Android Releases** runs only after a successful build. It verifies the exact source commit, manifest, APK sizes and SHA-256 checksums, then publishes the Stable or Nightly channel.

## Channels

- **Nightly** follows pushes to `main` and updates the fixed GitHub Release tag `nightly`. It is marked as a prerelease.
- **Stable** follows version tags such as `v0.2.1` and updates the fixed GitHub Release tag `stable`. It is the latest stable release.
- APKs are split for `arm64-v8a` and `armeabi-v7a`; the updater selects the device ABI.
- Both channels use the same persistent signing key and a globally increasing Android versionCode.

## Signing setup

Configure these four Repository Actions secrets before the first trusted push or version tag:

- `OPENMINI_KEYSTORE_BASE64`
- `OPENMINI_STORE_PASSWORD`
- `OPENMINI_KEY_ALIAS`
- `OPENMINI_KEY_PASSWORD`

Keep the keystore and passwords in secure storage. Never commit them or print them in workflow logs. The same key must be used for every release.

## First install / migration from Debug

Debug APKs use the Android debug certificate. The first Release APK uses the persistent release certificate. Android does not allow one to update the other in place. Back up/export any needed local data, uninstall the Debug build, then install the first signed Release APK manually. After that one-time migration, Stable and Nightly updates can install over the existing Release app because they share the signing key.

## In-app update behavior

Settings → Cập nhật checks the fixed `nightly` or `stable` GitHub Release, validates the release channel and schema-versioned manifest, and selects the device ABI. Downloads are bounded and cancellable, partial files are discarded, and the APK must match its declared size and SHA-256. Before Android Installer opens, OpenMini checks package name, versionCode and installed signing-certificate fingerprint. Android still requires user confirmation.

The updater only follows HTTPS redirects to GitHub API/release asset hosts. Release asset URLs must match the exact repository, fixed channel tag and expected ABI filename.

## Release operations

- Push to `main`: build and publish Nightly after CI succeeds.
- Push a valid `vMAJOR.MINOR.PATCH` tag: build and publish Stable after CI succeeds.
- Pull requests: run tests and build an unsigned Debug APK; no signing secrets are needed.
