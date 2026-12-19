---
name: shortcut-bridge-integration
description: Integrate an Android app or library with Shortcut Bridge to launch a user's saved modern-app shortcut mapping using the public explicit intent or the legacy shortcut picker. Use when adding or troubleshooting Shortcut Bridge handoff.
license: MIT
---

# Shortcut Bridge integration

Shortcut Bridge is a separate Android app, not an SDK or Maven dependency. It lets automation
clients launch shortcuts that the user has already discovered and pinned in Shortcut Bridge.
Do not invoke the target app's activity directly or pass caller-provided intents or components
to the bridge.

## Before integrating

1. Confirm Shortcut Bridge is installed and the user has created a mapping. The user temporarily
   grants it the home role to discover and pin a shortcut, then switches back to their launcher.
2. Obtain the mapping ID from the app's Mappings screen. Store the ID supplied by the user; a
   mapping name is not an ID. IDs match `^[a-z0-9][a-z0-9_-]{0,63}$` and stay stable when renamed.
3. Decide whether the host supports a legacy `ACTION_CREATE_SHORTCUT` picker. If so, letting the
   user choose Shortcut Bridge and a mapping is usually simplest. Otherwise use the intent below.

## Explicit activity intent

Set action `com.shortcutbridge.action.LAUNCH`, component package `com.shortcutbridge`, component
class `com.shortcutbridge.dispatch.DispatcherActivity`, and String extra `mapping_id` to the
user's saved ID. Do not add a data URI. For example, from a foreground Android `Activity`:

```kotlin
val launch = Intent("com.shortcutbridge.action.LAUNCH")
    .setClassName("com.shortcutbridge", "com.shortcutbridge.dispatch.DispatcherActivity")
    .putExtra("mapping_id", mappingId)
try {
    startActivity(launch)
} catch (e: ActivityNotFoundException) {
    // Tell the user to install or enable Shortcut Bridge.
}
```

Import `android.content.Intent` and `android.content.ActivityNotFoundException`. Respect Android's
activity-start restrictions and the calling context; this example is not a background-launch
workaround. An ordinary `startActivity` gives no synchronous launch result. The bridge records
diagnostics in its own UI and shows a toast on failure; do not claim the target launched merely
because `startActivity` returned.

## Failure and security

An ID can be invalid, deleted, or refer to an unavailable app/profile/shortcut. Ask the user to
inspect Shortcut Bridge Diagnostics and refresh or recreate the mapping as appropriate. The app
only accepts existing mapping IDs and does not accept arbitrary target components or commands.
Any app that knows an ID can trigger that mapping, so users should only expose actions they are
comfortable making available to other apps. Do not treat the ID as an authentication secret.

When working in a checkout, verify the current contract and troubleshooting guidance in
`README.md` and `docs/TROUBLESHOOTING.md`. When the skill is copied elsewhere, consult the
Shortcut Bridge documentation for the installed version instead of assuming this file is newer.
