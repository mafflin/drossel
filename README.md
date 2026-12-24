<h1><img src="docs/icon.svg" width="40" alt=""> Drossel</h1>

An Android app that copies photos from a Sony camera to your phone, and controls the camera, over its own Wi-Fi.

<p>
  <img src="docs/screenshots/home.png" width="19%" alt="Home screen with two cameras">
  <img src="docs/screenshots/browse.png" width="19%" alt="Photo grid with five photos selected">
  <img src="docs/screenshots/transfer.png" width="19%" alt="Saving photo 5 of 12">
  <img src="docs/screenshots/remote.png" width="19%" alt="Remote control with live view, camera settings and shutter button">
  <img src="docs/screenshots/home-dark.png" width="19%" alt="Home screen in dark mode">
</p>

<sub>The remote control is from the real app, with the picture from another shot. The other screenshots are from the design mockup.</sub>

## Features

- **Get picked photos:** saves the photos you picked on the camera.
- **Browse all:** shows the whole card by date, so you can choose on the phone.
- **Remote control:** shows what the camera sees and takes photos, with self-timer and exposure
  compensation. On cameras that allow it, such as the a6400, you can also change aperture, shutter
  speed and ISO. The photos stay on the camera's card.
- Saves original JPEGs and skips photos you already have.
- Keeps saving in the background.

RAW photos and videos aren't supported.

## Usage

1. On the camera, open **Send to Smartphone**.
2. In the app, tap **Add camera** and enter the Wi-Fi name and password from the camera's screen.
3. Choose what to send:
   - **Select on This Device** on the camera, pick photos, then tap **Get picked photos** in the app.
   - **Select on Smartphone** on the camera, then tap the grid button (**Browse all**) in the app.

For the remote control, open it on the camera, then tap the third button on the camera's card in the
app. It uses the same Wi-Fi name and password.

- **a5100:** Application > Application List > Smart Remote Embedded
- **a6400:** Network > Ctrl w/ Smartphone > On, then Connection

## License

[MIT](LICENSE). Not affiliated with Sony.
