import Foundation

/// A value that several threads can use.
public final class Locked<Value>: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Value

    public init(_ value: Value) {
        self.value = value
    }

    public func use<Result>(_ step: (inout Value) throws -> Result) rethrows -> Result {
        try lock.withLock { try step(&value) }
    }
}
