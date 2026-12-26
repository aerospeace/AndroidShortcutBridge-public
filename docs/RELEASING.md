# CI and releasing

The Android CI workflow runs unit tests, Android lint, a debug build and API 29/36 emulator tests
on pushes and pull requests to any branch. It uploads the reports, but no
APK, as Actions artifacts. Pushing a **version tag** such as `v1.0.0` also builds a signed,
non-debuggable release APK and publishes `shortcut-bridge.apk` to a GitHub Release for that tag.
The workflow keeps only the latest APK artifact, for 7 days; GitHub Releases are not affected.
Branch pushes and manual runs do not publish. CI must be enabled and `main` should require these checks
before merging; configure branch protection or rulesets in GitHub.

## One-time release setup

Before enabling releases, identify the actual GitHub repository and check any existing releases,
installed APK version codes and signing certificates. Reuse the existing signing identity if one
exists: a different key cannot update an installed app. Back up the keystore and its password
separately, securely and outside the repository. Never commit or print secrets.

If there is no existing key, create one in a private location outside the checkout. For example:

```sh
mkdir -p "$HOME/.local/share/android-signing"
chmod 700 "$HOME/.local/share/android-signing"
test ! -e "$HOME/.local/share/android-signing/shortcut-bridge.p12" &&
  keytool -genkeypair -storetype PKCS12 \
    -keystore "$HOME/.local/share/android-signing/shortcut-bridge.p12" \
    -alias shortcut-bridge -keyalg RSA -keysize 3072 -validity 10000
```

Enter passwords interactively and keep the same key for every release. Do not overwrite an
existing keystore. Find the certificate fingerprint with `keytool -list -v -keystore
/path/to/keystore.p12 -alias shortcut-bridge` and enter the password interactively.

In the verified GitHub repository, configure these Actions **secrets**:

| Secret | Value |
|---|---|
| `ANDROID_SIGNING_KEYSTORE_BASE64` | Base64 of the keystore file |
| `ANDROID_SIGNING_PASSWORD` | Keystore and key password (the same password is required for both) |
| `ANDROID_SIGNING_KEY_ALIAS` | Alias of the release key |

Use the repository settings or `gh secret set --repo OWNER/REPO`; never paste passwords into
chat, source files, command arguments, or logs. For the keystore, a trusted local shell can pipe
`base64 < /path/to/keystore.p12 | tr -d '\n'` into `gh secret set
ANDROID_SIGNING_KEYSTORE_BASE64 --repo OWNER/REPO`. Check existing secret names first and do not
overwrite an existing key without understanding its consequences.

Configure these Actions **variables** (not secrets):

* `ANDROID_SIGNING_CERT_SHA256`: the expected signing certificate fingerprint, 64 hexadecimal
  characters with colons removed. The workflow verifies the APK against it before publication.
* `RELEASE_VERSION_CODE_OFFSET`: a fixed nonnegative decimal integer such that the offset plus the
  next workflow run number is greater than **every previously distributed versionCode**. For a
  genuinely new app, `100000` is a convenient starting offset. Never reduce it. The resulting
  code must not exceed 2,100,000,000.

The workflow run number advances on new runs, including PRs and `dev`. A rerun keeps the same
version code; start a new run for a new update. Recreating the workflow or moving repositories can
reset the sequence: check release history and adjust the offset upward before publishing. Avoid
rerunning old tag runs because they can publish an older build as the latest release.

Once configured, push a version tag to publish. Verify the run, release asset, application
ID, version code and certificate fingerprint before distributing it. A release signed with a
different key requires uninstalling the old app first; this may delete its data. A local debug APK
uses a different debug key unless explicitly configured otherwise.

## Obtainium

In Obtainium, add the GitHub repository URL as the app source and select the GitHub Releases
source if prompted. The release asset is `shortcut-bridge.apk`; if needed, set the APK filter to
`shortcut-bridge\.apk$`. Obtainium checks releases for updates; Android may still require install
approval. Private repositories require appropriate authenticated access in Obtainium. GitHub
Actions artifacts are not GitHub Release assets.

## Local release build

Requirements: JDK 17+, Android SDK platform `android-37.2`, and a release keystore.
Set `ANDROID_SIGNING_STORE_FILE` to its absolute path, `ANDROID_SIGNING_KEY_ALIAS` to the alias,
and `ANDROID_SIGNING_PASSWORD` securely in your shell environment, then run:

```sh
./gradlew assembleRelease
```

The signed APK is `app/build/outputs/apk/release/app-release.apk`. Without signing variables,
Gradle builds an unsigned release APK. The regular `assembleDebug` continues to use the local
debug key.
