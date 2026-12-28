<h1><img src="docs/icon.svg" width="40" alt=""> Drossel</h1>

Photo transfer and remote control for Sony cameras, over the camera's own Wi-Fi. For Android 10 and
macOS 14 or later.

<p>
  <img src="docs/screenshots/home.png" width="24%" alt="Home screen with two cameras">
  <img src="docs/screenshots/browse.png" width="24%" alt="Photo grid with five photos selected">
  <img src="docs/screenshots/remote.png" width="24%" alt="Remote control with live view, camera settings and shutter button">
  <img src="docs/screenshots/home-dark.png" width="24%" alt="Home screen in dark mode">
</p>

On the Mac:

<p>
  <img src="docs/screenshots/mac-home-dark.png" width="49%" alt="Mac app with two cameras, in dark mode">
  <img src="docs/screenshots/mac-photos.png" width="49%" alt="Mac app saving photos, with the camera's photos sorted by day">
  <img src="docs/screenshots/mac-remote.png" width="49%" alt="Mac app with live view, camera settings and shutter button">
  <img src="docs/screenshots/mac-remote-dark.png" width="49%" alt="Remote control in dark mode, with more settings that can be changed">
</p>

## Features

- **One button:** Connect finds out what's open on the camera and does what fits.
- **Photos:** save the ones you picked on the camera, or see the whole card by date and choose in the
  app.
- **Remote control:** see what the camera sees, take photos and record videos. They stay on the
  camera's card.
- Saves original JPEGs and skips photos you already have.

RAW photos and videos can't be copied.

## Usage

1. On the camera, open **Send to Smartphone**.
2. In the app, choose **Add camera**, then your camera, and enter the password from its screen.
3. Open one of these on the camera, then choose **Connect** in the app:
   - **Send to Smartphone > Select on This Device**, and pick photos. Android saves them right away.
     On the Mac, they're already selected, so you only click Save.
   - **Send to Smartphone > Select on Smartphone**. The app shows the whole card.
   - The remote control.

Where to find them in the camera's menu:

| Cameras | Send photos | Remote control |
|---|---|---|
| **a5100**, a5000, a6000, a6300, a6500, a7 II, a7R II, a7S, a7S II, RX100 III–V, RX10 II–III, RX1R II, HX60, HX80, HX90, HX400, WX500 | Wireless > Send to Smartphone | Application > Application List > Smart Remote Embedded |
| a77 II | Wireless > Send to Smartphone | Wireless > Ctrl w/ Smartphone |
| a99 II | Wireless > Send to Smartphone | Wireless > Ctrl w/ Smartphone > On, then Connection Info. |
| **a6400**, a6100, a6600, a7 III, a7R III–IV, a7C, a9 II, RX100 VA, RX100 VI–VII, RX10 IV, HX95, HX99, WX700, WX800, ZV-1 | Network > Send to Smartphone Func. > Send to Smartphone | Network > Ctrl w/ Smartphone > On, then Connection |
| a9 | Network > Send to Smartphone | Network > Ctrl w/ Smartphone > On, then Connection Info. |
| RX0 | Network > Send to Smartphone | Network > Ctrl w/ Smartphone > On, Connection Type > Single, then Connection Info. |

Only the cameras in bold are tested. The menus of the others are from Sony's help guides.

The Mac saves to `Pictures/Drossel`, or a folder you choose. It asks for Location access, because
macOS only shows Wi-Fi names to apps that have it.

## Cameras

| | a5100 | a6400 |
|---|---|---|
| Copy photos | yes | yes |
| Live view, shutter, self-timer, exposure compensation | yes | yes |
| Record videos | yes | yes, with the mode dial on video |
| Hold the shutter to focus | no | yes |
| White balance, shutter speed, aperture, ISO, bursts | no | yes |

The a5100 column is for its built-in Smart Remote Embedded. Sony's newer Smart Remote Control app
offers more, but Sony no longer provides it, and it's untested with Drossel.

The other cameras in the [menu table](#usage) should work, but are untested.

Cameras with a **Smartphone Connect** menu probably don't work, because they seem to use a different
connection: ZV-E10, a1, a7 IV, a7R V, FX3 and FX30.

The RX10 (the first one), WX220 and WX350 don't work, because they use a different address.

If the remote control lags on the phone, turn off its Bluetooth. It can slow down the Wi-Fi.

## Development

**Android:** open `android/` in Android Studio, or build it there with `./gradlew assembleDebug`. All
checks:

```
cd android
./gradlew testDebugUnitTest :camera:test lintDebug spotlessCheck detekt
```

**Mac:** build and open it with `mac/App/build.sh`. Needs Xcode. Tests:

```
swift test --package-path mac/Camera
swift test --package-path mac/App
```

- `android/app/`: the Android app
- `android/camera/`: its Kotlin library for the camera: photo downloads, remote control and live view
- `mac/App/`: the Mac app
- `mac/Camera/`: the same camera library in Swift
- `docs/mockup/index.html`: clickable mockup of all screens

## License

[MIT](LICENSE). Not affiliated with Sony.
