/// What a camera says about itself when connecting.
public struct CameraIdentity: Hashable, Sendable {
    /// For example `ILCE-5100`. Nil if the camera doesn't say.
    public let model: String?

    public init(model: String?) {
        self.model = model
    }
}
