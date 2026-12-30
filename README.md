<h1><img src="docs/icon.svg" width="40" alt=""> Drossel</h1>

Copy photos from a Sony camera and control it over Wi-Fi. For Android 10+ and macOS 14+.

**Android:**

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home screen with two cameras">
  <img src="docs/screenshots/browse.png" width="23%" alt="Photo grid with four photos selected">
  <img src="docs/screenshots/saving.png" width="23%" alt="Saving four photos, with clocks on those still waiting">
  <img src="docs/screenshots/remote.png" width="23%" alt="Remote control with live view, camera settings, the last photo, and a switch for photos and videos">
</p>

**Mac:**

<p align="center">
  <img src="docs/screenshots/mac-home-dark.png" width="49%" alt="Mac app with two cameras, in dark mode">
  <img src="docs/screenshots/mac-photos.png" width="49%" alt="Mac app with the camera's photos sorted by day, and checks on the saved ones">
  <img src="docs/screenshots/mac-remote-settings.png" width="49%" alt="Mac app with live view, camera settings, the last photo and shutter button">
  <img src="docs/screenshots/mac-remote.png" width="49%" alt="Mac app with live view and a preview of the last photo above the shutter button">
</p>

## Features

- Copy the photos you picked on the camera, or browse the whole card by date
- Remote control with live view, for photos and videos, with a preview of the last photo
- Original JPEGs, no duplicates

RAW files and videos can't be copied. Remote shots stay on the camera's card, and the app shows only
a preview.

## Installation

Download the app from [Releases](https://github.com/mafflin/drossel/releases).

**Android:** open the APK and allow the install if asked.

**Mac:** the app isn't notarized, so macOS blocks it the first time:

1. Unzip it, move **Drossel** to Applications and open it. Close the warning.
2. In System Settings > Privacy & Security, click **Open Anyway**.

## Usage

1. Open **Send to Smartphone** on the camera.
2. In the app, tap **Add camera**, pick yours and enter the password from its screen.
3. Open one of these on the camera, then tap **Connect**:
   - **Select on This Device:** pick photos on the camera. Android saves them right away, the Mac
     after you click Save.
   - **Select on Smartphone:** browse the card in the app.
   - **Remote control:** see the table.

| Cameras | Send photos | Remote control |
|---|---|---|
| a5000, a5100, a6000, a6300, a6500, a7 II, a7R II, a7S, a7S II, RX1R II, RX10 II–III, RX100 III–V, HX60, HX80, HX90, HX400, WX500 | Wireless > Send to Smartphone | Application > Application List > Smart Remote Embedded |
| a77 II | Wireless > Send to Smartphone | Wireless > Ctrl w/ Smartphone |
| a99 II | Wireless > Send to Smartphone | Wireless > Ctrl w/ Smartphone > On, then Connection Info. |
| a6100, a6400, a6600, a7 III, a7C, a7R III–IV, a9 II, RX10 IV, RX100 VA, RX100 VI–VII, HX95, HX99, WX700, WX800, ZV-1 | Network > Send to Smartphone Func. > Send to Smartphone | Network > Ctrl w/ Smartphone > On, then Connection |
| a9 | Network > Send to Smartphone | Network > Ctrl w/ Smartphone > On, then Connection Info. |
| RX0 | Network > Send to Smartphone | Network > Ctrl w/ Smartphone > On, Connection Type > Single, then Connection Info. |

Photos go to `Pictures/Drossel`, or a folder you choose.

To find the camera, Android needs Wi-Fi and location turned on. The Mac app needs Location access to
see Wi-Fi names.

## Cameras

Tested with the a5100 and a6400. The others in the table should work too.

- **All:** photo transfer, live view, photos, videos, self-timer, exposure compensation
- **Ctrl w/ Smartphone:** also white balance, shutter speed, aperture, ISO, bursts and half-press
  focus. For video, set the mode dial to video.
- **Smart Remote Embedded:** change other settings on the camera. It focuses when it takes the photo.

The a1, a7 IV, a7R V, FX3, FX30 and ZV-E10 probably won't work, because they seem to connect to
phones differently.

If the remote control lags on your phone, turn off Bluetooth.

## Development

**Android:** open `android/` in Android Studio, or run `./gradlew assembleDebug` there. Checks:

```
cd android
./gradlew testDebugUnitTest :camera:test lintDebug spotlessCheck detekt
```

**Mac:** `mac/App/build.sh` builds and opens the app (needs Xcode), `mac/App/release.sh` makes the
release zip. Tests:

```
swift test --package-path mac/Camera
swift test --package-path mac/App
```

- `android/app/`, `mac/App/`: the apps
- `android/camera/`, `mac/Camera/`: the camera library, in Kotlin and Swift
- `docs/mockup/index.html`: clickable mockup of all screens

## License

[MIT](LICENSE). Not affiliated with Sony.
