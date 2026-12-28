/// New cameras get them in this order. Don't rename them, because they're saved by name. Red and
/// green are left out, because they stand for problems and success.
public enum CameraColor: String, Codable, CaseIterable, Sendable {
    case grey
    case blue
    case orange
    case purple
    case teal
    case yellow

    /// A newer version of the app may have saved a color that this one doesn't know.
    public init(from decoder: any Decoder) throws {
        let name = try decoder.singleValueContainer().decode(String.self)
        self = CameraColor(rawValue: name) ?? .grey
    }

    /// The first color that the fewest cameras have.
    static func next(after cameras: [SavedCamera]) -> CameraColor {
        let counts = allCases.map { color in cameras.count { camera in camera.color == color } }
        let fewest = counts.min()
        let index = counts.firstIndex { count in count == fewest }
        return index.map { index in allCases[index] } ?? .grey
    }
}
