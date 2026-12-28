extension FakeCamera {
    /// As in the links of a listing, from large to small.
    private static let previewSizes = ["LRG", "SM", "TN"]

    /// Fills a folder with made-up entries, sending at most `cap` per reply.
    public func fillFolder(_ id: String, _ entries: [String], cap: Int = .max) {
        setFolder(id) { start, count in
            let page = entries.dropFirst(start).prefix(min(count, cap))
            let listing =
                #"<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" "#
                + #"xmlns:dc="http://purl.org/dc/elements/1.1/" "#
                + #"xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">"#
                + "\(page.joined())</DIDL-Lite>"
            let escaped = listing.replacing("&", with: "&amp;").replacing("<", with: "&lt;")
            return #"<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>"#
                + "<Result>\(escaped)</Result><NumberReturned>\(page.count)</NumberReturned>"
                + "<TotalMatches>\(entries.count)</TotalMatches></s:Body></s:Envelope>"
        }
    }

    /// An entry for `fillFolder`. Without `original`, it only has previews.
    public func photo(
        _ id: String,
        _ name: String,
        original: String? = #"protocolInfo="http-get:*:image/jpeg:*" size="1000""#,
        type: String = "imageItem.photo",
        host: String? = nil
    ) -> String {
        let host = host ?? mediaAddress
        let previews = Self.previewSizes.map { size in
            #"<res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_\#(size);DLNA.ORG_CI=1">"#
                + "\(host)/\(size)_\(name)</res>"
        }
        let originalLink = original.map { attributes in
            "<res \(attributes)>\(host)/ORG_\(name)</res>"
        }
        return #"<item id="\#(id)"><dc:title>\#(name)</dc:title>"#
            + "<upnp:class>object.item.\(type)</upnp:class><dc:date>2025-01-10T10:00:00</dc:date>"
            + "\(previews.joined())\(originalLink ?? "")</item>"
    }
}
