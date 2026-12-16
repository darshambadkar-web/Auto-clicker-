# Auto Clicker

An Android app (Kotlin, Jetpack Compose, Material 3) that records your taps, holds, swipes, drags,
pinches and app launches exactly with an Accessibility Service, shows them as a flowchart and plays them back.

## Features

- **Record exactly:** press Record and use your phone. Every touch is saved the way you did it:
  - **Click** and **Long press** keep their exact spot and touch/hold time.
  - **Swipe** keeps the finger's real path (curves too) and speed, including a slow start or a
    fast flick at the end.
  - **Hold and drag** (like moving an icon) keeps the hold before the finger moves.
  - **Double tap** (and triple tap) keeps the real gap between taps. Quick taps on different
    spots become separate clicks with their real timing.
  - **Multi-finger gestures** such as pinch to zoom keep every finger's path.
  - The time between steps is saved to the millisecond.

  Tapping an app icon on the Home screen is saved as an **Open app** step, so it still works
  if the icon moves. The floating panel can record **Back** and **Home** too.
- **Fast recording:** each touch reaches the app as soon as you lift your finger. There is no
  wait for a possible second tap; quick taps in a row are joined into a double or triple tap
  afterwards.
- **Recording bar:** Back, Home, **Pause/Resume** (touches while paused aren't recorded, and
  the paused time isn't added to any delay), **Stop** (saves the macro) and **Discard**.
- **Flowchart:** Start → numbered steps (Open Chrome, Click here, Swipe…) → End. Arrows show
  each step's delay, a small phone picture shows where each tap lands, and a dashed arrow
  shows the repeat.
- **Delay for every step at once:** **Set for all** in the editor puts one delay on every
  step. Tap any delay chip in the flowchart to change just that step.
- **Repeat:** once, a set number of runs, or forever, with a floating Pause/Stop panel.
- **Edit steps:** add Click, Double tap, Long press, Swipe, Hold and drag, Multi-finger
  gesture, Open app, Home, Back or Wait steps. Pick a spot or do the gesture on any screen
  (it is saved exactly), type exact X/Y and times, reorder, copy or delete steps. Changing the
  start, end or time of a recorded gesture moves, turns or stretches its real path.
- **Saved on the phone:** every macro, with its steps, delays, repeat count and start
  option, is saved straight away and kept after restarts.
- **Home screen shortcut:** **⋮ → Add to Home screen** plays a macro with one tap.
- **Quick repeat clicker:** one spot clicked every 100 ms until you stop it.

## Install

1. Copy `AutoClicker.apk` to the phone and open it. Allow installs from that app if asked.
2. Open Auto Clicker and tap **Open settings**. Go to **Accessibility → Auto Clicker** and
   turn it on. It may be under "Downloaded apps" or "Installed apps".
3. If the switch is greyed out (Android 13 and later), open **App info → ⋮ → Allow
   restricted settings**, then try step 2 again.

## Tips

- While recording, each touch is passed on to the app right after you lift your finger.
  The red frame turns grey with "Playing your touch… wait" while that happens (a tap takes a
  split second; a swipe takes as long as you swiped). A touch made while the frame is grey
  isn't recorded.
- Quick taps in a row on the same spot are saved as one double or triple tap, with the real
  gaps between them.
- With gesture navigation, use the panel's **Back** button while recording so the step is
  saved. A Home swipe is detected and saved by itself.
- Spots are screen pixels. Play macros in the same orientation they were recorded in.
- Turn on **Fresh start** for an Open app step so that app always starts from its main screen.

## Build

Requires JDK 17+ and the Android SDK (platform 36).

```
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

The signing key `app/autoclicker.jks` (password `autoclicker`) is kept with the project so
that new builds install over the old one and keep your saved macros. Without this file you
would have to uninstall first, which deletes the macros.
