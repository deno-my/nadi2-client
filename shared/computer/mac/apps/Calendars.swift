// Calendar:
//   access         asks macOS the first time
//   calendars      every calendar
//   events         {target, from, to, limit}: what is in that calendar then, the first ones
//   create-event   {target, event}: the id of the new event

import EventKit
import Foundation

enum Calendars {
  static let events = EventStore(kind: .event)
  static let idKey = "calendarId"

  static let commands: [String: Command] = [
    "access": { _ in try events.access() },
    "calendars": { _ in try events.all(idKey: idKey) },
    "events": { input in
      let calendar = try events.target(input, idKey: idKey)
      let from = try Dates.instant(try input.need("from"))
      let to = try Dates.instant(try input.need("to"))
      let wanted = events.store.predicateForEvents(withStart: from, end: to, calendars: [calendar])
      return events.store.events(matching: wanted)
        .filter { $0.status != .canceled }
        .sorted { $0.startDate < $1.startDate }
        .prefix(try input.need("limit"))
        .map(described)
    },
    "create-event": { input in
      let calendar = try events.target(input, idKey: idKey, writes: true)
      let wanted: Fields = try input.need("event")
      let timing: Fields = try wanted.need("timing")
      let zone = try Dates.zone(try timing.need("timeZone"))
      let allDay: Bool = try timing.need("allDay")
      func moment(_ key: String) throws -> Date {
        let text: String = try timing.need(key)
        return allDay ? try Dates.day(text, in: zone) : try Dates.instant(text)
      }
      let event = EKEvent(eventStore: events.store)
      event.calendar = calendar
      event.title = try wanted.need("title")
      event.location = wanted["location"] as? String
      event.notes = wanted["notes"] as? String
      event.timeZone = zone
      event.isAllDay = allDay
      event.startDate = try moment("start")
      event.endDate = try moment("end")
      if let again = wanted["recurrence"] as? Fields { event.addRecurrenceRule(try rule(again)) }
      try events.store.save(event, span: .thisEvent, commit: true)
      return event.calendarItemIdentifier as Any
    },
  ]

  static func rule(_ again: Fields) throws -> EKRecurrenceRule {
    let every: [String: EKRecurrenceFrequency] = ["daily": .daily, "weekly": .weekly]
    guard let frequency = every[try again.need("frequency")] else { throw Failure.date }
    let times = (again["count"] as? Int).map { EKRecurrenceEnd(occurrenceCount: $0) }
    return EKRecurrenceRule(recurrenceWith: frequency, interval: try again.need("interval"), end: times)
  }

  static func described(_ event: EKEvent) -> Fields {
    let zone = event.timeZone ?? .current
    func text(_ date: Date) -> String { event.isAllDay ? Dates.day(date, in: zone) : Dates.text(date) }
    var item: Fields = [
      "id": event.calendarItemIdentifier, "title": event.title ?? "", "allDay": event.isAllDay,
      "start": text(event.startDate), "end": text(event.isAllDay ? dayAfter(event, zone) : event.endDate),
    ]
    item["timeZone"] = event.timeZone?.identifier
    if event.hasRecurrenceRules || event.isDetached {
      var series: Fields = [
        "seriesId": event.calendarItemExternalIdentifier ?? event.calendarItemIdentifier,
        "exception": event.isDetached,
      ]
      series["originalStart"] = event.occurrenceDate.map(text)
      item["recurrence"] = series
    }
    return item
  }

  /// The day after the last one of an all-day event. Some end at that midnight, others within their last day.
  static func dayAfter(_ event: EKEvent, _ zone: TimeZone) -> Date {
    let calendar = Dates.gregorian(zone)
    let end: Date = event.endDate
    let midnight = calendar.startOfDay(for: end)
    if end == midnight, midnight > calendar.startOfDay(for: event.startDate) { return end }
    return calendar.date(byAdding: .day, value: 1, to: midnight) ?? end
  }
}
