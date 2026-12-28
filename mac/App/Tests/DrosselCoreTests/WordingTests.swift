import Foundation
import Testing

@testable import DrosselCore

private let groups: [any TextKey.Type] = [
    CommonText.self, CamerasText.self, CameraColor.self, WifiFormText.self, ConnectionText.self,
    ProblemText.self, PhotosText.self, SavingText.self, QuestionText.self, RemoteText.self,
    MessageText.self, SettingText.self, ShootingRow.Kind.self, HelpText.self, MenuText.self,
]

/// These would otherwise only show up on the screen.
struct WordingTests {
    @Test func `each key has a text, and each text has a key`() {
        let keys = Dictionary(
            uniqueKeysWithValues: groups.map { group in (group.group, names(in: group)) })
        let texts = Wording.current.groups.mapValues { texts in Set(texts.keys) }
        #expect(keys == texts)
    }

    @Test func `each key is used`() throws {
        let code = try sourceCode()
        for group in groups {
            let unused = names(in: group).filter { name in !code.contains(".\(name)") }
            #expect(unused.isEmpty, "\(group.group)")
        }
    }

    @Test func `the code fills in each placeholder`() throws {
        let code = try sourceCode()
        for (key, entry) in Wording.current.groups.values.joined() {
            let expected = placeholders(in: entry.text(count: nil))
            for call in calls(of: key, in: code) { #expect(call == expected, "\(key)") }
        }
    }

    @Test func `counts one thing differently`() {
        #expect(PhotosText.count.text(count: 1) == "1 photo")
        #expect(PhotosText.count.text(count: 2) == "2 photos")
    }

    @Test func `a name that looks like a placeholder stays as it is`() {
        let text = CamerasText.connectTo.text([.name: "{time}", .time: "now"])
        #expect(text == "Connect to {time}")
    }

    private func names(in group: any TextKey.Type) -> Set<String> {
        func names<Key: TextKey>(_: Key.Type) -> Set<String> {
            Set(Key.allCases.map(\.rawValue))
        }
        return names(group)
    }

    private func placeholders(in text: String) -> Set<String> {
        Set(text.matches(of: /\{(\w+)\}/).map { match in String(match.output.1) })
    }

    /// The names of the values that each `key.text` gets, such as `count` and `saved`.
    private func calls(of key: String, in code: String) -> [Set<String>] {
        code.components(separatedBy: ".\(key).text").dropFirst().map { rest in
            let values = firstParentheses(in: rest)
            let names = Placeholder.allCases.map(\.rawValue).filter { name in
                values.contains(".\(name): ") || values.hasPrefix("(\(name): ")
            }
            return Set(names)
        }
    }

    /// With everything inside. Empty if the code doesn't start with one.
    private func firstParentheses(in code: String) -> String {
        guard code.hasPrefix("(") else { return "" }
        var depth = 0
        let end = code.firstIndex { character in
            if character == "(" { depth += 1 }
            if character == ")" { depth -= 1 }
            return depth == 0
        }
        return String(code[..<(end ?? code.endIndex)])
    }

    /// Without the lists of keys.
    private func sourceCode() throws -> String {
        let sources = URL(filePath: "../../Sources", relativeTo: URL(filePath: #filePath))
        let files = try #require(
            FileManager.default.enumerator(at: sources, includingPropertiesForKeys: nil))
        return try files.compactMap { file in file as? URL }
            .filter { file in file.pathExtension == "swift" && !file.path.contains("/Wording/") }
            .map { file in try String(contentsOf: file, encoding: .utf8) }
            .joined(separator: "\n")
    }
}
