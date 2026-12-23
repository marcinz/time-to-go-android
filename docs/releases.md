# Releasing Time to Go

The [release workflow](../.github/workflows/release.yml) is for the public upstream repository. **Approving a version tag authorizes a public GitHub pre-release.** Play gets a closed Alpha draft for a separate decision in Play Console.

| How it starts | After checks pass | What reaches users |
| --- | --- | --- |
| Run workflow on `main` | Rehearse an in-place update with disposable keys. No protected environment or Google access. | Nothing |
| Push `v0.0.0-check` | After owner approval, verify both certificates, read the Alpha track and discard the temporary edit. | Nothing. No build artifact, signing, app upload or release. |
| Push a new version tag such as `v0.1.4` | After owner approval, sign both files, save the Alpha draft, test the signed APK and attest it. | The APK and checksum become public on GitHub. Play testers keep the previous version until the draft is released. |

## Before approving a version tag

1. Increment the version name and code in [app/build.gradle.kts](../app/build.gradle.kts). Use a code higher than every upload to Play. Add the first section to [CHANGELOG.md](../CHANGELOG.md) with the matching `## 0.1.4 · version code 5` format and up to 500 characters of release notes. The same notes go to both destinations.
2. Review the workflow, [release scripts](../.github/release), dependencies and permissions. Run the [emulator suite](verification.md). Push the reviewed commit to `main`. Choose **Run workflow** on [Release APK and Play bundle](https://github.com/marcinz/time-to-go-android/actions/workflows/release.yml) to rehearse it.
3. Check Play Console for an unfinished test rollout, existing draft, review in progress or other pending edits. Resolve these before starting. Push a new `vX.Y.Z` tag pointing to the reviewed commit on `main`. Leave published tags in place.
4. In the run summary, check the tag, full commit, version code, notes and unsigned hashes. Inspect the workflow **at that commit**, including the actions and scripts that can access signing material or Google. Reject an unexpected request.
5. Choose **Review deployments**, select **release**, then **Approve and deploy**. This single [GitHub approval](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/review-deployments) covers signing, the Alpha draft and the subsequent GitHub publication. It also applies to a run you started yourself. Re-running a protected job can ask for approval again.

## What runs after approval

A fresh runner verifies the tag, artifact ID and three input hashes. Each signing step receives only its own keystore and password, checks the pinned certificate and removes the temporary keystore at exit. No Gradle tasks run in this job. The APK uses the existing app signing key. The bundle uses a separate upload key. Google signs the APKs it distributes.

The [Play client](../.github/release/play.py) uses a short-lived token. It reads only Alpha, checks the existing releases and verifies the uploaded bundle’s code and SHA-256 digest. It retains the active releases and adds one [draft](https://developers.google.com/android-publisher/tracks). It validates the edit and [stops if another review is underway](https://developers.google.com/android-publisher/api-ref/rest/v3/edits/commit). The signed bundle is never attached to a GitHub release or Actions artifact.

A separate Android 16 emulator installs the previous public APK, schedules a tagged event and updates in place. It checks permissions, the pending system alarm, lock-screen playback and **Stop**. A separate job attests the tested bytes. Only the final job can create a GitHub pre-release. It verifies the tag and checksums, publishes the APK and `SHA256SUMS`, downloads them again and compares the files. Actions artifacts expire after 14 days. Release assets remain available separately.

**On Google Play**, open Time to Go → Testing → Closed testing → Alpha. Check the draft’s code, notes, tester audience and countries. Test the update on a real device. When ready, review the release and start the closed rollout, then check Publishing overview for changes that need to be sent for review. Google may review the update. Production is a separate decision.

### If a job stops

- Rejection before signing leaves both destinations unchanged. For a connection check, delete only the temporary tag after the run finishes.
- If the Play step fails, check the track and bundle history before retrying. A timeout can leave an uncertain result. Never overwrite an existing draft or cancel a review to make a run pass.
- If the upgrade, attestation or publication fails, a Play draft can already exist. Keep it unpublished. Inspect the failure and **re-run failed jobs** only when the previously approved inputs are still valid. Rebuilding all jobs may attempt to reuse a version code.
- If upload to GitHub succeeded but download verification failed, compare the assets with the run’s signed hash and attestation before taking further action. Avoid silently replacing public assets.

## Compare a build with the source

Use a fresh Git checkout so Android Gradle Plugin includes the same commit ID. Use Linux, JDK 21, Android SDK Platform 37.0 and Build Tools 36.0.0. Set `ANDROID_HOME` to your SDK directory and select the release tag.

```sh
git clone --branch v0.1.4 --depth 1 https://github.com/marcinz/time-to-go-android.git
cd time-to-go-android
git rev-parse HEAD
./gradlew --no-daemon --no-build-cache :app:assembleRelease
sha256sum app/build/outputs/apk/release/app-release-unsigned.apk
```

Compare the commit and unsigned digest with the corresponding [workflow run](https://github.com/marcinz/time-to-go-android/actions/workflows/release.yml). Signing changes the APK’s bytes. Compare the **signed** download with the release’s `SHA256SUMS`, check the signer and [verify its GitHub attestation](../README.md#verify-a-download). Build tool differences can affect a rebuild. Investigate a mismatch before relying on it.

## Access boundaries

The upstream `release` environment requires owner approval, restricts deployments to tags matching `v*.*.*` and disables administrator bypass. The workflow further limits signing to newly pushed numeric version tags. Only this environment holds the app secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD` (alias `timetogo`) and the bundle secrets `PLAY_UPLOAD_KEYSTORE_BASE64` and `PLAY_UPLOAD_KEYSTORE_PASSWORD` (alias `upload`). Base64 is a transport encoding. Keep independent secure backups.

Environment variables `PLAY_WORKLOAD_IDENTITY_PROVIDER` and `PLAY_SERVICE_ACCOUNT` identify the [Google federation setup](https://docs.cloud.google.com/iam/docs/workload-identity-federation-with-deployment-pipelines). The provider checks the upstream repository and owner IDs, repository name, visibility, workflow path, environment, push event, tag and GitHub-hosted runner. There is no service account key file. Google’s [app-level testing permission](https://support.google.com/googleplay/android-developer/answer/9844686?hl=en) allows test rollouts. **Stopping at a draft is enforced by the reviewed workflow.** The account has no production or tester-management permission.

Forks should use their own application ID and keys. Keep credentials out of source, logs, artifacts and issue reports.
