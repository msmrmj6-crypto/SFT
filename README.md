# SFT — SF2 Toolbox

Android companion app for **Steel and Flesh 2**. It is **not** a game and **never contains the game APK**.
It detects the game you already installed, launches it, shows a floating toolbox above it, backs up the save,
and (where Android allows it) keeps a money value in the save at a target amount.

## Status — read this first

This is a real prototype, but it has **not been compiled or run on a device yet** (the environment it was
written in had no Android SDK). Expect to fix small compile errors on the first build. What is verified:
the Shizuku API names/version and manifest entries were checked against the official
[Shizuku-API](https://github.com/RikkaApps/Shizuku-API) README.

## Build the APK (no local setup)

1. Create a GitHub repository named **SFT** and push this folder to it.
2. Open the **Actions** tab → **Build APK** (runs on every push, or press *Run workflow*).
3. Download the artifact **SF2-Toolbox-debug-apk**, unzip, copy `app-debug.apk` to the phone, install it
   (allow "install unknown apps" for your file manager/browser when asked).

Local build: Android Studio (Koala+) → open this folder → *Build > Build APK(s)*, or `./gradlew assembleDebug`
with JDK 17 + Android SDK 35. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Permissions (and why)

| Permission | Why | How it is granted |
|---|---|---|
| `SYSTEM_ALERT_WINDOW` | Draw the floating toolbox over the game | You grant it in Settings (button in the app) |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the overlay and save monitor alive while the game is in front | Automatic |
| `POST_NOTIFICATIONS` | Required notification for those services (Android 13+) | Runtime prompt |
| `moe.shizuku.manager.permission.API_V23` | Talk to the optional Shizuku app | You allow it inside Shizuku |
| `<queries>` (launcher apps, Shizuku package) | Find the installed game without the broad `QUERY_ALL_PACKAGES` permission | Automatic |

Not requested: internet, all-files access, install/uninstall packages, accessibility.

## What works, honestly

| Area | State |
|---|---|
| Game detection, version, Launch Game / "Game Not Installed" | Implemented. Matches launcher apps whose name contains "steel" + "flesh"; manual package override available (the real package name is not hard-coded because it was not verified). |
| Launch without reinstalling | Implemented (`getLaunchIntentForPackage`). |
| Floating toolbox | Implemented: drag, minimize to bubble, show/hide, transparency, width, close (stops only the overlay). |
| Save diagnostics | Implemented: reports exists/read/write per location and per access method. |
| Backup / restore | Implemented: private storage, new folder per backup (nothing overwritten, no delete function), SHA-256 verified, confirmation before restore, automatic "pre-restore" backup, automatic backup before the first write each session. |
| Infinite Money | Implemented **for saves that are JSON text or raw int32/int64**. You calibrate by typing your real in-game money; the app finds the matching field and only ever patches that one value. Encrypted/compressed saves are detected as "no match" and left untouched. |
| FIX button | Implemented: re-binds Shizuku, re-checks read/write access and the money field, restarts monitoring, reports the result. |
| Player speed / army speed / army size / stats | **Not implemented**; listed as plain text under "Planned", no buttons. Architecture: add a `FeatureModule` in `Features.kt`. |

## Limits you must know about

* **Shizuku does not unlock private game files.** It lends the privileges of its own uid: `adb shell` (2000)
  or `root`. In adb mode it can usually reach `Android/data/<game>` (blocked for normal apps on Android 11+)
  but **not** `/data/data/<game>` of a normal app. If the save is in private storage you need root
  Shizuku or a different approach. Run **Run save diagnostics** to see what is actually reachable on your phone.
* **File edits are not memory edits.** If the game keeps money in RAM and rewrites the file itself, a restored
  value shows only after the game reloads the save, and the game may overwrite it. This app never touches game memory.
* The save format of Steel and Flesh 2 is undocumented here, hence calibration instead of guessed offsets.
* Online/competitive modes: modifying saves may violate the game's rules. Use at your own risk, offline.

## Using it

1. Install the game normally (from your usual source), then SF2 Toolbox. Open the app → **Game** shows version + Launch Game.
2. Grant overlay + notifications. Optional: install Shizuku, start it, tap *Request Shizuku permission*.
3. **Run save diagnostics**, then **Choose save file**, then **Back up now**.
4. **Calibrate money field** (type exact money, Scan; spend/earn, save, Narrow; Lock).
5. Turn on **Infinite Money**, set the target (default 999,999). Watch the status line; press **FIX** if it reports a problem.

## Layout

```
app/src/main/java/com/sft/sf2toolbox/
  MainActivity.kt      main screen
  OverlayService.kt    floating toolbox
  MonitorService.kt    save monitor + FIX
  GameDetector.kt      detect / version / launch
  Storage.kt           Direct + Shizuku file backends
  ShizukuHelper.kt     optional Shizuku API wrapper
  FileService.kt       user service (runs in Shizuku process)
  SaveDiscovery.kt     diagnostics + save file search
  BackupManager.kt     backups / restore
  MoneyLocator.kt      calibration, JSON/binary field patching
  Features.kt          modular feature registry
app/src/main/aidl/.../IFileService.aidl
```
