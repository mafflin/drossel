import Foundation

/// The replies recorded for the Android app's tests, so that there's only one copy.
private let recordings = URL(filePath: #filePath)
    .appending(path: "../../../../../android/camera/src/testFixtures/resources")
    .standardizedFileURL

let recordedHost = "192.168.122.1"
/// The camera's own address for photos.
private let recordedMediaAddress = "http://\(recordedHost):60151"

func recording(_ name: String, type: String = "xml") -> String {
    let file = recordings.appending(path: "\(name).\(type)")
    guard let text = try? String(contentsOf: file, encoding: .utf8) else {
        preconditionFailure("Missing recording \(file.path())")
    }
    return text
}

extension FakeCamera {
    /// The photos picked on the camera.
    public static let pickedFolder = "PushRoot"
    /// All photos on the card.
    public static let cardFolder = "PhotoRoot"
    /// Where real cameras describe their remote control. The a6400 has only the first one.
    public static let devicePath = "/dd.xml"
    public static let a5100RemotePath = "/scalarwebapi_dd.xml"
    /// How many photos `playA5100Card` has.
    public static let a5100CardPhotos = 29

    private static let mediaServer = "DmsDescPush"
    private static let device = "dd"
    private static let a5100Descriptions = [mediaServer, "DigitalImagingDesc"]
    private static let a5100 = "a5100"
    private static let a5100Card = "a5100-card"
    private static let a6400Card = "a6400-card"

    /// Recorded from a real a5100 with one photo.
    public func playA5100() {
        playDescriptions(Self.a5100, Self.a5100Descriptions)
        play([
            Self.pickedFolder: "a5100/browse-PushRoot",
            Self.cardFolder: "a5100/browse-PhotoRoot",
            "02_00_0000000001_000000_000000_000000": "a5100/browse-dates",
            "03_01_0000000001_000006_000000_000000": "a5100/browse-day",
        ])
    }

    /// Recorded in Select on Smartphone mode: 29 photos and 2 videos from 6 days.
    public func playA5100Card() {
        playDescriptions(Self.a5100Card, Self.a5100Descriptions)
        playCard(Self.a5100Card, session: "0000000002", days: 1...6)
    }

    /// Recorded in Select on Smartphone mode, but only 3 of 17 days.
    public func playA6400Card() {
        playDescriptions(Self.a6400Card, [Self.mediaServer, Self.device])
        playCard(Self.a6400Card, session: "0000000003", days: 15...17)
    }

    /// Only the description, at the same path as on a real a5100.
    public func playA5100Remote() {
        let description = recording("a5100-remote/description")
        // Links to other hosts are ignored.
        let host = address.host() ?? recordedHost
        setFile(Self.a5100RemotePath, description.replacing(recordedHost, with: host))
    }

    /// Only the description, at the same path as on a real a6400.
    public func playA6400Remote() {
        setFile(Self.devicePath, recording("a6400-remote/description"))
    }

    private func playDescriptions(_ camera: String, _ names: [String]) {
        for name in names { setFile("/\(name).xml", recording("\(camera)/\(name)")) }
    }

    private func playCard(_ name: String, session: String, days: ClosedRange<Int>) {
        var folders = [
            Self.cardFolder: "\(name)/root",
            "02_00_\(session)_000000_000000_000000": "\(name)/dates",
        ]
        for day in days {
            let number = String(format: "%06d", day)
            folders["03_01_\(session)_\(number)_000000_000000"] = "\(name)/day\(day)"
        }
        play(folders)
    }

    /// Recordings by folder.
    private func play(_ folders: [String: String]) {
        for (folder, name) in folders {
            let reply = recording(name).replacing(recordedMediaAddress, with: mediaAddress)
            setFolder(folder) { _, _ in reply }
        }
    }
}
