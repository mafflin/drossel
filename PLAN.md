# Drossel: photo transfer from Sony cameras to Android

Copies photos from a Sony a5100 and a6400 to an Android phone over the camera's
own Wi-Fi, using "Send to Smartphone" mode. File transfer first, remote control later.

## Status

- [x] Camera check script: `extras/probes/probe_camera.py`
- [x] a5100 checked with one photo
- [x] App icon chosen: "Lens eye", a blackbird with a camera lens for an eye
- [x] App UX agreed using the clickable mockup: `extras/mockup/index.html`
- [x] a5100 rechecked with 29 photos and 2 videos
- [x] a6400 checked through the app with 6 picked JPEGs, and a recording of its lists
- [x] 1. `:camera` protocol module, tested against a fake camera
- [x] 2a. `:app` first version: add cameras, Get picked photos, save to `Pictures/Drossel`
- [x] 2b. First version tried on a real phone with both cameras: 5 picked JPEGs from the a5100,
  6 from the a6400
- [x] 3a. Folder setting, tried on a real phone
- [x] 3b. Browse all, part 1 (grid, select, save, finish), tried on a real phone with both cameras
- [ ] 4. Transfers that continue with the screen off or the app in the background: built, but not
  yet tried on a real phone

## MVP

### Main flow: photos picked on the camera

1. On the camera, choose Send to Smartphone > Select on This Device and pick photos.
2. In the app, tap **Get picked photos** on a saved camera. No other choices.
3. The app connects, finds the picks and saves the originals, showing progress.
4. When everything is saved, it closes the camera's transfer mode. If anything failed, it
   leaves it open so the user can retry.

Special cases:
- Already saved photos are skipped and counted.
- Nothing picked: show the camera steps and offer Browse all.
- Camera offers no originals for JPEGs (send size set to 2M): stop and explain. Never
  save small copies silently.
- RAW-only photos: save the JPEG preview and say so.

### Second flow: browse all

Choose Select on Smartphone on the camera and **Browse all** in the app: a grid grouped by
date, saved photos marked, select and save, Finish on camera.

On a camera's card, both flows share one row: a wide **Get picked photos** button, then a round
button with a grid icon for Browse all (named for screen readers, with a long-press tooltip).
There's room for one more round button later, such as remote control.

### Setup and settings

- Add a camera once: choose it from Android's list of nearby devices (`CompanionDeviceManager`,
  no location permission, but location must be on) or type its name, then enter the password.
- **Save photos to:** `Pictures/Drossel` by default (`/storage/emulated/0/Pictures/Drossel`).
  Another folder can be chosen with Android's folder picker. A change applies to new photos
  only.

Not in the MVP: video, QR/NFC pairing, auto-sync, RAW, remote control.

## Protocol

Control is SOAP over HTTP at `192.168.122.1:64321`. Photo URLs come from the camera's
replies and use another port (60151 on both cameras).

| | a5100 (our checks) | a6400 (our checks, fw 2.00) |
|---|---|---|
| Model name | `DmsDescPush.xml`, `DigitalImagingDesc.xml` | `dd.xml` |
| `dd.xml` | 404 | available |
| `PushRoot` | only the picked photos; error 500 with Select on Smartphone | the same |
| `PhotoRoot` | Date > day > photos | Date > day > photos |
| Original JPEG | yes, `res` with `size` and `resolution` | yes, listed like on the a5100 |
| RAW | not tested, not needed | JPEG versions only (published capture) |
| Partial download (`Range`) | rejected, HTTP 406 | rejected, HTTP 406 |
| Speed | about 3 MB/s | unknown: the one test download stalled after 5.8 of 13.8 MB |
| Listing 20 photos | up to 0.4 s for 11 | about 1.2 s |

Also seen on the a5100: `X_TransferStart` works, and photo IDs change every session, so
they can't be used to recognise saved photos.

`PushRoot` contains only the picked photos on both cameras, confirmed with the app.
**Get picked photos** must read `PushRoot` only, never fall back to `PhotoRoot`.

Both list the oldest day and photo first. Days are named like `2025-1-4` and come with a count
that may include videos.

Open question:
- Does the a6400 sometimes pause for more than 15 seconds? If so, the read timeout is too short.
  `probe_camera.py a6400-slow --timeout 60` would tell.

## Design

Kotlin, Compose, coroutines, OkHttp. Min SDK 29 (Android 10).

### `:camera` (plain Kotlin, no Android code)

- **Connect:** read the model name from whichever description file has it.
- **List picked:** read `PushRoot` only.
- **List all:** read `PushRoot` and `PhotoRoot`, merge duplicates, mark photos picked on
  the camera. Either may fail. Load page by page, newest day first, stepping by the number
  returned.
- **Choose the file:** prefer the original. Otherwise return a clearly labelled preview,
  including for RAW. Never name a JPEG `.ARW`.
- **Take turns:** listings, thumbnails and downloads run one at a time.
- **Download:** one at a time, with progress and cancel. Check the byte count. Restart
  the file after a dropped connection, because resuming is not supported.
- **Finish:** `X_TransferStart` is best effort. `X_TransferEnd` closes the camera's transfer
  mode: the app sends it after picked photos are all saved, or on Finish on camera.
