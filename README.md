<img src="docs/icon.png" width="128" alt="Moto Freeform Unlock icon">

# Moto Freeform Unlock

A KernelSU / Magisk module that lets every app open in **Freeform** from the
Motorola launcher's long-press menu, including games, landscape-only apps and
the apps on Moto's built-in blocklist.

It also bundles an LSPosed module, **Moto Freeform Tweaks**, that:

- opens app pairs on the folded (cover) screen;
- floats both apps of a split pair into Freeform at once;
- opens new Freeform windows as Moto's mini windows.

## Why some apps don't get Freeform

The Moto launcher doesn't decide which apps can go into Freeform. It asks
Moto's freeform system app (`com.motorola.freeform`), which leaves out:

1. **Games.** Each app is checked against Moto Game Mode's app database, and
   anything classed as a game is dropped. Apps whose launch screen is locked
   to landscape are dropped as well.
2. **A built-in blocklist** of about 46 apps in `framework-res`
   (`zz_moto_un_support_freeform_apps_list`): mostly Moto's own apps, plus
   Settings, Contacts, the Google app and Assistant.
3. **Very old apps** (targeting Android 6.0 or earlier) with a non-resizable
   resize mode.

The Android developer options *Force activities to be resizable* and *Enable
non-resizable in multi window* don't affect this list.

Moto already has a switch for the first rule: a hidden preference,
`is_support_game_apps`, that skips both the game and landscape checks. It is
only reachable from an unexported debug screen.

## What the module does

- **Turns on `is_support_game_apps`** each boot, once the phone is unlocked,
  if it isn't already on. When it has to change it, it restarts the freeform
  app and the launcher so the list is rebuilt.
- **Empties the blocklist** (needs LSPosed). Inside Moto's freeform app, the
  hook app makes both blocklists read as a placeholder package name. It doesn't
  use an empty value, because Moto falls back to the original list when the
  value is empty. The hook also makes `is_support_game_apps` read as on for
  every user, including clone apps.
- **Action button:** re-applies the setting and restarts the launcher.

Developer options still need *Force activities to be resizable* on for apps
that declare themselves non-resizable.

## Brave on the unfolded screen

Motorola ships a compatibility list
(`moto_config_third_party_compatible.xml`) that locks some apps to the cover
screen's shape on the unfolded screen and marks them non-resizable. Brave is on
it, although it resizes fine, so it opened as a tall strip until you tapped the
restart button.

Motorola can re-apply the list at boot, so on each boot the module:

- sets Brave's aspect ratio to **Full screen**, the same option as in Android's
  Settings, unless you have picked an aspect ratio yourself;
- removes the non-resizable override.

It closes Brave when it has to change either one, because an open window keeps
the old values. This covers user 0 only and doesn't need LSPosed enabled. To
add other apps, edit `APPS` in `fullscreen_apps.sh`.

## App pairs and split screen (LSPosed)

The module installs the hook app `com.trydent.freeformunlock.pairs` for user 0
(at install time and on each boot if it is missing or out of date). Enable
**Moto Freeform Tweaks** in LSPosed, with the Moto launcher, System UI and
Moto Freeform (`com.motorola.freeform`) in its scope.

The module also adds the hook app to every other user that has Moto's freeform
app, such as the clone-apps user. To unlock Freeform for cloned apps, open
**Moto Freeform Tweaks** in LSPosed, switch to that user, enable the module and
tick **Moto Freeform**.

- **App pairs on the folded screen.** On the cover screen the launcher greys
  out any pair that contains an app marked non-resizable, and tapping it shows
  "can't open at this screen size". The module reports both apps as
  launchable, so the pair opens in split screen.
- **Float a split pair.** Moto offers no Freeform option for a split pair.
  The module adds one in two places:
  - in Overview, in the app menu on a split pair, tap **Freeform**;
  - swipe up from the home bar and hold, then drop the pair on the Freeform
    target between the recent apps and the dock.

  Both apps leave split screen and open as two independent Freeform mini
  windows, side by side at the top right at the same size. When you first
  expand them, they open side by side at the top right, level and at the same
  scale. Otherwise each would expand to the app's remembered size at Moto's
  default spot, overlapping the other.
- **Freeform opens as a mini window.** Any app that newly enters Freeform
  opens in Moto's mini size, in the first free mini spot from the top right.
  That covers single apps too, from any entry point. Windows that are already
  in Freeform are left alone.

## Caveats

- Some apps on the blocklist may misbehave in a window, such as Settings or
  the camera.
- An app opened from inside a Freeform window (for example a link opening the
  browser) also starts as a mini window.
- Tested on a Razr Fold 2026 (Android 16). Other Moto devices running the same
  freeform app should behave the same way, but haven't been tested.

## Install

Flash `moto-freeform-unlock-<version>.zip` from the KernelSU or Magisk manager.
Then enable **Moto Freeform Tweaks** in LSPosed (scope: Moto launcher, System
UI and Moto Freeform) and reboot.

v1.1 emptied the blocklist with a `framework-res` overlay. Processes started
without the module's files, such as WebView renderers, crashed because they
couldn't open it. v1.2 removes the overlay.

## Uninstall

Removing the module uninstalls the hook app. The `is_support_game_apps` setting
stays on until it is turned off again from Moto's debug screen (as root):

```sh
su -c "am start -n com.motorola.freeform/.activity.FloatingViewActivity_UseToDebug"
```

Then tap **UNSUPPORT GAME APPS**.

Brave also stays set to Full screen. To undo that, set its aspect ratio back to
the default in Android's Settings.

## Build

No Gradle. You need JDK 17+, `aapt2`, `d8`, `zipalign` and `apksigner`, plus a
platform `android.jar` (API 34+). The tools are taken from `PATH`, or from the
Android SDK at `ANDROID_HOME` when they aren't on `PATH`:

```sh
./build.sh
```

`ANDROID_JAR`, `AAPT_JAR`, `D8_JAR` and `KEYSTORE` override the defaults (see
the top of `build.sh`). The APKs are signed with
`~/.android/freeformunlock.jks`, which is created on the first build. Keep that
key, because updates to the hook app must be signed with the same key.

The libxposed API sources under `app/libxposed-api` are compile-only. LSPosed
provides them at runtime.

## License

Copyright (C) 2026 Henry Tryban

Moto Freeform Unlock is free software: you can redistribute it and/or modify it under the terms of
the [GNU General Public License, version 3](LICENSE). Anyone who shares this module or a version
of it must share its full source under the same license. Versions before this license change
(commit `6f0c210` and earlier) were released under the MIT License.

`app/libxposed-api` is from [libxposed](https://github.com/libxposed/api), under the Apache
License 2.0. It keeps its own license file.

### Name and icon

The license covers the code, not the Moto Freeform Unlock name, its icon or its module ID. Use them
only to refer to this module or in unmodified builds of it. If you publish a modified version, give
it a different name, icon and module ID so it isn't mistaken for this one.
