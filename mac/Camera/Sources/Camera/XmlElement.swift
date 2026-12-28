import Foundation

#if canImport(FoundationXML)
    import FoundationXML  // Only for running the tests on Linux.
#endif

/// Names are without their namespace prefix.
final class XmlElement {
    let name: String
    private let attributes: [String: String]
    fileprivate(set) var children: [XmlElement] = []
    /// Includes the text of all elements inside.
    fileprivate var rawText = ""

    fileprivate init(name: String, attributes: [String: String]) {
        self.name = name
        self.attributes = attributes
    }

    var text: String { rawText.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// Nil if it's missing or empty.
    func attribute(_ name: String) -> String? {
        attributes[name].flatMap { value in value.isEmpty ? nil : value }
    }

    /// All elements with this name inside this one, at any depth.
    func all(_ name: String) -> [XmlElement] {
        children.flatMap { child in
            (child.name == name ? [child] : []) + child.all(name)
        }
    }

    /// The text of the first element with this name. Nil if it's missing or empty.
    func text(of name: String) -> String? {
        all(name).first.flatMap { element in element.text.isEmpty ? nil : element.text }
    }
}

/// Never accepted, which rules out entity attacks.
private let documentType = "<!DOCTYPE"

/// `subject` names the document in the error.
func parseXml(_ text: String, subject: String) throws -> XmlElement {
    if text.range(of: documentType, options: .caseInsensitive) != nil {
        throw CameraError.badReply(subject: "\(subject) has a DOCTYPE")
    }
    let builder = XmlTreeBuilder()
    let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
    let parser = XMLParser(data: Data(trimmed.utf8))
    parser.shouldProcessNamespaces = true
    parser.delegate = builder
    guard parser.parse(), let root = builder.root else {
        throw CameraError.badReply(subject: subject)
    }
    return root
}

private final class XmlTreeBuilder: NSObject, XMLParserDelegate {
    private(set) var root: XmlElement?
    /// From the root to the innermost one.
    private var open: [XmlElement] = []

    func parser(
        _ parser: XMLParser, didStartElement name: String, namespaceURI: String?,
        qualifiedName: String?, attributes: [String: String]
    ) {
        let element = XmlElement(name: name, attributes: attributes)
        if let parent = open.last { parent.children.append(element) } else { root = element }
        open.append(element)
    }

    func parser(_ parser: XMLParser, foundCharacters text: String) {
        for element in open { element.rawText += text }
    }

    func parser(_ parser: XMLParser, foundCDATA block: Data) {
        for element in open { element.rawText += String(decoding: block, as: UTF8.self) }
    }

    func parser(
        _ parser: XMLParser, didEndElement name: String, namespaceURI: String?,
        qualifiedName: String?
    ) {
        open.removeLast()
    }
}
