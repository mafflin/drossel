import Foundation

/// Supported cameras have it on their own Wi-Fi. Some older ones, like the WX350, have 10.0.0.1.
/// Searching for the camera instead (SSDP) often gets no answer.
private let cameraHost = "192.168.122.1"
private let photoPort = 64321
/// Only on the a5100. The a6400 has its remote control at the port for photos.
private let remotePort = 61000

enum CameraAddress {
    /// Cameras don't encrypt.
    static let scheme = "http"

    static let photos = address(port: photoPort)
    static let remoteControl = address(port: remotePort)

    private static func address(port: Int) -> URL {
        guard let address = URL(string: "\(scheme)://\(cameraHost):\(port)/") else {
            preconditionFailure("The camera's address must be valid")
        }
        return address
    }
}
