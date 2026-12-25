// The person's own Messages:
//   access   whether the app may read them, which needs Full Disk Access
//   chat     {chat}: its name and the people in it
//   recent   {chat?, people?, limit}: the newest ones, of one chat with the people approved, or of all
//   send     {chat, text, recipient}: to the one person of that chat
//
// Messages keeps them in a database, which is opened to read only. A text is sent by a fixed script that gets
// it as a value, so nothing a bot writes is ever run.

import Carbon
import Foundation
import SQLite3

enum Messages {
  static let mostText = 4_000

  static let commands: [String: Command] = [
    "access": { _ in
      _ = try MessagesStore()
      return true
    },
    "chat": { input in try MessagesStore().chat(try input.need("chat")) },
    "recent": { input in
      let store = try MessagesStore()
      let limit: Int = try input.need("limit")
      guard let chat = input["chat"] as? String else { return try store.recent(limit: limit) }
      return try store.recent(in: chat, with: try input.need("people"), limit: limit)
    },
    "send": { input in
      try send(try input.need("text"), chat: try input.need("chat"), to: try input.need("recipient"))
      return true
    },
  ]

  /// Someone can be added to a chat between the approval and the sending. So the text goes to the person, not
  /// to the chat, and only while they are the only one in it.
  static let script = """
    on deliver(chatId, words, person)
      tell application "Messages"
        set everyone to participants of chat id chatId
        if (count of everyone) is not 1 then error number -1728
        set one to id of item 1 of everyone
        considering case
          if handle of participant id one is not person then error number -1728
        end considering
        send words to participant id one
      end tell
    end deliver
    """

  static func send(_ text: String, chat: String, to person: String) throws {
    guard !text.isEmpty, text.utf16.count <= mostText, !person.isEmpty,
      try MessagesStore().people(of: chat) == [person]
    else { throw Failure.target }
    #if DEMO
      return
    #else
      guard let script = NSAppleScript(source: script) else { throw Failure.failed }
      let values = NSAppleEventDescriptor.list()
      for (index, value) in [chat, text, person].enumerated() {
        values.insert(NSAppleEventDescriptor(string: value), at: index + 1)
      }
      let call = NSAppleEventDescriptor.appleEvent(
        withEventClass: AEEventClass(kASAppleScriptSuite), eventID: AEEventID(kASSubroutineEvent),
        targetDescriptor: .currentProcess(), returnID: AEReturnID(kAutoGenerateReturnID),
        transactionID: AETransactionID(kAnyTransactionID))
      call.setParam(NSAppleEventDescriptor(string: "deliver"), forKeyword: AEKeyword(keyASSubroutineName))
      call.setParam(values, forKeyword: keyDirectObject)
      var problem: NSDictionary?
      script.executeAppleEvent(call, error: &problem)
      guard let problem else { return }
      switch problem[NSAppleScript.errorNumber] as? Int {
      case -1743: throw Failure.denied
      case -1728: throw Failure.target
      default: throw Failure.failed
      }
    #endif
  }
}

final class MessagesStore {
  private var database: OpaquePointer?

  init() throws {
    var path = NSHomeDirectory() + "/Library/Messages/chat.db"
    #if DEMO
      // Only a build for the tests reads another one, and it reads no other.
      path = ProcessInfo.processInfo.environment["NADI2_DEMO_MESSAGES"] ?? "/none"
    #endif
    guard sqlite3_open_v2(path, &database, SQLITE_OPEN_READONLY, nil) == SQLITE_OK,
      sqlite3_exec(database, "SELECT 1 FROM message LIMIT 1", nil, nil, nil) == SQLITE_OK
    else { throw Failure.denied }
  }

  deinit { sqlite3_close(database) }

  func people(of chat: String) throws -> [String] {
    try rows(
      """
      SELECT DISTINCT handle.id FROM chat
      JOIN chat_handle_join ON chat_handle_join.chat_id = chat.ROWID
      JOIN handle ON handle.ROWID = chat_handle_join.handle_id
      WHERE chat.guid = ?1 ORDER BY handle.id
      """, chat
    ) { $0.text(0) }
  }

  func chat(_ id: String) throws -> Fields {
    let names = try rows("SELECT display_name, chat_identifier FROM chat WHERE guid = ?1", id) { $0.name(0) }
    guard let name = names.first else { throw Failure.target }
    return ["id": id, "name": name, "people": try people(of: id)]
  }

