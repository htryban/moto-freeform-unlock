# Changelog

## v1.8

### What's new
- **Freeform for app pairs in the one-row Overview.** On the unfolded screen, a pair's app menu only had **Freeform** in the grid layout. It is there in the one-row layout now too.

### Upgrading
Flash `moto-freeform-unlock-v1.8.zip` in KernelSU or Magisk and reboot.

## v1.7

### What's new
- **Brave fills the unfolded screen.** Motorola's built-in compatibility list locks Brave to the cover screen's shape and marks it non-resizable, so it needed a restart button after unfolding. The module now sets Brave's aspect ratio to Full screen and removes the override, and checks again at each boot. An aspect ratio you pick yourself in Settings is kept.

### Upgrading
Flash `moto-freeform-unlock-v1.7.zip` in KernelSU or Magisk and reboot.

## v1.6

### What's new
- **New icon.** The module and its hook app have their own icon.

No changes to how the module works.

### Upgrading
Flash `moto-freeform-unlock-v1.6.zip` in KernelSU or Magisk and reboot. The hook app updates automatically and keeps its LSPosed settings.

## v1.5

### What's new
- **Update checks.** Your root manager can now tell you when a new version is out, and show its changelog.
- **Source link.** The bundled hook app names this repository in its module info, so file managers such as Trydent Files can link to it.
- **License.** Now GPLv3.

No changes to how the module works.

### Upgrading
Flash `moto-freeform-unlock-v1.5.zip` in KernelSU or Magisk and reboot. The hook app updates automatically and keeps its LSPosed settings.

## v1.4

### What's new

- **Freeform for cloned apps.** Moto's freeform app runs separately for each user. The module now adds the hook app to every other user that has Moto's freeform app, such as the clone-apps user.

### Upgrading

1. Flash `moto-freeform-unlock-v1.4.zip` in KernelSU or Magisk.
2. In LSPosed, open **Moto Freeform Tweaks**, switch to the clone user, enable the module and tick **Moto Freeform**.
3. Reboot.

Tested on a Razr Fold 2026 (Android 16).

## v1.3

### What's new

- **Floated pairs now expand side by side.** A split pair floated into Freeform opens as two mini windows. Before, tapping a mini expanded it to the app's remembered size at Moto's default spot, so the two windows overlapped at different sizes. Now the first expand puts them side by side at the top right, level and at the same scale. After that, the windows behave normally.

### Upgrading

Flash `moto-freeform-unlock-v1.3.zip` in KernelSU or Magisk and reboot. The hook app updates automatically.

If you're coming from v1.1, also open LSPosed and add **Moto Freeform** to the scope of **Moto Freeform Tweaks**. Tested on a Razr Fold 2026 (Android 16).

## v1.2

### What's new

- **Fixes WebView crashes from v1.1.** v1.1 emptied Moto's freeform blocklist with a `framework-res` overlay. Processes started without the module's files, such as WebView renderers, crashed because they couldn't open it. v1.2 removes the overlay. The blocklist is now emptied by a hook inside Moto's freeform app, which also turns `is_support_game_apps` on for every user.
- The LSPosed hook app is renamed **Moto Freeform Tweaks**. Its package name is unchanged.

### Upgrading

1. Flash `moto-freeform-unlock-v1.2.zip` in KernelSU or Magisk. The hook app updates automatically.
2. In LSPosed, open **Moto Freeform Tweaks** and add **Moto Freeform** (`com.motorola.freeform`) to its scope. Keep the Moto launcher and System UI ticked.
3. Reboot.

If you're on v1.1, upgrade: its overlay causes the crashes above. Tested on a Razr Fold 2026 (Android 16).

## v1.1

### What's new

The module now bundles an LSPosed module, **Moto Freeform Pairs** (`com.trydent.freeformunlock.pairs`), for the Moto launcher and System UI:

- **App pairs open on the folded screen.** The cover screen no longer greys out pairs that contain an app marked non-resizable.
- **Float a split pair into Freeform.** Use **Freeform** in the app menu of a split pair in Overview, or swipe up, hold, and drop the pair on the Freeform target. Both apps leave split screen and open as two independent Freeform windows, side by side at the top right at the same size.
- **New Freeform windows open as mini windows.** This applies to single apps too, from any entry point. Each window goes to the first free mini spot from the top right.
- `build.sh` builds everything without Gradle.

### Upgrading

1. Flash `moto-freeform-unlock-v1.1.zip` in KernelSU or Magisk. The hook app is installed for user 0 automatically.
2. Enable **Moto Freeform Pairs** in LSPosed. Its scope is the Moto launcher and System UI.
3. Reboot.

The Freeform unlock from v1.0 is unchanged. Tested on a Razr Fold 2026 (Android 16).

## v1.0

First release.

- Turns on Moto's hidden `is_support_game_apps` setting at boot (after unlock), so games and landscape-only apps get Freeform in the launcher.
- Replaces Moto's built-in freeform blocklist (Settings, Contacts, Google app, Assistant, Moto apps) with a framework-res overlay.
- Action button re-applies the setting and restarts the launcher.

Install: flash `moto-freeform-unlock-v1.0.zip` in KernelSU or Magisk and reboot. Tested on a Razr Fold 2026 (Android 16).
