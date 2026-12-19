# Release

Releases are built by `.github/workflows/release.yml` when a tag `vX.Y.Z` is pushed.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` (tag `v0.1.0` requires `versionName = "0.1.0"`).
2. Commit and push to `main` (the tagged commit must be on `main`).
3. Run the preflight first: `~/development/WorkflowAnalyser/scripts/android-release-preflight.sh` (see also the `android-release` skill).
4. `git tag vX.Y.Z` and `git push origin vX.Y.Z`.

The workflow runs tests and lint, checks tag vs. `versionName` and that the commit is on `main`, builds `:app:assembleDebug`, and publishes
`laermwerk-<versionName>-debug.apk` plus a `.sha256` file as a GitHub release.

## Signing

The APK is debug-signed, intended for sideloading only (no Play Store). Later, switch to a real release keystore by storing it
base64-encoded in GitHub secrets (keystore, alias, passwords), decoding it in the workflow at build time, and passing it via
`signingConfigs`. No keystore is ever committed to the repository.

## CI

`.github/workflows/ci.yml` runs `:dsp:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` on pushes to `main` and on pull requests.
The runner overrides the local `org.gradle.java.home` from `gradle.properties` with `-Dorg.gradle.java.home="$JAVA_HOME"`.
