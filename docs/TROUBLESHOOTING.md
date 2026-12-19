# Troubleshooting

Start with **Diagnostics → Copy diagnostics**; it contains the Android version, default home app,
shortcut host permission state, profiles, discovery result and the last launch/error with a hint.

## The Discover screen shows only the setup card

Android lets only the default home app read other apps' shortcuts. Tap **Make temporary home
app**. If nothing happens or the dialog is refused, tap **Home app settings** and select Shortcut
Bridge manually. Some OEM skins hide or restrict this setting; see the device notes below.

## "Android did not grant the home role"

* You pressed *Cancel*, or the system auto-denied after repeated refusals. Use **Home app settings**.
* Work/managed devices may forbid changing the home app (device policy). Discovery is then impossible.

## I can't find a shortcut that Nova shows

* Use the search field (it matches app name, package, shortcut label and ID) and **Refresh**.
* Shortcuts of a **paused work profile** are hidden; turn work apps on.
* Shortcuts provided by Nova itself (Nova Actions) or by the launcher's own "widgets/shortcuts"
  list are *legacy* shortcuts, not app shortcuts; MacroDroid can already use those directly.
* Private space (Android 15+) is not visible to third-party launchers.

## A mapping says "Not pinned"

Android did not confirm the pin (e.g. the profile restricts home-screen items). The mapping only
works while Shortcut Bridge is the home app. Try **More → Refresh** while Shortcut Bridge is the
temporary home app.

## Launch fails with `permission_denied`

The pin owned by Shortcut Bridge is gone. Typical causes: the target app's data was cleared, the
app was reinstalled, or Shortcut Bridge was reinstalled. Repeat the one-time step and press
**More → Refresh** (or recreate the mapping).

## Launch fails with `shortcut_unavailable`

The app disabled or removed the shortcut, commonly after an update that renamed the shortcut ID.
Become the temporary home app, press **Refresh**; if it reports the ID is no longer published,
create a new mapping for the new shortcut and update your automation's `mapping_id`.

## Launch fails with `app_not_installed`

Uninstalling an app deletes its shortcuts and all pins. Reinstall it, then recreate the mapping.

## Launch fails with `profile_locked` right after reboot

Before the first unlock after boot, Android keeps app data encrypted and refuses shortcut
starts. Unlock the device once.

## MacroDroid "Send Intent" does nothing

* *Target* must be **Activity** (not Broadcast or Service).
* Action `com.shortcutbridge.action.LAUNCH`, Package `com.shortcutbridge`, Class
  `com.shortcutbridge.dispatch.DispatcherActivity`.
* The extra name is exactly `mapping_id`, type String.
* Do not set *Data*/*MIME type*.
* MacroDroid needs Android's "Display over other apps" permission to start activities from the
  background on Android 10+. Grant it in MacroDroid's settings if no action that opens an app works.
* Check Diagnostics → *Last launch*; if it shows nothing, the intent never reached Shortcut Bridge.

## Shortcut Bridge is still listed as a home app

The home entry point is removed the next time you open Shortcut Bridge while it is not the
default. Open the app once after switching back.

## Device notes

* **Android 17**: switching the home app in Settings asks for an extra *Change* confirmation.
* **Xiaomi/HyperOS, Huawei/EMUI**: third-party default launchers may be restricted or reset on
  reboot. Mappings still work once pinned; only creating/refreshing needs the temporary role.
* **Samsung One UI**: Settings → Apps → *Choose default apps* → *Home app*.
