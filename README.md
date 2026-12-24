# Project Lumirage

LSPosed module for **LineageOS 23.2 (Android 16)** and **LineageOS 24**. Brings back options
that Google hid and Lineage lost along the way, and puts them where they belong in the system

Tested on a Fairphone 5 with official LineageOS 24

## Installation

1. Get the APK from [Releases](https://github.com/lixkote/ProjectLumirage/releases)
2. Enable it in LSPosed for **System UI**, **Wallpaper & style**, **Trebuchet** and **Settings**
3. Reboot

Fonts need root (Magisk / KernelSU / APatch), the rest only LSPosed

## Features

**Notifications & Quick Settings**
- Separate panels like in the Android 17 leaks, swipe between them
- Google style header with a big clock and date / status chips
- Media player and volume slider in Quick Settings
- Translucent or solid background

**Wallpaper & style**
- Any custom colour and the Android 17 palette styles
- Lock screen clock position, size and date alignment
- Lato and Rubik fonts from LineageOS 23.0
- Icon packs for Trebuchet

**Navigation bar and Trebuchet**
- Button combinations with partial screenshot and notifications buttons
- App drawer with the search bar at the bottom or with pages instead of the list
- "Clear all" in recents instead of the screenshot button

## Build

Needs JDK 17+ and the Android SDK (platform `android-36`)

```sh
ANDROID_JAR=~/Android/Sdk/platforms/android-36/android.jar \
LUMIRAGE_KEY=/path/to/key.pem ./tools/build.sh
```

The APK lands in `out/`. Without `LUMIRAGE_KEY` it gets signed with a throwaway key

## Credits

Lato (© Łukasz Dziedzic) and Rubik are under the SIL Open Font License 1.1.
Some UI icons come from LineageOS and Material Symbols (Apache 2.0)

Licensed under GPL-3.0
