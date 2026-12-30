import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// Finds a camera's remote control at one of the descriptions.
struct RemoteFinder {
    struct FoundRemote {
        /// Takes the requests.
        let address: URL
        let model: String?
    }

    /// The service for shooting, below the address in the description.
    private static let servicePath = "camera"

    let descriptions: [URL]
    let client: HttpClient

    /// Throws `CameraError.notInRemoteMode` if the camera is in another mode.
    func find() async throws -> FoundRemote {
        var errors: [CameraError] = []
        for address in descriptions {
            do {
                if let found = try await findRemote(at: address) { return found }
            } catch let error as CameraError {
                errors.append(error)
            }
        }
        // After a timeout, the remote control may be open, but slow.
        let hasTimedOut = errors.contains(where: \.isTimeout)
        let hasAnswered = errors.count < descriptions.count
        if let error = errors.last, hasTimedOut || !hasAnswered { throw error }
        throw CameraError.notInRemoteMode
    }

    /// Nil if the camera has nothing there, or nothing about the remote control.
    private func findRemote(at address: URL) async throws -> FoundRemote? {
        guard let description = try await fetchDescription(address),
            let link = description.text(of: remoteAddressField),
            let url = cameraUrl(link, hosts: descriptions.map { other in other.host() })
        else { return nil }
        return FoundRemote(
            address: url.appending(path: Self.servicePath), model: findModel(description))
    }

    /// Nil if the camera has nothing readable there.
    private func fetchDescription(_ address: URL) async throws -> XmlElement? {
        do {
            let text = try await fetchText(address)
            return try parseXml(text, subject: address.lastPathComponent)
        } catch CameraError.refused, CameraError.badReply {
            return nil
        }
    }

    private func fetchText(_ address: URL) async throws -> String {
        let request = RemoteCalls.request(address)
        let subject = address.lastPathComponent
        do {
            return try await client.fetchText(request, subject: subject)
        } catch let error as CameraError where error.isTimeout {
            return try await client.fetchText(request, subject: subject)  // A request can get lost.
        }
    }
}

/// Nil for a link to anywhere but the camera, which must never be followed.
func cameraUrl(_ link: String, hosts: [String?]) -> URL? {
    guard let url = URL(string: link), url.scheme == CameraAddress.scheme, let host = url.host()
    else { return nil }
    return hosts.contains(host) ? url : nil
}

extension CameraError {
    fileprivate var isTimeout: Bool {
        guard case .unreachable(let cause) = self else { return false }
        return (cause as? URLError)?.code == .timedOut
    }
}
