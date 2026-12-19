# Manual integration tests

These checks need a physical (or Play-enabled) device, real third-party apps and, for ChatGPT, an
account. They complement the automated suites, which already cover discovery, pinning, launching
a non-exported target after the home role is returned, the dispatcher contract and the legacy
shortcut contract on API 29 and API 37.

Record device, Android version, app versions and the copied **Diagnostics** text for each run.
Never use direct access to ChatGPT's non-exported activity; always use its published shortcut.

## Preconditions

* No root. Nova Launcher is the default home app.
* ChatGPT, MacroDroid and Edge Gestures installed. ChatGPT signed in.
* Long-pressing ChatGPT in Nova shows a *Voice* shortcut that opens Voice mode.

## A. Discovery and mapping (acceptance 1–2)

1. Open Shortcut Bridge → Discover. Expected: setup card, Diagnostics shows *host permission denied*.
2. **Make temporary home app** → choose Shortcut Bridge → confirm. Expected: list of apps with shortcuts.
3. Search `chatgpt`. Expected: ChatGPT group with *Voice* (note its ID and type chips).
4. Tap *Voice*, name it `ChatGPT Voice`, Create. Expected: snackbar `mapping_id: chatgpt-voice`.
5. **Switch back to my launcher** → Nova → confirm. Re-open Shortcut Bridge.
   Expected: Mappings shows *Pinned: launchable without the home role*; Settings no longer lists
   Shortcut Bridge as a home app.

## B. In-app test

6. Mappings → *ChatGPT Voice* → **Test**. Expected: ChatGPT opens directly in Voice mode;
   *Last run: success*.

## C. MacroDroid Launch Shortcut (acceptance 3–5)

7. New macro, trigger *Shake device* (or any), action **Applications → Launch Shortcut →
   Shortcut Bridge → ChatGPT Voice**. Save.
8. Trigger it from the home screen and with the screen locked-then-unlocked.
   Expected: ChatGPT Voice mode; no Shortcut Bridge screen remains visible; Diagnostics source
   `legacy_shortcut`.

## D. MacroDroid Send Intent (acceptance 6)

9. Action **Send Intent**, Target *Activity*, values from the README, `mapping_id=chatgpt-voice`.
   Expected: same as 8; Diagnostics source `intent`.
10. Change the extra to `does-not-exist`. Expected: toast *No mapping with ID …*, Diagnostics
    `unknown_mapping`.

## E. Edge Gestures (acceptance 6)

11. Assign **Shortcut → Shortcut Bridge → ChatGPT Voice** to a gesture. Expected: Voice mode.

## F. Generic apps (acceptance 7)

12. Repeat A–C for at least two other apps, e.g. WhatsApp *Camera* and Google Maps *Home*.
    Expected: each opens the respective screen. No app-specific code is involved.

## G. Reliability

13. Reboot. Without opening Shortcut Bridge, run the MacroDroid macro. Expected: works.
14. Switch Nova → Pixel Launcher → Nova. Expected: mappings keep working.
15. Clear ChatGPT's data (or uninstall/reinstall). Expected: `permission_denied` or
    `app_not_installed` with a hint; recreating the mapping fixes it.
16. Rename the mapping. Expected: MacroDroid and home-screen shortcuts keep working (ID unchanged).
17. Delete the mapping. Expected: MacroDroid run shows `unknown_mapping`; pinned home-screen
    shortcut is shown as disabled by the launcher.
18. Work profile (if available): map a work-app shortcut; pause work apps; expected
    `profile_paused`.

## H. Home-screen shortcut

19. Mappings → More → **Add to home screen** in Nova. Expected: icon on Nova home; tap → Voice mode.

## Results log

| Date | Device / Android | Nova | MacroDroid | Edge Gestures | ChatGPT | Steps passed | Notes |
|---|---|---|---|---|---|---|---|
| 2026-11-27 | API 37 emulator (Pixel Launcher) | – | – | – | – | A, B, F (Maps *Home*), G13, H | No Play Store apps in emulator image |
