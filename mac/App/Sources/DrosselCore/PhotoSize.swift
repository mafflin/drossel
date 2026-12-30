/// The smallest width of a photo in the grid. Kept for the next start.
public enum PhotoSize {
    public static let key = "photoSize"
    public static let usual = 150.0
    public static let range = 100.0...280.0
    /// For the menu bar. The slider has no steps.
    private static let step = 30.0

    public static func bigger(than size: Double) -> Double {
        min(size + step, range.upperBound)
    }

    public static func smaller(than size: Double) -> Double {
        max(size - step, range.lowerBound)
    }
}
