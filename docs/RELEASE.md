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

### Fixed debug key (optional, so the Defy can update in place)

Without a fixed key every CI run signs with a fresh debug key, so each release needs uninstall and reinstall. The release workflow
installs a fixed key as `~/.android/debug.keystore` when the secret `DEBUG_KEYSTORE_BASE64` exists. Steps (done once by the owner,
never by Claude; the key never goes into the repository):

1. Create the key (standard debug values, valid about 27 years):
   `keytool -genkeypair -keystore ~/laermwerk-debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"`
2. Store it as a secret: `base64 -w0 ~/laermwerk-debug.keystore | gh secret set DEBUG_KEYSTORE_BASE64 -R sprobst76/laermwerk`
3. Keep a backup of the file outside the repository. Losing it means one more uninstall and reinstall.
4. Optional for local builds: copy it over `~/.android/debug.keystore`, then local and CI APKs share one signature.

The first release signed with the new key still needs one uninstall, because the installed app has an older signature. After that,
`adb install -r` updates in place and keeps the data.

## CI

`.github/workflows/ci.yml` runs `:dsp:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` on pushes to `main` and on pull requests.
The runner overrides the local `org.gradle.java.home` from `gradle.properties` with `-Dorg.gradle.java.home="$JAVA_HOME"`.
