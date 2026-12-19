# Shortcut Bridge

Shortcut Bridge exposes **modern Android app shortcuts** (the ones a launcher shows when you
long-press an app icon) to automation apps such as **MacroDroid, Edge Gestures and Tasker**,
which often only understand legacy shortcuts or explicit intents.

```text
Modern app shortcut ──► Shortcut Bridge ──► legacy shortcut / explicit intent ──► automation app
```

Example: ChatGPT's *Voice* shortcut works from Nova Launcher, but MacroDroid cannot list it and
starting `com.openai.voice.assistant.AssistantActivity` directly fails with
`Permission Denial … not exported`. Shortcut Bridge launches the **published shortcut** through
Android's official launcher API instead, so no root, ADB, Shizuku, accessibility service or
simulated touch is needed. Nothing is hard-coded for ChatGPT: any app shortcut works.

* Offline, no account, no analytics, no background service, **no permissions requested**.
* Minimum Android 10 (API 29), targets Android 17 (API 37).
* Kotlin, Jetpack Compose / Material 3, DataStore. MIT licensed.

## Build and install from source

Requirements: JDK 17+, Android SDK with platform `android-37.2`, and an Android device or emulator
running API 29 or newer.

From a checkout of this repository:

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is automatically signed with Gradle's local debug key. It can be installed directly
with ADB or another APK installer. Replacing an existing installation requires the APK to use the
same signing key. To package a release APK for distribution, create and use your own signing
keystore; see [docs/RELEASING.md](docs/RELEASING.md).

For GitHub Release installation and updates through Obtainium, see
[docs/RELEASING.md](docs/RELEASING.md). Releases require the repository owner to configure a
persistent signing key and the release workflow first.

## How it works (and the one-time step)

Android only allows the **default home app** to read and pin other apps' shortcuts. However, a
shortcut that an app has *pinned* stays launchable by that app even after it stops being the home
app (AOSP: *"Even without the permission, pinned shortcuts are always launchable"*). Shortcut
Bridge uses exactly this, with your explicit consent:

1. Open Shortcut Bridge → **Discover** → **Make temporary home app** and confirm the system dialog.
2. Search for the shortcut (e.g. *ChatGPT → Voice*), tap it, name the mapping (e.g. `ChatGPT Voice`).
   Shortcut Bridge pins that shortcut for itself.
3. Tap **Switch back to my launcher** and choose Nova (or your launcher). Android 17 asks for one
   more confirmation.

From then on the mapping works from any automation app, also after reboots, without Shortcut
Bridge being the home app. The full analysis, with test evidence, is in
[docs/FEASIBILITY.md](docs/FEASIBILITY.md).

## Using a mapping

Each mapping has a stable **`mapping_id`** (e.g. `chatgpt-voice`), shown on the **Mappings**
screen. Renaming a mapping does not change its ID. Menu names of third-party apps below may
differ slightly between their versions.

### MacroDroid – Launch Shortcut (simplest)

1. Macro → **Add action** → **Applications** → **Launch Shortcut**.
2. Choose **Shortcut Bridge** from the list of shortcut providers.
3. Tap the mapping (e.g. *ChatGPT Voice*). MacroDroid stores the returned shortcut.
4. Run the macro (or tap *Test action*).

### MacroDroid – Send Intent (explicit interface)

1. Macro → **Add action** → **Applications** → **Send Intent**.
2. Fill in:

   | Field | Value |
   |---|---|
   | Target | **Activity** |
   | Action | `com.shortcutbridge.action.LAUNCH` |
   | Package | `com.shortcutbridge` |
   | Class | `com.shortcutbridge.dispatch.DispatcherActivity` (optional but recommended) |
   | Extra 1 name | `mapping_id` |
   | Extra 1 value | your mapping ID, e.g. `chatgpt-voice` (String) |

   Leave Data/MIME type empty (an implicit intent with data does not match the filter).

### Edge Gestures

1. Choose the gesture (e.g. *Left edge → swipe down*) → **Action** → **Shortcut**.
2. Select **Shortcut Bridge**, then the mapping.

Edge Gestures uses the same legacy `ACTION_CREATE_SHORTCUT` contract as MacroDroid's *Launch
Shortcut*, so no extra configuration is needed.

### Tasker

*Task → + → App → Launch Shortcut* (or *System → Send Intent* with the values above and
*Target: Activity*).

### Home-screen shortcut

Mappings → **More** → **Add to home screen** uses the official pin request API
(`ShortcutManager.requestPinShortcut`). Nova and Pixel Launcher support it.

### Testing from a computer (optional)

```sh
adb shell am start -a com.shortcutbridge.action.LAUNCH \
  -n com.shortcutbridge/com.shortcutbridge.dispatch.DispatcherActivity \
  --es mapping_id chatgpt-voice
```

The command is also available via Mappings → More → *Copy adb test command*. ADB is never
required for normal use.

## Explicit intent interface