  /// The people and the texts are read as they stood at one moment, so nobody joins in between.
  func recent(in chat: String? = nil, with approved: [String] = [], limit: Int) throws -> [Fields] {
    guard sqlite3_exec(database, "BEGIN", nil, nil, nil) == SQLITE_OK else { throw Failure.failed }
    if let chat, try people(of: chat) != approved { throw Failure.target }
    return try rows(
      """
      SELECT message.guid, chat.guid, chat.display_name, chat.chat_identifier, message.text, message.attributedBody,
        message.is_from_me, handle.id, message.service, message.date
      FROM message
      JOIN chat_message_join ON chat_message_join.message_id = message.ROWID
      JOIN chat ON chat.ROWID = chat_message_join.chat_id
      LEFT JOIN handle ON handle.ROWID = message.handle_id
      WHERE message.item_type = 0 AND message.associated_message_type = 0
        AND (?1 IS NULL OR (chat.guid = ?1 AND (message.is_from_me = 1 OR message.handle_id IN
          (SELECT handle_id FROM chat_handle_join WHERE chat_id = chat.ROWID))))
      ORDER BY message.date DESC LIMIT 500
      """, chat, limit: limit
    ) { row in
      guard let id = row.text(0), let room = row.text(1),
        let text = Self.readable(row.text(4)) ?? Self.readable(row.data(5).flatMap(Self.plainText))
      else { return nil }
      var message: Fields = [
        "id": id, "chat": ["id": room, "name": row.name(2)], "from": row.number(6) == 1 ? "me" : row.text(7) ?? "",
        "text": shortened(text, to: Messages.mostText), "truncated": text.utf16.count > Messages.mostText,
        "service": row.text(8) ?? "",
      ]
      // Counted from 2001, in nanoseconds; in seconds by old systems.
      let since = Double(row.number(9))
      if since > 0 { message["sentAt"] = Dates.text(Date(timeIntervalSinceReferenceDate: since > 1e12 ? since / 1e9 : since)) }
      return message
    }
  }

  /// Nil for a text with nothing to read, as that of a picture is.
  private static func readable(_ text: String?) -> String? {
    let nothing = CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: "\u{fffc}"))
    return text.flatMap { $0.trimmingCharacters(in: nothing).isEmpty ? nil : $0 }
  }

  /// Newer systems keep a text only as an archive with its looks. Its first string is the plain text: after
  /// the name of the class comes a "+", the length and then the letters. Nothing of the archive is opened.
  static func plainText(_ archive: Data) -> String? {
    guard let name = archive.range(of: Data("NSString".utf8)),
      let plus = archive[name.upperBound...].prefix(8).firstIndex(of: 0x2B)
    else { return nil }
    var rest = archive[(plus + 1)...]
    guard let first = rest.popFirst() else { return nil }
    let sizes: [UInt8: Int] = [0x81: 2, 0x82: 4]
    var length = Int(first)
    if let size = sizes[first] {
      guard rest.count >= size else { return nil }
      length = rest.prefix(size).reversed().reduce(0) { $0 << 8 | Int($1) }
      rest = rest.dropFirst(size)
    } else if first >= 0x80 {
      return nil
    }
    guard rest.count >= length else { return nil }
    return String(data: rest.prefix(length), encoding: .utf8)
  }

  private struct Row {
    let statement: OpaquePointer?

    func text(_ column: Int32) -> String? { sqlite3_column_text(statement, column).map { String(cString: $0) } }
    func number(_ column: Int32) -> Int64 { sqlite3_column_int64(statement, column) }
    func data(_ column: Int32) -> Data? {
      sqlite3_column_blob(statement, column).map { Data(bytes: $0, count: Int(sqlite3_column_bytes(statement, column))) }
    }

    /// A chat's own name, or else the number or address in the column after it.
    func name(_ column: Int32) -> String {
      if let own = text(column), !own.isEmpty { return own }
      return text(column + 1) ?? ""
    }
  }

  private func rows<Item>(_ query: String, _ value: String?, limit: Int = .max, _ read: (Row) -> Item?) throws -> [Item] {
    var statement: OpaquePointer?
    guard sqlite3_prepare_v2(database, query, -1, &statement, nil) == SQLITE_OK else { throw Failure.failed }
    defer { sqlite3_finalize(statement) }
    if let value {
      // SQLite makes a copy of its own.
      sqlite3_bind_text(statement, 1, value, -1, unsafeBitCast(-1, to: sqlite3_destructor_type.self))
    }
    var found: [Item] = []
    while found.count < limit {
      let step = sqlite3_step(statement)
      if step == SQLITE_DONE { break }
      guard step == SQLITE_ROW else { throw Failure.failed }
      if let item = read(Row(statement: statement)) { found.append(item) }
    }
    return found
  }
}
