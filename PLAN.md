# Drossel: photo transfer from Sony cameras to Android

Copies photos from a Sony a5100 and a6400 to an Android phone over the camera's
own Wi-Fi, using "Send to Smartphone" mode. The remote control comes after the file transfer.

## Status

- [x] Camera check script: `extras/probes/probe_camera.py`
- [x] a5100 checked with one photo
- [x] App icon chosen: "Lens eye", a blackbird with a camera lens for an eye
- [x] App UX agreed using the clickable mockup: `docs/mockup/index.html`
- [x] a5100 rechecked with 29 photos and 2 videos
- [x] a6400 checked through the app with 6 picked JPEGs, and a recording of its lists
- [x] 1. `:camera` protocol module, tested against a fake camera
- [x] 2a. `:app` first version: add cameras, Get picked photos, save to `Pictures/Drossel`
- [x] 2b. First version tried on a real phone with both cameras: 5 picked JPEGs from the a5100,
  6 from the a6400
- [x] 3a. Folder setting, tried on a real phone
- [x] 3b. Browse all, part 1 (grid, select, save, finish), tried on a real phone with both cameras
- [x] 4. Transfers that continue with the screen off or the app in the background, tried on a real
  phone
- [x] 5a. Remote control checked on both cameras: `extras/probes/probe_remote.py`
- [x] 5b. Remote control in `:camera` (`SonyRemote`), tested against a fake camera
- [x] No more small JPEG previews saved instead of RAW photos
- [x] 5c. Remote control in the app, first version: tried on a real phone
- [ ] 5d. Remote control in the app, second version: settings on the a6400
  - [x] Aperture, shutter speed and ISO, tried on the camera
  - [ ] White balance
  - [ ] Burst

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
- RAW photos: skip them and say how many. If nothing else was picked, stop and ask for JPEGs.

### Second flow: browse all

Choose Select on Smartphone on the camera and **Browse all** in the app: a grid grouped by
date, saved photos marked, select and save, Disconnect. Photos without an original, such as RAW,
are hidden. If none are left, say the card has no JPEG photos.

