# Release checks

The [release workflow](../.github/workflows/release.yml) operates in the public upstream repository. The build job runs detekt, JVM tests and Android lint, then checks the optimized APK’s package, version, Git revision, permissions and alignment. Its summary includes the SHA-256 digest of the **unsigned** APK.

## Compare the build with the source

Use a fresh Git checkout so Android Gradle Plugin can include the same commit ID in `META-INF/version-control-info.textproto`. Use Linux, JDK 21, Android SDK Platform 37.0 and Build Tools 36.0.0. Set `ANDROID_HOME` to your SDK directory.

```sh
git clone --branch v0.1.2 --depth 1 https://github.com/marcinz/time-to-go-android.git
cd time-to-go-android
git rev-parse HEAD
./gradlew --no-daemon --no-build-cache :app:assembleRelease
sha256sum app/build/outputs/apk/release/app-release-unsigned.apk
```

Compare the commit and unsigned digest with the corresponding [workflow run](https://github.com/marcinz/time-to-go-android/actions/workflows/release.yml). Signing changes the APK’s bytes. Compare the **signed** file with the release’s `SHA256SUMS`, check the signer and [verify its GitHub attestation](../README.md#verify-a-download). Differences in build tools can affect a rebuild. Investigate any mismatch before trusting the result.

## Maintainer checklist

1. Update the version name, version code and changelog. Review the workflow, dependency changes and manifest. Run the [emulator suite](verification.md). A manual run on `main` builds only the unsigned APK.
2. Push a tag such as `v0.1.2` for the reviewed commit. The three version numbers must match the APK. Check the run’s commit and unsigned digest before approving.
3. In GitHub Actions choose **Review deployments**, select **release**, then **Approve and deploy**. Reject an unexpected job or tag. A job approved for this environment can read the release credentials. Review all steps in the signing job, including pinned actions.
4. A fresh GitHub-hosted runner receives the unsigned artifact by ID and checks its digest. Only the signing step receives the PKCS#12 keystore and password. The job uses the SDK’s `apksigner`, checks the certificate against the existing Android identity, and uploads the APK and checksum file. A third job attests the APK. None of these jobs can publish a release.
5. Download the signed artifact, verify it, and install it over the previous version on a disposable emulator. Check a saved rule, a tagged event, permissions, the next system alarm and locked-screen playback. Keep the previous installation if Android refuses the update.
6. Publish those same tested bytes and `SHA256SUMS` on the matching GitHub release. Include the source link and test limits. Verify the public download again. Actions artifacts expire after 14 days. Release assets remain available separately.
7. Update the [README](../README.md) download link, its alt text, the [button](download-apk.svg) and the release notes link together. While signed out, check that the button downloads the tested APK.

## Signing setup

The upstream `release` environment requires owner approval, permits only version tags matching `v*.*.*` and disables administrator bypass. Only this environment holds the Actions secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`. The keystore alias is `timetogo`. Base64 is a transport encoding. Keep an independent secure backup of the original keystore and password. GitHub does not offer a way to read back stored secret values from the settings page.

Forks should use a separate application ID and their own signing identity. Never put signing credentials in source, run logs, build artifacts or issue reports.
