# SFT — SF2 Toolbox

Android companion app for **Steel and Flesh 2** (`com.VS.SteelAndFlesh2`). It is **not** a game and
**never contains the game APK**. It detects the game you already installed, launches it, shows a floating
toolbox above it, backs up the save, and (where Android allows it) keeps a money value in the save at a
target amount. It needs **no other app** (no Shizuku, no root) and has **no internet permission**.

## Build the APK

Push to GitHub → **Actions** → **Build APK** → download artifact `SF2-Toolbox-debug-apk`.
Builds are signed with a fixed key (`app/debug.keystore`), so a new APK installs over the old one.
(Local: JDK 17 + Android SDK 35, `./gradlew assembleDebug`.)

## Permissions (and why)

| Permission | Why | Granted by |
|---|---|---|
| `SYSTEM_ALERT_WINDOW` | Draw the floating toolbox over the game | You, in Settings |
| `FOREGROUND_SERVICE` (+ special use) / `POST_NOTIFICATIONS` | Keep toolbox and save monitor alive, with a notification to stop them | Automatic / prompt |
| `MANAGE_EXTERNAL_STORAGE` ("All files access") | Read/write the save and make backups where Android allows it | You, in Settings |
| `READ/WRITE_EXTERNAL_STORAGE` (Android ≤ 12 / ≤ 10 only) | Same, on older Android | Prompt |
| Folder grant (no manifest permission) | You pick the game's data folder in Android's own picker; Android remembers that one grant | You, in the picker |

Not requested: internet, install/uninstall packages, accessibility, QUERY_ALL_PACKAGES.

## What works

| Area | State |
|---|---|
| Game detection, version, Launch Game / "Game Not Installed" | Implemented (detected: Steel And Flesh 2 2.3.1, code 91). |
| Floating toolbox | Implemented: drag, minimize, show/hide, transparency, size, close (game untouched). |
| Save diagnostics | Implemented: reports Android version, permissions and what is readable/writable per location. |
| Backup / restore | Implemented: private storage, new folder per backup, SHA-256 verified, confirmation before restore, automatic backup before any write. |
| Infinite Money | Implemented for JSON-text or raw int32/int64 saves, via calibration (you type your real money). |
| FIX button | Re-checks file access and the money field, restarts monitoring, reports the result. |
| Player speed / army speed / army size / stats | Not implemented (listed as plain text only). Add a `FeatureModule` in `Features.kt`. |

## Limits

* **Android decides what an app may touch.** "All files access" opens shared storage but, on Android 11+,
  **not** other apps' `Android/data`. The folder picker can sometimes grant `Android/data/<game>` (Android 11/12),
  and is refused on Android 13+. A game's **private** storage (`/data/data/<game>`, where Unity `PlayerPrefs` live)
  is not reachable without root. If the diagnostics show nothing readable, the save modification features cannot work
  on that phone with plain permissions; nothing is faked.
* Editing the file is not editing game memory: if the game rewrites the file from memory, a restored value shows
  only after the game reloads the save.
* The game's save format is not documented here, hence calibration rather than guessed offsets.
* Folder access (SAF) cannot rename over a file, so writes there overwrite in place with read-back
  verification and automatic rollback; the pre-write backup is the safety net.

## Using it

1. Install the game normally, then SF2 Toolbox. **Game** shows version + Launch Game.
2. Grant overlay, notifications, **All files access**, then **Grant game folder access** (the picker opens at the game's folder; press "Use this folder").
3. **Run save diagnostics** → **Choose save file** → **Back up now**.
4. **Calibrate money field** (type exact money, Scan; spend/earn, save, Narrow; Lock).
5. Turn on **Infinite Money**, set the target (default 999,999), watch the status line, press **FIX** on problems.
