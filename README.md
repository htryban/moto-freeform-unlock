# Moto Freeform Unlock

A KernelSU / Magisk module that lets every app open in **Freeform** from the
Motorola launcher's long-press menu, including games, landscape-only apps and
the apps on Moto's built-in blocklist.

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
- **Empties the blocklist** with a static resource overlay over
  `framework-res`. It replaces the list with a placeholder package name
  instead of an empty value, because Moto falls back to the original list
  when the value is empty.
- **Action button:** re-applies the setting and restarts the launcher.

Developer options still need *Force activities to be resizable* on for apps
that declare themselves non-resizable.

## Caveats

- Some apps on the blocklist may misbehave in a window, such as Settings or
  the camera.
- Tested on a Razr Fold 2026 (Android 16). Other Moto devices running the same
  freeform app should behave the same way, but haven't been tested.

## Install

Flash `moto-freeform-unlock-<version>.zip` from the KernelSU or Magisk manager
and reboot.

## Uninstall

Removing the module removes the overlay. The `is_support_game_apps` setting
stays on until it is turned off again from Moto's debug screen (as root):

```sh
su -c "am start -n com.motorola.freeform/.activity.FloatingViewActivity_UseToDebug"
```

Then tap **UNSUPPORT GAME APPS**.

## Build

Requires the Android SDK (build-tools and a platform `android.jar`):

```sh
./build.sh
```

The overlay is signed with `~/.android/debug.keystore` unless `KEYSTORE` is
set.

## License

MIT