- **Test:** fake camera based on real responses with device IDs removed. Mark invented
  cases (long lists, RAW, a6400) as such until real ones replace them.

### `:app` (Android)

- **Wi-Fi:** join with `WifiNetworkSpecifier` and bind OkHttp to that network. The camera
  has no internet, so Android may otherwise use mobile data.
- **Permissions:** only notifications, asked for once when the first transfer starts saving
  (Android 13 and later). Transfers work without it. Android's own prompt covers joining the Wi-Fi.
  Target SDK stays at 36, because targeting 37 requires asking for `ACCESS_LOCAL_NETWORK`.
- **Plain HTTP** is only allowed to 192.168.122.1 (`network_security_config.xml`).
- **Saving:** the default folder uses MediaStore and needs no storage permission; entries
  stay pending until the byte count matches. A chosen folder uses the Storage Access
  Framework with a remembered permission, and must be on the phone or its SD card. Partial
  files are deleted, after a crash before the next save. If the folder is gone, say so before
  joining the camera's Wi-Fi instead of saving elsewhere.
- **Already saved:** keep a record per camera of file name, capture time and size.
- **Transfers** belong to the app, not to a screen (`CameraWork`). A foreground service
  (`TransferService`, type `connectedDevice`) keeps the app and the processor running, and shows
  the progress in a notification. Back and Cancel ask before stopping, also from the notification.
  - The screen stays on only while connecting and listing.
  - If the app is closed during a transfer, it leaves the camera's Wi-Fi afterwards and keeps the
    result until Android removes the app from memory. Saving more connects again.
  - To check on a phone: Android may slow down the Wi-Fi while the screen is off, and since
    Android 14 apps can't prevent that. On Android 10 to 13 a Wi-Fi lock might help; add one only
    if a phone needs it.
- **First contact:** keep trying for about 10 seconds after joining the Wi-Fi.
- **Test:** the parts that need Android run in Robolectric, a simulated Android.

## Cameras

Supported: a5100 and a6400, the two we can test. No model is blocked; others that use Send to
Smartphone may work. The rest of this list was reported working by other projects.

The app reads the model from the Wi-Fi name (`DIRECT-xxxx:ILCE-6400`) and shows an icon by
body shape. The files are in `extras/icons/cameras/`, without a background, each with a lighter
`-dark` version for dark mode:

| Icon | Models |
|---|---|
| `a5100` | a5100 |
| `a6400` | a6000, a6400, a6600 |
| `full-size` | a7 III, a7R III, a7S, a77 II |
| `pocket` | RX100 III / VI / VII, HX90V, HX99, WX300, WX350 |
| `long-zoom` | RX10 IV |
| Generic camera icon | everything else |

The WX350 uses address 10.0.0.1 instead of 192.168.122.1, so it would need a small addition.

## App icon

A blackbird's head on pale blue, with a camera lens for its eye: `extras/icons/blackbird-lens-eye.svg`,
with `extras/icons/blackbird-lens-eye-mono.svg` for Android's themed icons. Both are converted to the
`ic_launcher_*` vector drawables, with the blue background and the bird as separate layers.
The blackbird ideas are in `extras/icons/blackbird.html`, the earlier ones in `extras/icons/index.html`.

## Building

- `:camera`: `./gradlew :camera:build`. In the dev container, mise provides Java and Gradle
  (`mise.toml`), and Gradle needs the container's proxy passed as `-Dhttps.proxyHost`/`-Dhttps.proxyPort`.
- Kotlin 2.5.0, OkHttp 5.5.1, Java 17 bytecode. The test data in `camera/src/testFixtures/resources/a5100`
  and `*-card` is recorded from the real cameras, with device IDs removed and made-up photo
  names, dates and session numbers; `extras/probes/probe-*/` stays out of git.
- `:app`: run it from Android Studio, or `./gradlew :app:assembleDebug`. It needs an
  Android SDK, which the dev container doesn't have.

## Later, optional: photo viewer and transfer list

- **Full-screen viewer:** would only help to choose between similar photos before saving. The
  gallery app shows saved photos better, and saving takes a few seconds per photo.
- **List of photos in a transfer:** the grid already marks saved and failed photos, and the card
  below shows the progress and lets the user retry.

## Later, optional: add a camera by QR code

Saves typing the password. The a6400 shows a QR code on its connection screen, the a5100 doesn't,
so choosing or typing the camera must stay. The code of an a6400 looks like this (made-up values):

`W01:S:xxE1;P:password;C:ILCE-6400;M:000000000000;`

- The Wi-Fi name should be `DIRECT-` + `S` + `:` + `C`, here `DIRECT-xxE1:ILCE-6400` (not yet
  compared with a camera's screen). `P` is the password. `M` is probably the hardware address,
  and not needed.
- **Scan QR code** next to **Choose camera**, also under Wi-Fi details. It fills in the fields, and
  the user still taps Save. Any other code: "This isn't a Sony camera code".
- Google's code scanner (`play-services-code-scanner`) needs no camera permission, but does need
  Google Play services. Hide the button on phones without them.

## Later: remote control

This is a separate protocol; port 64321 only covers transfer. The a5100 probably uses
Sony's older JSON API through its Smart Remote app. The a6400 is unclear and may need
PTP/IP. Only the Wi-Fi connection code is expected to be reusable.
