# AGENTS.md

Guidance for contributors and coding agents working on Shortcut Bridge.

## Project facts

* Single Gradle module `:app`, package/applicationId `com.shortcutbridge`.
* AGP 9 with built-in Kotlin (no `org.jetbrains.kotlin.android` plugin), Kotlin DSL, version
  catalog in `gradle/libs.versions.toml`. `compileSdk` is `release(37) { minorApiLevel = 2 }`
  because current Compose artifacts require API 37.1+.
* minSdk 29, targetSdk 37, JDK 17.
* Persistence: one DataStore file `bridge_state.json` (kotlinx.serialization). Mapping icons are
  PNG files in `filesDir/icons/`.

## Commands

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest   # needs an emulator/device whose default home is another launcher
```

## Architecture rules

* `core/` and `domain/` stay free of Android framework types so they are JVM-testable. Android
  calls go through `ShortcutGateway` (`system/LauncherAppsGateway`). Users are identified by
  `UserManager` serial numbers, never raw `UserHandle` ids.
* Launch path: `DispatcherActivity` → `MappingLauncher` → `LauncherApps.startShortcut`. Never
  start target activities directly and never accept components/intents from callers.
* `LauncherApps.pinShortcuts` **replaces** the caller's pin set per package; always compute the
  full set with `PinSets`.
* Shortcut host permission exists only while Shortcut Bridge holds `ROLE_HOME`. Launching pinned
  shortcuts must keep working without it; do not add code paths that silently require it.
* The HOME `activity-alias` is disabled by default and only enabled during the opt-in flow.
* Keep exported components to `MainActivity` (launcher), `DispatcherActivity`,
  `CreateShortcutActivity` (+ the opt-in HOME alias).
* No permissions, network, analytics, background services, accessibility services, hidden APIs,
  reflection on framework internals, root/Shizuku/ADB at runtime.

## Public contract (do not break)

`com.shortcutbridge.action.LAUNCH`, extra `mapping_id`, class
`com.shortcutbridge.dispatch.DispatcherActivity`, the `mapping_id` format and the result codes in
`core/LaunchResult.kt` are documented for users' automations. `IntentContractTest` guards them.

## Testing notes

* The test APK does **not** bundle the Kotlin stdlib; code that runs in its own process (the
  probe publisher in `androidTest/java/com/shortcutbridge/probe`) must be Java.
* Instrumentation tests use `cmd role add-role-holder` (test-only) to switch the home app and
  restore the original launcher in `@After`.
* Activities started repeatedly with the same intent must not rely on `FLAG_ACTIVITY_NEW_TASK`
  alone: an existing task is brought to front without `onCreate`. The dispatcher uses
  `documentLaunchMode="always"`; test helpers add `NEW_DOCUMENT | MULTIPLE_TASK`.
* Update `docs/FEASIBILITY.md` and `docs/MANUAL_TESTS.md` when platform behaviour findings change.
