import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

public struct CameraInfo: Hashable, Sendable {
    /// For example `ILCE-5100`. Nil if the camera doesn't say.
    public let model: String?

    public init(model: String?) {
        self.model = model
    }
}

/// A Sony camera in Send to Smartphone mode.
///
/// The Mac must already be on the camera's Wi-Fi.
public final class SonyCamera: Sendable {
    public static let defaultAddress = CameraAddress.photos

    private static let descriptions = [
        DescriptionPath.mediaServer, DescriptionPath.device, DescriptionPath.digitalImaging,
    ]
    /// Another order, because the a6400's media server describes itself the same in both modes.
    private static let modeDescriptions = [
        DescriptionPath.device, DescriptionPath.mediaServer, DescriptionPath.digitalImaging,
    ]
    private static let pageSize = 50

    private let address: URL
    private let retryDelay: Duration
    private let client: HttpClient
    /// The camera can only handle one listing or download at a time.
    private let turns = Turns()

    /// `timeout` is for connecting, and between two parts of a reply.
    public init(
        address: URL = SonyCamera.defaultAddress,
        timeout: Duration = .seconds(15),
        retryDelay: Duration = .seconds(1)
    ) {
        self.address = address
        self.retryDelay = retryDelay
        client = HttpClient(timeout: timeout)
    }

    public func connect() async throws -> CameraInfo {
        for path in Self.descriptions {
            let model = try await fetchDescription(path).flatMap(findModel)
            if let model { return CameraInfo(model: model) }
        }
        return CameraInfo(model: nil)
    }

    /// Nil if the camera doesn't describe itself at this address.
    func hasRemoteControl() async throws -> Bool? {
        for path in Self.modeDescriptions {
            if let description = try await fetchDescription(path) {
                return description.text(of: remoteAddressField) != nil
            }
        }
        return nil
    }

    /// Also true if only videos are picked, which `pickedPhotos` leaves out.
    func hasPickedFiles() async throws -> Bool {
        do {
            let page = try await browse(FolderWalk.Root.picked.rawValue, from: 0, isPicked: true)
            return page.total > 0
        } catch CameraError.refused {
            return false  // The same as in `pickedPhotos`.
        }
    }

    /// The photos picked on the camera with Select on This Device.
    public func pickedPhotos() async throws -> [Photo] {
        var walk = FolderWalk(camera: self, root: .picked, isOptional: false)
        var photos: [Photo] = []
        do {
            while let page = try await walk.next() { photos += page }
        } catch CameraError.refused {
            return []  // How cameras answer in Select on Smartphone mode.
        }
        var seenIds: Set<Photo.ID> = []
        return photos.filter { photo in seenIds.insert(photo.id).inserted }
    }

    public func allPhotos() -> PhotoPages {
        PhotoPages(camera: self)
    }

    /// Optional: shows "Transferring" on the camera. Returns false if it refuses.
    public func startTransfer() async throws -> Bool {
        try await push(.startTransfer)
    }

    /// Closes Send to Smartphone, which also ends the Wi-Fi. Returns false if refused.
    public func finishTransfer() async throws -> Bool {
        try await push(.finishTransfer)
    }

    /// Downloads a photo and returns its size in bytes.
    ///
    /// The camera can't resume, so every attempt starts over: `open` must return an empty
    /// destination each time. After any error, including cancellation, the caller should delete the
    /// incomplete file.
    ///
    /// `onProgress` gets the bytes of this attempt and the total, if known, on a background thread.
    public func download(
        _ file: PhotoFile,
        attempts: Int = 3,
        onProgress: @escaping @Sendable (_ received: Int64, _ total: Int64?) -> Void = { _, _ in },
        to open: @escaping @Sendable () throws -> any PhotoDestination
    ) async throws -> Int64 {
        let steps = DownloadSteps(open: open, onProgress: onProgress)
        return try await turns.wait {
            var lastError: (any Error)?
            for attempt in 1...attempts {
                if attempt > 1 { try await Task.sleep(for: self.retryDelay) }
                do {
                    return try await self.downloadOnce(file, steps)
                } catch let error where Self.canRetry(error) {
                    lastError = error
                }
            }
            throw CameraError.incompleteDownload(name: file.saveName, cause: lastError)
        }
    }

    /// One page of a folder.
    func browse(_ folder: String, from start: Int, isPicked: Bool) async throws -> BrowsePage {
        let request = SoapCall.browse(folder, from: start, count: Self.pageSize)
            .request(to: address)
        let reply = try await turns.wait {
            try await self.fetchListing(request)
        }
        return try parseBrowsePage(
            reply, ListingContext(cameraHost: address.host(), isPicked: isPicked)
        )
    }

    /// Tries twice, because one lost reply would throw away the list so far.
    private func fetchListing(_ request: URLRequest) async throws -> String {
        do {
            return try await client.fetchText(request, subject: listingSubject)
        } catch CameraError.unreachable {
            try await Task.sleep(for: retryDelay)
        }
        return try await client.fetchText(request, subject: listingSubject)
    }

    private static func canRetry(_ error: any Error) -> Bool {
        !(error is CameraError) && !(error is CancellationError)
    }

    private func downloadOnce(_ file: PhotoFile, _ steps: DownloadSteps) async throws -> Int64 {
        let reader = PhotoReader(file, steps)
        try await client.send(URLRequest(url: file.url), to: reader)
        return reader.received
    }

    /// Nil if the camera has nothing readable there.
    private func fetchDescription(_ path: String) async throws -> XmlElement? {
        do {
            let text = try await client.fetchText(
                URLRequest(url: address.appending(path: path)), subject: path)
            return try parseXml(text, subject: path)
        } catch CameraError.refused, CameraError.badReply {
            return nil  // Not every model has every description.
        }
    }

    private func push(_ call: SoapCall) async throws -> Bool {
        do {
            _ = try await client.fetchText(call.request(to: address), subject: call.action)
            return true
        } catch CameraError.refused {
            return false
        }
    }
}
