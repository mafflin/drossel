import Foundation

#if canImport(Glibc)
    import Glibc
    private let streamType = Int32(SOCK_STREAM.rawValue)
    private let sendFlags = Int32(MSG_NOSIGNAL)
#else
    import Darwin
    private let streamType = SOCK_STREAM
    private let sendFlags: Int32 = 0
#endif

private let loopback = in_addr(s_addr: UInt32(0x7F00_0001).bigEndian)

/// A connection to a client.
struct Connection {
    private static let bufferBytes = 64 * 1024

    let socket: Int32

    /// Nil once the client has closed the connection.
    func read() -> Data? {
        var buffer = [UInt8](repeating: 0, count: Self.bufferBytes)
        let count = recv(socket, &buffer, buffer.count, 0)
        return count > 0 ? Data(buffer.prefix(count)) : nil
    }

    /// Returns false if the client has closed the connection.
    @discardableResult
    func write(_ bytes: Data) -> Bool {
        var rest = [UInt8](bytes)[...]
        while !rest.isEmpty {
            let count = rest.withUnsafeBytes { memory in
                send(socket, memory.baseAddress, memory.count, sendFlags)
            }
            if count <= 0 { return false }
            rest = rest.dropFirst(count)
        }
        return true
    }

    func close() {
        _ = shutdown(socket, Int32(SHUT_RDWR))
        _ = closeSocket(socket)
    }
}

/// Accepts connections on a free port, only from this computer.
struct Listener {
    private static let backlog: Int32 = 16

    let socket: Int32
    let port: UInt16

    init() {
        let socket = makeSocket(AF_INET, streamType, 0)
        var address = sockaddr_in()
        address.sin_family = sa_family_t(AF_INET)
        address.sin_addr = loopback
        var length = socklen_t(MemoryLayout<sockaddr_in>.size)
        let result = withUnsafeMutablePointer(to: &address) { pointer in
            pointer.withMemoryRebound(to: sockaddr.self, capacity: 1) { generic in
                bind(socket, generic, length) | listen(socket, Self.backlog)
                    | getsockname(socket, generic, &length)
            }
        }
        precondition(result == 0, "Can't open a port for the fake camera")
        self.socket = socket
        port = UInt16(bigEndian: address.sin_port)
    }

    /// Nil if nobody has connected within the time.
    func accept(waitMilliseconds: Int32) -> Connection? {
        var request = pollfd(fd: socket, events: Int16(POLLIN), revents: 0)
        guard poll(&request, 1, waitMilliseconds) > 0 else { return nil }
        let client = acceptSocket(socket, nil, nil)
        guard client >= 0 else { return nil }
        #if canImport(Darwin)
            // Otherwise, writing to a closed connection ends the whole process.
            var isOn: Int32 = 1
            setsockopt(client, SOL_SOCKET, SO_NOSIGPIPE, &isOn, socklen_t(MemoryLayout<Int32>.size))
        #endif
        return Connection(socket: client)
    }

    func close() {
        _ = closeSocket(socket)
    }
}

// Inside the types above, these names would mean their own functions.
private let makeSocket = socket(_:_:_:)
private let acceptSocket = accept(_:_:_:)
private let closeSocket = close(_:)
