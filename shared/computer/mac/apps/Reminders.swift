// Reminders:
//   access              asks macOS the first time
//   lists               every list
//   reminders           {target, limit}: those of that list that are not done, the first ones
//   reminder            {target, id}: one of that list
//   create-reminder     {target, title, notes?, due?}: the id of the new one
//   complete-reminder   {target, id, title}: its id; only while it still has the title the person saw

import EventKit
import Foundation

enum Reminders {
  static let reminders = EventStore(kind: .reminder)
  static let idKey = "listId"

  static let commands: [String: Command] = [
    "access": { _ in try reminders.access() },
    "lists": { _ in try reminders.all(idKey: idKey) },
    "reminders": { input in
      let list = try reminders.target(input, idKey: idKey)
      let wanted = reminders.store.predicateForIncompleteReminders(withDueDateStarting: nil, ending: nil, calendars: [list])
      let read = DispatchSemaphore(value: 0)
      var found: [EKReminder]?
      reminders.store.fetchReminders(matching: wanted) {
        found = $0
        read.signal()
      }
      read.wait()
      guard let found else { throw Failure.target }
      return found.prefix(try input.need("limit")).map(described)
    },
    "reminder": { input in described(try one(input)) },
    "create-reminder": { input in
      let list = try reminders.target(input, idKey: idKey, writes: true)
      let reminder = EKReminder(eventStore: reminders.store)
      reminder.calendar = list
      reminder.title = try input.need("title")
      reminder.notes = input["notes"] as? String
      if let due = input["due"] as? Fields {
        reminder.dueDateComponents = try components(
          of: try Dates.instant(try due.need("at")), in: try Dates.zone(try due.need("timeZone")))
      }
      try reminders.store.save(reminder, commit: true)
      return reminder.calendarItemIdentifier as Any
    },
    "complete-reminder": { input in
      let reminder = try one(input, writes: true)
      guard reminder.title == (try input.need("title", String.self)) else { throw Failure.target }
      if !reminder.isCompleted {
        reminder.isCompleted = true
        try reminders.store.save(reminder, commit: true)
      }
      return reminder.calendarItemIdentifier as Any
    },
  ]

  /// By its id, so one far down a long list is found too.
  static func one(_ input: Fields, writes: Bool = false) throws -> EKReminder {
    let list = try reminders.target(input, idKey: idKey, writes: writes)
    guard let found = reminders.store.calendarItem(withIdentifier: try input.need("id")) as? EKReminder,
      found.calendar.calendarIdentifier == list.calendarIdentifier
    else { throw Failure.identifier }
    return found
  }

  /// The wall time of `date` in `zone`. When clocks go back an hour comes twice, and EventKit cannot say which
  /// is meant: then the offset of that moment is kept in place of the zone.
  static func components(of date: Date, in zone: TimeZone) throws -> DateComponents {
    let parts: Set<Calendar.Component> = [.year, .month, .day, .hour, .minute, .second]
    let whole = Date(timeIntervalSince1970: date.timeIntervalSince1970.rounded(.down))
    for each in [zone, TimeZone(secondsFromGMT: zone.secondsFromGMT(for: whole))].compactMap({ $0 }) {
      let calendar = Dates.gregorian(each)
      var made = calendar.dateComponents(parts, from: whole)
      made.timeZone = each
      if calendar.date(from: made) == whole { return made }
    }
    throw Failure.date
  }

  static func described(_ reminder: EKReminder) -> Fields {
    var item: Fields = ["id": reminder.calendarItemIdentifier, "title": reminder.title ?? ""]
    guard let due = reminder.dueDateComponents else { return item }
    let zone = due.timeZone ?? .current
    if let date = Dates.gregorian(zone).date(from: due) {
      item["due"] = due.hour == nil ? Dates.day(date, in: zone) : Dates.text(date)
      item["timeZone"] = due.timeZone?.identifier
    }
    return item
  }
}
