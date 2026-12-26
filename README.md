<h1><img src="docs/icon.svg" width="40" alt=""> Drossel</h1>

An Android app that copies photos from a Sony camera to your phone, and controls the camera, over its own Wi-Fi.

<p>
  <img src="docs/screenshots/home.png" width="24%" alt="Home screen with two cameras">
  <img src="docs/screenshots/browse.png" width="24%" alt="Photo grid with five photos selected">
  <img src="docs/screenshots/remote.png" width="24%" alt="Remote control with live view, camera settings and shutter button">
  <img src="docs/screenshots/home-dark.png" width="24%" alt="Home screen in dark mode">
</p>

<sub>The remote control is from the real app, with the picture from another shot. The other screenshots are from the <a href="docs/mockup/index.html">design mockup</a>.</sub>

## Features

- **Get picked photos:** saves the photos you picked on the camera.
- **Browse all:** shows the whole card by date, so you can choose on the phone.
- **Remote control:** shows what the camera sees and takes photos, with self-timer and exposure
  compensation. On cameras that allow it, such as the a6400, you can also change white balance,
  shutter speed, aperture and ISO, and shoot bursts. The photos stay on the camera's card.
- Saves original JPEGs and skips photos you already have.
- Keeps saving in the background.

RAW photos and videos aren't supported.

## Usage

1. On the camera, open **Send to Smartphone**.
2. In the app, tap **Add camera**, choose your camera and enter the password from its screen.
3. Choose what to send:
   - **Select on This Device** on the camera, pick photos, then tap **Get picked photos** in the app.
   - **Select on Smartphone** on the camera, then tap the grid button (**Browse all**) in the app.

For the remote control, open it on the camera, then tap the third button on the camera's card in the
app. It uses the same Wi-Fi name and password.

- **a5100:** Application > Application List > Smart Remote Embedded
- **a6400:** Network > Ctrl w/ Smartphone > On, then Connection

## Cameras

| | a5100 | a6400 |
|---|---|---|
| Copy photos | yes | yes |
| Live view, shutter, self-timer, exposure compensation | yes | yes |
| Hold the shutter to focus | no | yes |
| White balance, shutter speed, aperture, ISO, bursts | no | yes |

Other Sony cameras with Send to Smartphone may work, but are untested. The app offers what the
camera allows at the moment, which depends on its mode and settings.

If the remote control lags, turn off Bluetooth on the phone. It can slow down the Wi-Fi.

## Development

Open the project in Android Studio, or build it with `./gradlew assembleDebug`. The debug app
installs next to the one from the store. All checks:

```
./gradlew testDebugUnitTest :camera:test lintDebug spotlessCheck detekt
```

- `camera/` talks to the camera and has no Android code: SOAP for photos (`SonyCamera`), JSON for the
  remote control (`SonyRemote`). Its tests use replies recorded from real cameras, with made-up names
  and dates.
- `app/` joins the camera's Wi-Fi, saves photos and has the screens (Jetpack Compose).
- `docs/mockup/index.html` is a clickable mockup of all screens. Please keep it matching the app.
- The debug app logs slow and failed requests of the remote control: `adb logcat -d -s Drossel`

## License

[MIT](LICENSE). Not affiliated with Sony.
