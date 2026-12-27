# Castoff Android

[![Get it on Obtainium](https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/lviss/castoff-android)

Castoff Control is the Android companion app for [castoff](https://github.com/lviss/castoff): a
lightweight program to turn any screen into an appliance-like media player, controlled from your phone
instead of a remote. This app lets you control playback, share videos and photos straight to the
TV, and manage its idle-screen wallpapers.

This app only talks to a castoff instance over the local network; it doesn't do anything on its own.
You'll need a castoff instance already running on your network (see
[lviss/castoff](https://github.com/lviss/castoff) for how to set one up, including flashing a
Raspberry Pi image).

## What it can do

- **Control playback** - resume/pause, stop, and adjust volume, with a live progress bar.
- **Share to cast** - share a video link or a photo from any other app (browser, YouTube, Photos)
  straight to the TV using Android's normal share sheet.
- **A play queue** - see what's queued up, jump to any item, or clear the queue.
- **A wallpapers screen** - see and manage the photos set to rotate on the TV's idle screen.
- **Idle-screen settings** - set the clock format, how long each picture stays up during the
  idle-screen rotation, and whether photos zoom to fill the screen instead of showing black bars.

<p align="center">
  <img src="docs/images/control.png" width="260" alt="Control tab showing playback controls and queue">
  <img src="docs/images/wallpapers.png" width="260" alt="Wallpapers tab showing stored photos">
</p>

## Installing

Pick one:

- **Download from Obtanium** - Obtainium checks GitHub for updates and is free & open-source. See the button at the top of the page.
- **Download a release** - see the [Releases page](https://github.com/lviss/castoff-android/releases)
  for a signed APK attached to each tagged release.
- **Download a dev build** - every push to this repo builds a debug APK automatically. Open the
  [Actions tab](https://github.com/lviss/castoff-android/actions), pick the most recent successful
  run, and download the APK from its "Artifacts" section.
- **Build it yourself** - with [Android Studio](https://developer.android.com/studio) installed,
  open this project and run it, or from a terminal with JDK 17 and the Android SDK installed:

  ```sh
  ./gradlew assembleDebug
  ```

  The APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

Then install the APK on your phone. You'll need to enable "install from unknown sources" (or
"allow from this source") for whichever app you use to open the APK file - Android will prompt you
for this the first time.

## Using it

1. Open the app and go to the **Settings** tab.
2. Enter your castoff instance's IP address and port `46899`, then tap Save.
3. Switch to the **Control** tab - it should now show "Connected" and let you control playback.
4. To cast something, share a video link or a photo to the app from any other app's share sheet
   (look for "Castoff Control" in the list).

<p align="center">
  <img src="docs/images/share_1.jpg" width="260" alt="Select share button">
  <img src="docs/images/share_2.jpg" width="260" alt="Select Castoff Control">
</p>

## VPN

Works great over Wireguard/Tailscale so you can control from any network anywhere without worrying about which wifi you're on.

## Contributing

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for architecture notes, the protocol details, and
manual-testing instructions.

## Credits / prior art

- [FCast](https://fcast.org/) / [futo-org/fcast](https://github.com/futo-org/fcast) - the local
  control protocol this client implements a subset of.
- [lviss/castoff](https://github.com/lviss/castoff) - the Castoff Daemon this app controls.
