# Feasibility findings (Step 1)

This document records what Android actually allows, how it was verified, and why Shortcut Bridge
is designed the way it is. Everything below was reproduced by the instrumentation test
[`ShortcutFeasibilityTest`](../app/src/androidTest/java/com/shortcutbridge/ShortcutFeasibilityTest.kt)
and by a manual run with a real third-party shortcut (Google Maps *Home*).

Verified environment: Android 17 (API 37, Google APIs emulator image, user build, no root) and
Android 10 (API 29, the minimum supported version). See [Test matrix](#test-matrix).

## 1. Questions and answers

| Question | Answer | Evidence |
|---|---|---|
| Can a normal app enumerate another app's shortcuts? | **No.** `LauncherApps.getShortcuts()` throws `SecurityException: Caller can't access shortcut information`. `hasShortcutHostPermission()` returns `false`. | `normalAppHasNoShortcutHostPermission` |
| Can a normal app start another app's (unpinned) shortcut? | **No.** `LauncherApps.startShortcut()` throws the same `SecurityException`. | `unpinnedShortcutCannotBeStartedWithoutHomeRole` |
| Can an app start another app's non-exported activity directly? | **No.** `Permission Denial: starting Intent { … } not exported from uid …` (this is the ChatGPT `AssistantActivity` failure). | `nonExportedTargetCannotBeStartedDirectly` |
| Who has shortcut host permission? | The **default home app** (holder of `RoleManager.ROLE_HOME`), plus privileged holders of the signature/role permission `ACCESS_SHORTCUTS` (not obtainable by third-party apps). | AOSP `ShortcutService.hasShortcutHostPermission`, `LauncherAppsService.ensureShortcutPermission` |
| Is the default-launcher role requestable by a normal app? | **Yes**, with explicit user consent through `RoleManager.createRequestRoleIntent(ROLE_HOME)` (system dialog "Set Shortcut Bridge as your default home app?"). `Settings.ACTION_HOME_SETTINGS` is the fallback. | Manual run on the API 37 emulator |
| Can the home app pin another app's shortcut? | **Yes.** `LauncherApps.pinShortcuts(pkg, ids, user)` records the pins *per launcher package*. | `dumpsys shortcut` shows `Launcher: com.shortcutbridge … Pinned: manifest_home` |
| **Can a pinned shortcut be started after the app is no longer the home app?** | **Yes.** AOSP `LauncherAppsService.startShortcutInner`: *"Even without the permission, pinned shortcuts are always launchable."* (`isPinnedByCaller` bypasses `ensureShortcutPermission`). Android then starts the shortcut's intent **as the publisher**, so non-exported targets work. | `pinnedShortcutLaunchesAfterHomeRoleIsReturned`, manual Maps run |
| Do pins survive reboot and a cold process? | **Yes.** Pins are persisted by the system `ShortcutService`. | Manual: `adb reboot`, then `am start … --es mapping_id maps-home` launched Maps' `LauncherShortcutActivity` |
| Do pins survive the publisher removing the dynamic shortcut? | **Yes** (pinned copies are kept). | step 6 of the end-to-end test |
| What if the publisher disables the shortcut? | Launch fails with `ActivityNotFoundException: Shortcut could not be started`; Shortcut Bridge reports `shortcut_unavailable` with a hint. | step 7 of the end-to-end test |
| What if the publisher app is uninstalled? | Its shortcuts and pins are deleted by the system; reinstalling does not restore them. Reported as `app_not_installed`. | `uninstalledAppIsReportedWithHint` |
| Package visibility (Android 11+) | A `<queries>` entry for `MAIN/LAUNCHER` is sufficient: every shortcut publisher has a launcher activity. `QUERY_ALL_PACKAGES` is **not** needed. | Discovery works on API 37 with only that query |
| Work profiles | `LauncherApps.getProfiles()` + per-profile queries work for the home app; the user is stored as a `UserManager` serial number. Paused (quiet-mode) or locked profiles are reported, not crashed on. Private space (Android 15+) is hidden from non-system launchers unless `ACCESS_HIDDEN_PROFILES` is granted, so it is out of scope. | Code path + unit tests (no managed profile on the emulator) |
| Background activity start restrictions | `startShortcut` is called from the visible (transparent) dispatcher activity, and the platform grants BAL for shortcut starts (`getActivityOptionsForLauncher`). | All launches succeeded from `am start` and from the test app |

## 2. Consequences for the architecture

A *permanent* bridge that discovers and launches arbitrary shortcuts at runtime would require
Shortcut Bridge to stay the default launcher, which is unacceptable for Nova users. The supported
architecture is therefore:

```text
one-time, user-consented:            any time afterwards (Nova is home again):
Shortcut Bridge = default home  ──►  MacroDroid / Edge Gestures / Tasker
  LauncherApps.getShortcuts()           │ legacy shortcut or explicit intent (mapping_id)
  LauncherApps.pinShortcuts()           ▼
switch back to Nova               DispatcherActivity (exported, transparent)
                                        │ LauncherApps.startShortcut(pkg, id, user)
                                        ▼   allowed because the shortcut is pinned by us
                                  Target app (started as itself; non-exported OK)
```

The temporary role is only needed to **create** or **refresh** mappings. Launching never needs
it. No root, Shizuku, ADB, accessibility service, hidden API or simulated touch is used.

## 3. Rejected / deferred alternatives

| Alternative | Status | Reason |
|---|---|---|
| Launching `ShortcutInfo.getIntent()` directly | Rejected | Intents are stripped for launchers, and the target is usually non-exported. |
| `LauncherApps.getShortcutIntent()` (API 31+) `PendingIntent` | Rejected | Requires host permission at call time and is not persistable across reboots. |
| Permanent default-launcher | Rejected | Replaces the user's launcher. |
| Becoming the default assistant (`VoiceInteractionService`) | Deferred | AOSP grants the active voice-interaction service shortcut host access, but it would displace the user's assistant (often ChatGPT itself) and requires a full VIS implementation. |
| Accessibility automation | Excluded | Out of scope for v1 by requirement. |
| Root / Shizuku / ADB (`cmd shortcut`, `am start --user … -n` as shell) | Excluded from normal workflow | Not needed. Shell `cmd role add-role-holder` is used only by the *tests* to arrange state. |

## 4. Known limits

* Each target shortcut must be pinned once while Shortcut Bridge is temporarily the home app.
  If an app update changes a shortcut ID, the old pin stops working: repeat the one-time step
  and recreate (or *Refresh*) the mapping.
* Clearing the target app's data or reinstalling it removes pins.
* Deleting a mapping can only unpin the shortcut while Shortcut Bridge is the home app; a stale
  pin is harmless (it is invisible and owned by Shortcut Bridge).
* OEM launcher policies (some MIUI/HyperOS, EMUI builds) may restrict changing the default home
  app. Use *Home app settings* in that case.
* Android 17 shows an extra confirmation ("Change your default home app to …?") when switching
  back in Settings. This is expected.

## Test matrix

| Environment | Unit (JVM) | Instrumentation | Manual end-to-end |
|---|---|---|---|
| Android 17 / API 37 emulator | 34/34 | 16/16 | Maps *Home*: discover → map → switch back → `am start` → reboot → `am start` ✔ |
| Android 10 / API 29 emulator | (JVM) | 16/16 | – |

Physical-device checks with Nova Launcher, MacroDroid, Edge Gestures and ChatGPT are listed in
[MANUAL_TESTS.md](MANUAL_TESTS.md); they require Play-Store apps and a real account and must be
performed by a maintainer.
