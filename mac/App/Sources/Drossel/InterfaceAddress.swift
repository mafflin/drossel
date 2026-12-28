import Darwin

/// Nil if the interface, such as `en0`, has no IPv4 address.
func ipv4Address(ofInterface name: String) -> String? {
    var list: UnsafeMutablePointer<ifaddrs>?
    guard getifaddrs(&list) == 0, let first = list else { return nil }
    defer { freeifaddrs(first) }

    for entry in sequence(first: first, next: { entry in entry.pointee.ifa_next }) {
        guard String(cString: entry.pointee.ifa_name) == name else { continue }
        if let address = entry.pointee.ifa_addr, let text = ipv4Text(address) { return text }
    }
    return nil
}

/// Nil for other kinds of addresses.
private func ipv4Text(_ address: UnsafeMutablePointer<sockaddr>) -> String? {
    guard address.pointee.sa_family == sa_family_t(AF_INET) else { return nil }
    var buffer = [CChar](repeating: 0, count: Int(NI_MAXHOST))
    let result = getnameinfo(
        address, socklen_t(MemoryLayout<sockaddr_in>.size),
        &buffer, socklen_t(buffer.count),
        nil, 0,
        NI_NUMERICHOST
    )
    guard result == 0 else { return nil }
    let text = buffer.prefix { character in character != 0 }
    return String(decoding: text.map(UInt8.init(bitPattern:)), as: UTF8.self)
}
