package app.drossel

/** What the app still knows after it was closed. */
class AppStores(
    val cameras: CameraStore,
    val folders: FolderStore,
    val notificationQuestion: NotificationQuestion,
)

/** Everything that can go on with a camera. */
class CameraTasks(
    val connector: CameraConnector,
    val pickedPhotos: PickedPhotos,
    val browsePhotos: BrowsePhotos,
    val remoteControl: RemoteControl,
)
