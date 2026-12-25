// What Calendar and Reminders share. macOS lets an app into each of the two by itself.

import EventKit
import Foundation

struct EventStore {
  let kind: EKEntityType
  let store = EKEventStore()

  private var isOpen: Bool {
    let status = EKEventStore.authorizationStatus(for: kind)
    if #available(macOS 14, *) { return status == .fullAccess }
    return status == .authorized
  }

  /// Asks the person the first time only.
  func access() throws -> Any {
    if isOpen { return true }
    guard EKEventStore.authorizationStatus(for: kind) == .notDetermined else { throw Failure.denied }
    let yes = granted { done in
      if #available(macOS 14, *) {
        if kind == .event {
          store.requestFullAccessToEvents(completion: done)
        } else {
          store.requestFullAccessToReminders(completion: done)
        }
      } else {
        store.requestAccess(to: kind, completion: done)
      }
    }
    guard yes else { throw Failure.denied }
    return true
  }

  /// Every calendar, or every list of reminders, with its id under `idKey`.
  func all(idKey: String) throws -> [Fields] {
    guard isOpen else { throw Failure.denied }
    return store.calendars(for: kind).map {
      [
        "accountId": $0.source.sourceIdentifier, idKey: $0.calendarIdentifier,
        "accountName": $0.source.title, "name": $0.title, "writable": $0.allowsContentModifications,
      ]
    }
  }

  /// The one the input's `target` names, which has to be in the account named too.
  func target(_ input: Fields, idKey: String, writes: Bool = false) throws -> EKCalendar {
    guard isOpen else { throw Failure.denied }
    let named: Fields = try input.need("target")
    let account: String = try named.need("accountId")
    guard let found = store.calendar(withIdentifier: try named.need(idKey)),
      found.source.sourceIdentifier == account,
      found.allowedEntityTypes.contains(kind == .event ? .event : .reminder),
      found.allowsContentModifications || !writes
    else { throw Failure.target }
    return found
  }
}

/// Dates as the server writes them: an instant with its offset, or a day alone.
enum Dates {
  static func instant(_ text: String) throws -> Date {
    let reader = ISO8601DateFormatter()
    if let date = reader.date(from: text) { return date }
    reader.formatOptions.insert(.withFractionalSeconds)
    guard let date = reader.date(from: text) else { throw Failure.date }
    return date
  }

  static func text(_ date: Date) -> String { ISO8601DateFormatter().string(from: date) }

  static func zone(_ name: String) throws -> TimeZone {
    guard let zone = TimeZone(identifier: name) else { throw Failure.date }
    return zone
  }

  static func gregorian(_ zone: TimeZone) -> Calendar {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = zone
    return calendar
  }

  static func day(_ date: Date, in zone: TimeZone) -> String {
    let parts = gregorian(zone).dateComponents([.year, .month, .day], from: date)
    return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
  }

  static func day(_ text: String, in zone: TimeZone) throws -> Date {
    let parts = text.split(separator: "-").compactMap { Int($0) }
    guard parts.count == 3,
      let date = gregorian(zone).date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2])),
      day(date, in: zone) == text
    else { throw Failure.date }
    return date
  }
}
