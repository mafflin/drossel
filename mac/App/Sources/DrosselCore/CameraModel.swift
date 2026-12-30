import Foundation

/// The names of the drawings in `Resources/cameras`.
public enum CameraShape: String, CaseIterable, Sendable {
    case generic
    case a5100
    case a6400
    case a6600
    case fullSize = "full-size"
    case fullSizeFirst = "full-size-first"
    case a7c
    case aMount = "a-mount"
    case pocket
    case travel
    case longZoom = "long-zoom"
    case rx1
    case rx0
    case zv1 = "zv-1"
    case zvE10 = "zv-e10"
}

/// `code` is the end of the Wi-Fi name, such as `DIRECT-xxE0:ILCE-5100`.
public struct CameraModel: Hashable, Sendable {
    private struct KnownShape {
        let codes: Regex<Substring>
        let shape: CameraShape

        init(_ codes: Regex<Substring>, _ shape: CameraShape) {
            self.codes = codes
            self.shape = shape
        }
    }

    /// The position is the version, so the first one is never used.
    private static let numerals = ["", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX"]

    /// What replaces the series in the name on the box. Other series are left out.
    private static let prefixes = ["ILCE": "a", "ILCA": "a", "ZV": "ZV-"]
    private static let brand = "Sony"
    private static let codeSeparator: Character = ":"

    public let code: String

    public init(wifiName: String) {
        let parts = wifiName.split(separator: Self.codeSeparator, maxSplits: 1)
        let codePart = parts.dropFirst().first ?? ""
        code = codePart.trimmingCharacters(in: .whitespaces).uppercased()
    }

    /// Unknown models get the generic shape. They may still work.
    public var shape: CameraShape {
        if code.wholeMatch(of: /ILC[EA]-.+/) != nil { return interchangeableLensShape }
        return fixedLensShape
    }

    private var interchangeableLensShape: CameraShape {
        let shapes = [
            KnownShape(/ILCE-5[01]00/, .a5100),
            KnownShape(/ILCE-6[0134]00A?/, .a6400),
            KnownShape(/ILCE-6[56]00/, .a6600),
            KnownShape(/ILCE-(?:7M[23]|7RM[234]A?|7SM2|9|9M2)/, .fullSize),
            KnownShape(/ILCE-7[RS]?/, .fullSizeFirst),
            KnownShape(/ILCE-7C/, .a7c),
            KnownShape(/ILCA-(?:77|99)M2/, .aMount),
        ]
        return shape(from: shapes)
    }

    private var fixedLensShape: CameraShape {
        let shapes = [
            KnownShape(/DSC-RX100M[2-7]A?/, .pocket),
            KnownShape(/DSC-(?:HX[569]0V?|HX80|HX9[59]|WX220|WX3[05]0|WX500)/, .travel),
            KnownShape(/DSC-(?:RX10(?:M[234])?|HX400V?)/, .longZoom),
            KnownShape(/DSC-RX1RM2/, .rx1),
            KnownShape(/DSC-RX0(?:M2)?/, .rx0),
            KnownShape(/ZV-1A?/, .zv1),
            KnownShape(/ZV-E10/, .zvE10),
        ]
        return shape(from: shapes)
    }

    private func shape(from shapes: [KnownShape]) -> CameraShape {
        shapes.first { known in code.wholeMatch(of: known.codes) != nil }?.shape ?? .generic
    }

    /// `ILCE-7RM3` is the "Sony a7R III". Nil if it isn't a Sony code.
    public var displayName: String? {
        let pattern = /(?<series>ILCE|ILCA|DSC|ZV)-(?<name>\w+?)(?:M(?<version>\d)(?<revision>A?))?/
        guard let match = code.wholeMatch(of: pattern) else { return nil }
        let prefix = Self.prefixes[String(match.series)] ?? ""
        let version = Self.numeral(match.version.flatMap { digit in Int(digit) })
        let suffix = version.map { numeral in " \(numeral)\(match.revision ?? "")" } ?? ""
        return "\(Self.brand) \(prefix)\(match.name)\(suffix)"
    }

    private static func numeral(_ version: Int?) -> String? {
        version.map { version in numerals[version] }
    }
}
