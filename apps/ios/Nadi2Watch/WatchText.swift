import Foundation
import SwiftUI

/// Renders the Markdown bots write with what a watch `Text` can show: inline styles, headings
/// as bold lines, bullets and code blocks.
enum WatchMarkdown {
    static func render(_ text: String) -> AttributedString {
        var result = AttributedString()
        var fence: String?
        var first = true
        for raw in text.split(separator: "\n", omittingEmptySubsequences: false) {
            var line = String(raw)
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if let open = fence, trimmed.hasPrefix(open) {
                fence = nil
                continue
            }
            if fence == nil, let open = ["```", "~~~"].first(where: trimmed.hasPrefix) {
                fence = open
                continue
            }
            // Table rows read as cells side by side; their divider lines add nothing.
            if fence == nil, trimmed.hasPrefix("|") {
                if trimmed.allSatisfy({ "|-: ".contains($0) }) { continue }
                line = trimmed.trimmingCharacters(in: CharacterSet(charactersIn: "| "))
                    .components(separatedBy: "|")
                    .map { $0.trimmingCharacters(in: .whitespaces) }
                    .joined(separator: "  ")
            }
            if !first { result += AttributedString("\n") }
            first = false
            if fence != nil {
                var code = AttributedString(line)
                code.font = Font.system(.footnote, design: .monospaced)
                result += code
                continue
            }
            var heading = false
            if let marker = line.range(of: #"^#{1,6}\s+"#, options: .regularExpression) {
                line.removeSubrange(marker)
                if let closing = line.range(of: #"\s+#+\s*$"#, options: .regularExpression) {
                    line.removeSubrange(closing)
                }
                heading = true
            } else if let marker = line.range(of: #"^\s*[-*+]\s+"#, options: .regularExpression) {
                let indent = line[marker].prefix { $0 == " " }
                line.replaceSubrange(marker, with: indent + "• ")
            }
            var part =
                (try? AttributedString(
                    markdown: line, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace)))
                ?? AttributedString(line)
            if heading { part.font = Font.headline }
            result += part
        }
        return result
    }
}

enum WatchDate {
    static func parse(_ value: String) -> Date? {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: value) { return date }
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: value)
    }

    static func label(_ date: Date) -> String {
        Calendar.current.isDateInToday(date)
            ? date.formatted(.dateTime.hour(.defaultDigits(amPM: .omitted)).minute())
            : Calendar.current.dateComponents([.day], from: date, to: .now).day.map { $0 < 7 } == true
                ? date.formatted(.dateTime.weekday(.abbreviated)) : date.formatted(.dateTime.month(.defaultDigits).day())
    }
}