| | |
|---|---|
| Component | `com.shortcutbridge/com.shortcutbridge.dispatch.DispatcherActivity` (exported activity) |
| Action | `com.shortcutbridge.action.LAUNCH` |
| Required extra | `mapping_id` (String), matching `^[a-z0-9][a-z0-9_-]{0,63}$` |
| Ignored | data URI, any other extra, nested intents, component names |
| UI | Transparent, finishes immediately; a toast is shown only on failure |

Every attempt is recorded (Diagnostics → *Last launch* / *Last error*, and per mapping) with one
of these result codes:

| Code | Meaning | What to do |
|---|---|---|
| `success` | Android started the shortcut | – |
| `invalid_id` / `unknown_mapping` | Bad or deleted `mapping_id` | Copy the ID from the Mappings screen |
| `app_not_installed` / `app_disabled` | Target app missing or disabled | Reinstall/enable, then recreate the mapping |
| `profile_removed` / `profile_locked` / `profile_paused` | Work profile gone, locked or paused | Unlock / turn on work apps |
| `permission_denied` | Shortcut no longer pinned by Shortcut Bridge | Repeat the one-time step and **Refresh** the mapping |
| `shortcut_unavailable` | App removed, disabled or renamed the shortcut (often after an update) | Refresh or recreate the mapping |
| `error` | Unexpected failure (details in the message) | Copy diagnostics and open an issue |

## Security

* **Exported components (2 + launcher):** `DispatcherActivity` (the intent interface) and
  `CreateShortcutActivity` (the legacy shortcut picker). The home-app alias is *disabled* except
  while you opt in to the temporary home role.
* The dispatcher accepts **only the ID of a mapping you created**. It never takes components,
  intents, URIs or commands from the caller, so it cannot be used to start arbitrary or
  non-exported activities, and it returns no data.
* **Implication:** any app on the device that knows a `mapping_id` can trigger that mapping (just
  like any app can tap a home-screen shortcut). Only create mappings for actions you are
  comfortable exposing this way.
* **Caller restrictions:** Android does not reliably tell an activity who started it
  (`getCallingPackage()` is only set for `startActivityForResult`, `getReferrer()` is spoofable,
  and `getLaunchedFromPackage()` requires the caller to opt in). Requiring a signature permission
  would break MacroDroid/Edge Gestures. Therefore no caller allow-list is enforced; the `source`
  shown in diagnostics is informational only.
* No network access, no backups of mapping data, no permissions.

## Building and testing

Requirements: JDK 17+, Android SDK with platform `android-37.2` (Gradle downloads it if missing).

```sh
./gradlew testDebugUnitTest          # JVM unit tests
./gradlew lintDebug                  # Android lint
./gradlew assembleDebug              # app/build/outputs/apk/debug/app-debug.apk
./gradlew connectedDebugAndroidTest  # instrumentation tests (emulator/device, see below)
```

The instrumentation tests include an end-to-end proof: an independent probe app (the test APK)
publishes a shortcut to a **non-exported** activity; the test makes Shortcut Bridge the home app
(via `cmd role`, test-only), creates a mapping, restores the original launcher and then launches
the shortcut through the dispatcher. They pass on API 29 and API 37 emulators. Manual checks with
real devices and third-party apps are in [docs/MANUAL_TESTS.md](docs/MANUAL_TESTS.md).

CI (`.github/workflows/build-debug-apk.yml`) runs unit tests, lint, a debug build and instrumentation
tests (API 29 and 36 emulators) on pushes and pull requests to any branch. It uploads reports
and a debug APK as workflow artifacts. Once release signing is configured, successful pushes to
`main` publish a signed APK as a GitHub Release; see [docs/RELEASING.md](docs/RELEASING.md).

## Reusable integration skill

The portable [Shortcut Bridge integration skill](skills/shortcut-bridge-integration/SKILL.md)
helps coding agents integrate another Android app or library with the public intent contract. Copy
the entire `skills/shortcut-bridge-integration` directory into your agent's supported skills
location. Shortcut Bridge itself is a separate app, not a library dependency.

## Project layout

```text
app/src/main/java/com/shortcutbridge/
  core/        pure Kotlin: intent contract, IDs, results, grouping, gateway interface
  data/        DataStore + JSON persistence (mappings, last launch/error)
  domain/      MappingLauncher, MappingManager (create/refresh/delete + pinning), ShortcutCatalog
  system/      Android adapters: LauncherApps gateway, home role, icons, intents, diagnostics
  dispatch/    exported DispatcherActivity and CreateShortcutActivity
  ui/          Compose screens (Discover, Mappings, Diagnostics) and the shared ViewModel
app/src/test/          JVM unit tests (fake gateway mirrors Android's pinned-shortcut rules)
app/src/androidTest/   instrumentation tests + Java probe publisher app
docs/                  feasibility findings, troubleshooting, manual test plan
```

## Documentation

* [docs/FEASIBILITY.md](docs/FEASIBILITY.md) – Android shortcut permission model, evidence, rejected alternatives
* [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) – common failures and fixes
* [docs/MANUAL_TESTS.md](docs/MANUAL_TESTS.md) – Nova, MacroDroid, Edge Gestures, ChatGPT Voice checklist
* [AGENTS.md](AGENTS.md) – conventions for contributors and coding agents

## License

[MIT](LICENSE)
