import Foundation

/// Why a request failed. `subject` names what was asked for.
public enum CameraError: Error {
    /// The camera is asleep, out of range, or not in the right mode.
    case unreachable(cause: any Error)
    /// The Mac has no Wi-Fi, or macOS doesn't let the app use the local network.
    case noNetwork(cause: any Error)
    case refused(subject: String, httpStatus: Int)
    case badReply(subject: String)
    case incompleteDownload(name: String, cause: (any Error)?)
    /// For example because the Mac is full.
    case cannotSave(cause: any Error)
    /// The camera may be in Send to Smartphone mode.
    case notInRemoteMode
    /// Usually because of the camera's current settings. Only from the remote control.
    case declined(subject: String, code: Int)
    /// Most likely the camera couldn't focus.
    case noPhotoTaken
}
