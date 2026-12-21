<img src="fastlane/metadata/android/en-US/images/icon.png" alt="Auto Clicker icon" width="96" align="right">

# Auto Clicker

Record your taps and swipes, see them as a flowchart and replay them. Auto Clicker is a free,
open-source Android app with no ads, no trackers and no internet access.

**[Download the latest APK](https://github.com/darshambadkar/Auto-clicker-/releases/latest)**
· Android 8.0 or later

## Screenshots

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Saved macros on the home screen" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Macro settings: repeat, delay for every step, start from Home" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Flowchart of recorded steps with their waits" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="New macro: record, build step by step or quick repeat clicker" width="200">
</p>

On Android 12 and later, the app's colours follow your wallpaper.

## Features

- **Records exactly what you do.** Taps, long presses, double taps, swipes (with their real
  curve and speed), hold and drag, and pinches with two or more fingers. The time between
  steps is saved to the millisecond.
- **Open app steps.** Tapping an app icon on the Home screen is saved as "Open app", so it
  still works if the icon moves.
- **Flowchart.** Every macro is shown as Start → numbered steps → End. A small phone picture
  shows where each tap lands, and the wait between steps is on each arrow.
- **Delay for every step at once.** "Set for all" puts one wait after every step. Tap any wait
  in the flowchart to change just that one.
- **Repeat** once, a set number of times or forever, with a floating Pause/Stop bar.
- **Edit steps.** Add Click, Double tap, Long press, Swipe, Hold and drag, Multi-finger,
  Open app, Home, Back or Wait steps. Pick the spot on any screen, type exact X/Y, reorder,
  copy or delete.
- **Quick repeat clicker:** one spot clicked every 100 ms until you stop it.
- **Home screen shortcuts** play a macro with one tap.
- **Saved automatically.** Macros, delays and repeat settings are kept on your phone.

## Permission: Accessibility service

Auto Clicker needs one permission: its **Accessibility service**. Android only lets apps tap,
swipe and press buttons for you through this service.

| What the service is used for | Why |
| --- | --- |
| Perform gestures | To play back your taps, swipes, holds and pinches. |
| Show its own layers on top of other apps | For the clear recording layer that catches your touches, the red recording frame, and the floating Record and Play bars. No separate "Display over other apps" permission is needed. |
| Know which app is in front (its package name only) | To save tapping an app icon as an "Open app" step, and to notice when you go to the Home screen while recording. |
| Press Back and Home | For Back and Home steps. |

What it does **not** do:

- It can't read the text or content of your screen. Reading window content is turned off in
  the service settings.
- It has no internet permission, so nothing leaves your phone. Macros are stored in the app's
  private storage.
- It only acts while you are recording, picking a spot or playing a macro.

The app can also see the list of apps that have a launcher icon, so you can choose one for an
"Open app" step.

## Install and turn on

1. Download `AutoClicker-v1.0.0.apk` from
   [Releases](https://github.com/darshambadkar/Auto-clicker-/releases/latest) and open it.
   Allow installs from that app if asked.
2. Open Auto Clicker and tap **Open settings**. Go to **Accessibility → Auto Clicker** and turn
   it on. It may be under "Downloaded apps" or "Installed apps".
3. On Android 13 and later, if the switch is greyed out: open **App info → ⋮ → Allow
   restricted settings**, then try step 2 again.

## How to use

**Record a macro**

1. Tap **Record**. Auto Clicker goes to your Home screen and shows a red frame.
2. Use your phone normally: open apps, tap, swipe, hold, drag or pinch.
3. After each touch, the frame turns grey with "Playing your touch… wait" while the touch
   is passed on to the app. Wait for it to turn red again before the next touch. A touch
   made while it is grey is not recorded.
4. Use the bar's **Back** and **Home** buttons to record those actions. You can drag the bar
   out of the way.
5. Tap **✓** to stop and save, or **✕** to throw the recording away.

After a single quick tap, the recorder waits a moment in case a second tap follows, so double
taps are saved as one step.

**Change a macro**

Tap a macro to open it. Choose how often it repeats, tap **Set for all** to give every step the
same wait, or tap any step or wait in the flowchart to change it. Use **Add step** at the
bottom of the flowchart to add steps by hand.

**Play a macro**

Tap **Play**. A floating bar shows the progress, with **Pause** and **Stop**. To start a macro
from your Home screen, open its **⋮** menu and choose **Add to Home screen**.

**Tips**

- With gesture navigation, use the bar's **Back** button while recording so the step is saved.
  A Home swipe is detected by itself.
- Spots are screen pixels. Play macros in the same orientation they were recorded in.
- Turn on **Fresh start** for an Open app step so that app always starts from its main screen.

## Build from source

Requirements: JDK 17 and the Android SDK (API 36).

```
./gradlew assembleRelease   # unsigned APK in app/build/outputs/apk/release/
```

### Signed releases

The signing key is never stored in this repository. To make a signed build:

1. Copy `keystore.properties.example` to `keystore.properties` (git ignores it) and fill in
   the key file path and passwords. Instead of the file, you can set the
   `AUTOCLICKER_KEYSTORE`, `AUTOCLICKER_KEYSTORE_PASSWORD`, `AUTOCLICKER_KEY_ALIAS` and
   `AUTOCLICKER_KEY_PASSWORD` environment variables.
2. Run `./gradlew releaseApk`. The signed APK is saved as
   `build/dist/AutoClicker-v<version>.apk`.

Every release must be signed with the same key, or it won't install over the previous one.

### Making a release

1. In `app/build.gradle.kts`, raise `versionCode` by 1 and set `versionName`, for example
   `1.0.1`.
2. Add what changed to `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
3. Push a tag named `v` plus the version, for example `v1.0.1`. GitHub Actions
   ([release.yml](.github/workflows/release.yml)) builds the signed APK and publishes it to a
   GitHub Release as `AutoClicker-v1.0.1.apk`, with the changelog as the release notes.

The workflow needs four repository secrets (Settings → Secrets and variables → Actions):
`KEYSTORE_BASE64` (the key file in base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and
`KEY_PASSWORD`. It stops if the tag doesn't match `versionName`, or if the APK isn't signed
with the Auto Clicker key.

## Licence

[MIT](LICENSE)
