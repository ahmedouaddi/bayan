# Bayan — fast screen reader for Android

Bayan reads aloud what is on the screen, moves from item to item when you swipe,
and plays a short navigation sound for every kind of move. Pure Java, no
third-party libraries, no accounts.

- Package: `com.ahmed.bayan`
- minSdk 26 (Android 8), targetSdk 35
- Languages: English, Arabic (right to left), French, Spanish, Russian — follows the system

## Install

1. Install `Bayan-1.1.apk` on the phone. It installs over 1.0 and keeps your settings.
2. Open **Bayan** → **Turn on Bayan**. That opens the Bayan page in Settings → Accessibility.
3. Turn **Bayan** on there and confirm the permission dialog.

If the Bayan switch is greyed out, Android is blocking the app because it was
installed from outside a store. Open **App info** (the button on the Reader tab),
tap the three dots, choose **Allow restricted settings**, then try again.

From 1.1 on, the app updates itself: **About → Check for updates**.

## Tabs

Five tabs along the bottom, in this order:

- **General** - the real on/off state in words, a **Turn off Bayan** button that
  works while the service is bound (the service disables itself), the button that
  opens Bayan's own page in Settings, a second button for the accessibility settings, the home
  screen shortcut, the service check and the diagnostic export, updates, and the
  version. Turning Bayan on and off is Android's switch, not the app's.
- **Speech** - voice engine, voice, rate, pitch, language, test the voice, sounds
  and vibration.
- **Verbosity** - item type, hints, list positions, window changes, the time of
  messages, and the punctuation level.
- **Gestures** - every gesture with the action it runs; tap one to change it, or
  add an action to a gesture. The defaults are in the table below.
- **Reading** - move by character, word, line and paragraph, spell, read word by
  word, copy, select, say where you are, find text, and the action menu (rotor).

## Gestures

| Gesture | Action |
|---|---|
| Drag one finger | Explore: hear what is under the finger |
| Swipe right / left | Next / previous item |
| Swipe down / up | Next / previous step (letter, word, line, paragraph) |
| Double tap | Activate the current item (double tap and hold = long press) |
| 2 fingers, tap once | Stop every sound at once (again: read the last item again) |
| 2 fingers, tap twice | Read from here to the end |
| 3 fingers, tap once | Read from the top |
| 2 fingers, swipe up/down | Scroll |
| 2 fingers, swipe left/right | Scroll sideways |
| 3 fingers, swipe left/right | Change the step (letter → word → line → paragraph) |
| 3 fingers, swipe up / down | Back / Home |
| 3 fingers, tap twice | Copy the current item to the clipboard |
| 3 fingers, tap three times | Say where you are on the screen |
| Gestures tab | Give any gesture any action |
| 4 fingers, swipe right / left | Next / previous heading, link, list, button or text field |
| 4 fingers, tap twice | Actions for the current item (the rotor) |
| 4 fingers, swipe up / down | Spell the current item / read it word by word |
| 4 fingers, swipe up / down | Spell the current item / read it word by word |
| 4 fingers, tap once | Recents |
| 2 fingers, tap three times | Open the Bayan settings |
| Accessibility button | Read from the top |

Hardware keyboards: D-pad right/left moves to the next/previous item, up/down
changes the step, Enter activates, Control+Tab jumps to the next item of the
chosen kind, Control+P says where you are. Typed characters in a text field are
echoed ("space", "deleted" for the delete key).

## Navigation sounds

Every kind of move has its own short, quiet earcon, synthesised at startup into
the app cache and played through SoundPool:

next item, previous item, next step, previous step, first item, last item,
entering a list, leaving a list, a new window, a press, a long press, a failed
action, the start of speech, and the stop of speech. Sound on/off and volume are
in Settings.

## Voice engines

Settings lists the text to speech engines installed on the phone, and then the
voices that engine offers. The choice is stored and used by the reader. If the
chosen engine is uninstalled, Bayan says so once and uses the system voice
instead of going silent.

## Updates

Bayan reads `update.json` from the newest release of
https://github.com/ahmedouaddi/bayan, compares its version code with the
installed one, downloads the APK, checks its SHA-256, and hands it to Android's
installer. Nothing is installed without the system's own confirmation.

## Build

With Gradle (JDK 17, Android SDK 35, build-tools 35.0.0, AndroidX):

```
BAYAN_KEYSTORE=/path/to/bayan-release.jks BAYAN_KEYSTORE_PASS=... \
  ./gradlew :app:assembleRelease
```

The build is reproducible with the committed wrapper (`gradlew`, Gradle 8.9) and
`app/build.gradle`. AndroidX AppCompat, Material Components and Fragment are the
only dependencies; there is no other library in the app.

Without Gradle (JDK 17 + build-tools 35.0.0):

```
BAYAN_KEYSTORE=/path/to/bayan-release.jks BAYAN_KEYSTORE_PASS=... \
  bash tools/build-apk.sh Bayan-1.1.apk
```

After building, check the package:

```
ANDROID_SDK=/path/to/sdk bash tools/check-apk.sh Bayan-1.5.apk
```

It fails if the accessibility meta-data does not point at the service config,
which is the one packaging fault that hides the service from Settings.

**The signing key is kept private and is not part of this repository.** Builds
are signed outside the repository with the same key as 1.0, so every version
installs over the one before it.

## Source map

```
app/src/main/java/com/ahmed/bayan/
  BayanService.java        accessibility service (events, gestures, keys, service info)
  BayanTileService.java    Quick Settings tile
  MainActivity.java        the four tabs: reader, gestures, settings, about
  ReaderController.java    the reader logic: hover, move, read, jump, copy, gestures
  NodeScanner.java         accessibility tree -> flat ordered item list, and item kinds
  Describer.java           node -> the sentence that is spoken
  Roles.java               class name -> role key (button, checkbox, ...)
  Granularity.java         letter / word / line / paragraph splitting
  Speech.java              text to speech wrapper: engine, voice, rate, pitch, language
  Earcons.java             synthesised navigation sounds + SoundPool
  Haptics.java             short vibration on move
  ReaderSettings.java      shared preferences
  Updater.java             manifest, version check, download, SHA-256, install
  InstallResultReceiver.java  the result of the install
app/src/main/res/          strings (en, ar, fr, es, ru), theme, icons, service config
```
