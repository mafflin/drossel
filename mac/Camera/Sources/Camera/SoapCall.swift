import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// A command for one of the camera's services.
struct SoapCall {
    struct Service {
        let path: String
        let name: String

        static let content = Service(
            path: "upnp/control/ContentDirectory",
            name: "urn:schemas-upnp-org:service:ContentDirectory:1"
        )
        static let push = Service(
            path: "upnp/control/XPushList",
            name: "urn:schemas-sony-com:service:XPushList:1"
        )
    }

    /// Shows "Transferring" on the camera.
    static let startTransfer = SoapCall(service: .push, action: "X_TransferStart", arguments: "")
    /// Without an error.
    static let finishTransfer = SoapCall(
        service: .push, action: "X_TransferEnd", arguments: "<ErrCode>0</ErrCode>")

    private static let contentType = "text/xml; charset=utf-8"
    private static let xmlStart = #"<?xml version="1.0" encoding="utf-8"?>"#
    private static let envelopeStart =
        #"<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" "#
        + #"s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>"#
    private static let envelopeEnd = "</s:Body></s:Envelope>"

    let service: Service
    let action: String
    /// As XML.
    let arguments: String

    /// Asks for a part of what's in a folder.
    static func browse(_ folder: String, from start: Int, count: Int) -> SoapCall {
        let arguments =
            "<ObjectID>\(escapeXml(folder))</ObjectID>"
            + "<BrowseFlag>BrowseDirectChildren</BrowseFlag>"
            + "<Filter>*</Filter><StartingIndex>\(start)</StartingIndex>"
            + "<RequestedCount>\(count)</RequestedCount><SortCriteria></SortCriteria>"
        return SoapCall(service: .content, action: "Browse", arguments: arguments)
    }

    func request(to address: URL) -> URLRequest {
        let call = #"<u:\#(action) xmlns:u="\#(service.name)">\#(arguments)</u:\#(action)>"#
        let body = Self.xmlStart + Self.envelopeStart + call + Self.envelopeEnd
        let quotedAction = "\"\(service.name)#\(action)\""

        var request = URLRequest(url: address.appending(path: service.path))
        request.httpMethod = postMethod
        request.httpBody = Data(body.utf8)
        request.setValue(Self.contentType, forHTTPHeaderField: HttpHeader.contentType)
        request.setValue(quotedAction, forHTTPHeaderField: HttpHeader.soapAction)
        return request
    }
}

private func escapeXml(_ text: String) -> String {
    text.replacing("&", with: "&amp;").replacing("<", with: "&lt;").replacing(">", with: "&gt;")
}