On a camera's card, both flows share one row: a wide **Get picked photos** button, then a round
button with a grid icon for Browse all (named for screen readers, with a long-press tooltip).
A third round button opens the [remote control](#remote-control). The ⋮ menu has Rename, Color and
Forget.
While the camera is still connected after Browse all, the card also has Disconnect, next to ⋮.
Until the camera answers, the card says "Disconnecting…" and no camera can be used.

### Help

The question mark button explains the three buttons of a camera's card, each with an icon, one sentence and the
menu path on the camera. Get picked photos has a check mark, because its button has only text.
Menus differ by model, so with several models there's a chip for each. It starts with the camera
used last. Problems show the same paths as numbered steps instead.

### Sideways

There's little height, so things sit next to each other: a camera's card is one row, the photo
filter is in the top bar, and status cards have their buttons on the right. This needs 700 dp of
width, more with larger text; otherwise the upright layout is used. The remote control has its own.

### Look

- Icons are Google's [Material Symbols](https://fonts.google.com/icons), rounded. The cameras are
  our own drawings.
- Add camera on the home screen, the save button and the transfer card float over what's behind
  them. The list and the photos have as much room at the end. Add camera shrinks to its icon while
  scrolling down. Without any cameras, it's a normal button under the welcome text.
- Top bars get a slight tint once something is scrolled behind them.
- Screens slide a bit and fade. On Android 14 and later, swiping back already shows the previous
  screen, but only where Back does nothing else: not while saving or connected to a camera that
  Back would leave.

### Setup and settings

- Add a camera once, in two steps. First **Choose camera** opens Android's list of nearby devices
  (`CompanionDeviceManager`, no location permission, but location must be on). Then only the
  password is missing. **Enter manually** asks for the Wi-Fi name, too. Phones without such a list
  start there.
- Rename a camera from the menu on its card. An empty name brings back the model name.
- Each camera's card has a color, to tell cameras apart quickly: grey, blue, orange, purple, teal or
  yellow. A new camera gets the first one that the fewest cameras have, so a single camera is grey.
  **Color** in the menu on its card changes it. Red and green are left out, because they stand for
  problems and "Connected".
- **Save photos to:** `Pictures/Drossel` by default (`/storage/emulated/0/Pictures/Drossel`).
  Tapping it opens Android's folder picker. With another folder, there's also **Use default
  folder**. A change applies to new photos only.

Not in the MVP: video, QR/NFC pairing, auto-sync, RAW, remote control (added later).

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
- **Choose the file:** only the original is saved. The camera doesn't offer one for RAW photos;
  if one ever does, the real RAW file is saved. The previews are only for thumbnails.
- **Take turns:** listings, thumbnails and downloads run one at a time.
- **Download:** one at a time, with progress and cancel. Check the byte count. Restart
  the file after a dropped connection, because resuming is not supported.
- **Finish:** `X_TransferStart` is best effort. `X_TransferEnd` closes the camera's transfer
  mode: the app sends it after picked photos are all saved, or on Disconnect.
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

## Remote control

Both cameras offer Sony's older JSON API over the same Wi-Fi name and password as the transfer. It
only works while the camera is in its own remote mode, which can't be open together with Send to
Smartphone.

| | a5100 | a6400 (fw 2.00) |
|---|---|---|
| On the camera | Smart Remote Embedded 2.0.1 | Ctrl w/ Smartphone |
| Description | `:61000/scalarwebapi_dd.xml` | `:64321/dd.xml` |
| API | port 8080, needs `startRecMode` first | port 10000 |
| Status (`getEvent`) | version 1.0 only | 1.1 and later include the focus |
| Live view | 640×424, about 19 pictures per second | 640×424, 20 to 30 with pauses of 1 to 2 s |
| Shutter | about 2 s | about 1.4 s |
| Focus separately (half-press) | no | yes |
| Self-timer | off, 2 s | off, 2, 5, 10 s |
| Exposure compensation | ±3 EV | ±5 EV |
| ISO, aperture, shutter speed | read only | offered |
| White balance, flash, burst | not offered | offered |

- What's offered changes with the camera's settings, so always ask instead of going by the model.
  In continuous shooting, for example, the a6400 has no single shutter.
- While the focus is held, the a6400 offers no settings, sends empty lists of values and leaves out the
  self-timer. The app then only takes the focus from the status.
- Changing the self-timer and exposure compensation works, and on the a6400 also aperture, shutter
  speed and ISO. Changing the others and shooting bursts hasn't been tried yet.
- The API only offers a 1616×1080 copy of a photo, no way to download the original. The app doesn't use it.
- The a6400's first status after connecting has an "Overheating Warning". Others saw it with a
  working camera too, so ignore it.
- Open question: do the a6400's live view pauses come from the camera or from weak Wi-Fi?

### First version

- A third round button on the card opens a full-screen live view, in portrait or landscape. The
  screen stays on, and leaving disconnects.
- Tap the shutter to focus and shoot. Where the camera can focus separately, hold it to focus and
  release it to shoot.
- Self-timer, exposure compensation, and ISO, aperture and shutter speed as text.
- After each photo, the app says "Photo taken" for a moment. Messages are above the picture, or on it
  if there's no room.
- During a pause, keep the last picture and say so. Clear messages if focusing fails, the camera is
  gone, set to continuous shooting, or not in its remote mode (naming the menu to open).

- `RemoteControl` runs the connection and belongs to the app, like the transfers. The live view stops
  about a second after the app is hidden, so rotating the phone doesn't interrupt it.
- Whatever ends a hold, such as sliding off the shutter, a system gesture or leaving, the camera is
  told to release the focus.

### Second version

More settings on the a6400, one step at a time. Each is tried on the camera before the next.

1. **Aperture, shutter speed (without BULB) and ISO:** together with the mode, exposure compensation
   and self-timer, they're a row of plain text: white if the camera lets the phone change them,
   otherwise grey, and blue while open.
   - Tapping a value opens its dial, a strip to swipe through. It has its own space, so nothing jumps
     and the picture stays free. Auto is the first stop for ISO.
   - The value under the mark is sent when the dial stops, or when the shutter is pressed. After quick
     changes, only the newest value is sent.
   - Double-tapping the exposure sets it to 0. Screen readers have an action for that.
   - With large text, the values take two rows. Sideways, they're on the left and the dial is under
     the picture.
2. **White balance:** the status only has the current value, so ask for the choices when it's opened.
   Offer Auto, Daylight, Shade, Cloudy, Incandescent, the four fluorescent types and Flash. If the
   camera is set to another one, show its name.
3. **Burst:** a button for Single or Burst. The status doesn't have it, so ask separately. In Burst,
   hold the shutter to shoot and release it to stop. Whatever ends a hold also stops the burst.

Not planned: video, touch focus, and zoom, because there's no power zoom lens to test it with.

## Cameras

Supported: a5100 and a6400, the two we can test. No model is blocked; others that use Send to
Smartphone may work. The rest of this list is untested: Sony lists them all for transfer to a
smartphone, and other projects reported some of them working.

The app reads the model from the Wi-Fi name (`DIRECT-xxxx:ILCE-6400`) and shows an icon by
body shape. The files are in `extras/icons/cameras/`, without a background, each with a lighter
`-dark` version for dark mode:

| Icon | Models |
|---|---|
| `a5100` | a5000, a5100 |
| `a6400` | a6000, a6100, a6300, a6400 |
| `a6600` | a6500, a6600 |
| `full-size` | a7 II / III, a7R II / III / IV, a7S II, a9, a9 II |
| `full-size-first` | a7, a7R, a7S |
| `a7c` | a7C |
| `a-mount` | a77 II, a99 II |
| `pocket` | RX100 II to VII |
| `travel` | HX50V, HX60V, HX80, HX90V, HX95, HX99, WX220, WX300, WX350, WX500 |
| `long-zoom` | RX10 to RX10 IV, HX400V |
| `rx1` | RX1R II |
| `rx0` | RX0, RX0 II |
| `zv-1` | ZV-1 |
| `zv-e10` | ZV-E10 |
| Generic camera icon | everything else |

Versions with an "A" at the end, such as the a6400A and RX100 VA, and HX models without the "V" get the
same icon.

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
