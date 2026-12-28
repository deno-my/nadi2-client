// The Mac's own apps, for the bots a person lets use this computer. One command a process:
//
//   nadi2-mac-apps <app> <command>
//
// The input is one JSON object on stdin. One line of JSON answers on stdout:
//   {"ok": <what was asked for>}
//   {"error": "<code>"}   denied, target, date, identifier, unsupported or failed
// Nothing else is written anywhere, so no text of the person's is in a log.

import Foundation

struct Failure: Error {
  let code: String

  /// macOS does not let the app in.
  static let denied = Failure(code: "denied")
  /// The calendar, list or chat named is not there, cannot be written to, or is not what was approved.
  static let target = Failure(code: "target")
  static let date = Failure(code: "date")
  static let identifier = Failure(code: "identifier")
  static let failed = Failure(code: "failed")
}

typealias Fields = [String: Any]
typealias Command = (Fields) throws -> Any

extension Fields {
  func need<Kind>(_ key: String, _: Kind.Type = Kind.self) throws -> Kind {
    guard let value = self[key] as? Kind else { throw Failure.failed }
    return value
  }
}

/// Asks macOS for something that answers on another thread, and waits for it. While the person has not
/// answered this waits too; the app ends the process when it takes too long.
func granted(_ ask: (@escaping (Bool, Error?) -> Void) -> Void) -> Bool {
  let answered = DispatchSemaphore(value: 0)
  var yes = false
  ask { allowed, _ in
    yes = allowed
    answered.signal()
  }
  answered.wait()
  return yes
}

/// At most `most` UTF-16 units, as the server counts, without half a character at the end.
func shortened(_ text: String, to most: Int) -> String {
  guard text.utf16.count > most else { return text }
  var units = 0
  let whole = text.prefix { character in
    units += character.utf16.count
    return units <= most
  }
  return String(whole)
}

func say(_ answer: Fields) -> Never {
  let line = (try? JSONSerialization.data(withJSONObject: answer)) ?? Data(#"{"error":"failed"}"#.utf8)
  FileHandle.standardOutput.write(line + Data([0x0A]))
  exit(0)
}

let apps: [String: [String: Command]] = [
  "calendar": Calendars.commands,
  "reminders": Reminders.commands,
  "contacts": Contacts.commands,
  "location": Whereabouts.commands,
  "messages": Messages.commands,
]

let words = CommandLine.arguments
guard words.count == 3, let command = apps[words[1]]?[words[2]] else { say(["error": "unsupported"]) }
let given = FileHandle.standardInput.readDataToEndOfFile()
guard let input = given.isEmpty ? [:] : (try? JSONSerialization.jsonObject(with: given)) as? Fields else {
  say(["error": "failed"])
}
do {
  say(["ok": try command(input)])
} catch let failure as Failure {
  say(["error": failure.code])
} catch {
  say(["error": "failed"])
}
