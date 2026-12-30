package drossel.camera

/** Between two pictures of the live view. */
private const val PICTURE_INTERVAL_MS = 20L

/** What the camera sends besides replies. Tests can replace it. */
class FakePictures {
    /** By default, sends pictures until the app hangs up. */
    @Volatile
    var liveView: FakeLiveView.() -> Unit = {
        while (true) {
            picture(FakeRemote.picture)
            Thread.sleep(PICTURE_INTERVAL_MS)
        }
    }

    /** The small copy of a new photo. Null if the camera doesn't have it. */
    @Volatile var preview: () -> ByteArray? = { FakeRemote.picture }
}
