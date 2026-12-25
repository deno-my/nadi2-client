// Contacts, which are only read:
//   access   asks macOS the first time
//   search   {query, limit}: people by name, by part of an address or by digits of a number

import Contacts
import Foundation

enum Contacts {
  static let store = CNContactStore()
  static let keys: [CNKeyDescriptor] =
    [CNContactFormatter.descriptorForRequiredKeys(for: .fullName)]
    + [CNContactOrganizationNameKey, CNContactEmailAddressesKey, CNContactPhoneNumbersKey].map { $0 as CNKeyDescriptor }

  static let commands: [String: Command] = [
    "access": { _ in
      switch CNContactStore.authorizationStatus(for: .contacts) {
      case .authorized: return true
      case .notDetermined:
        guard granted({ store.requestAccess(for: .contacts, completionHandler: $0) }) else { throw Failure.denied }
        return true
      default: throw Failure.denied
      }
    },
    "search": { input in
      guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { throw Failure.denied }
      let query = try input.need("query", String.self).trimmingCharacters(in: .whitespacesAndNewlines)
      let limit: Int = try input.need("limit")
      guard !query.isEmpty, limit > 0 else { throw Failure.failed }
      let wanted = CNContactFetchRequest(keysToFetch: keys)
      let fits = test(for: query)
      // Contacts knows itself how to find a name.
      if fits == nil { wanted.predicate = CNContact.predicateForContacts(matchingName: query) }
      var found: [Fields] = []
      try store.enumerateContacts(with: wanted) { contact, stop in
        if fits?(contact) ?? true { found.append(described(contact)) }
        if found.count == limit { stop.pointee = true }
      }
      return found
    },
  ]

  /// How a query that is an address or a number is looked for; nil for a name. Contacts itself finds only whole
  /// addresses and numbers.
  static func test(for query: String) -> ((CNContact) -> Bool)? {
    if query.contains("@") {
      return { $0.emailAddresses.contains { ($0.value as String).localizedCaseInsensitiveContains(query) } }
    }
    let wanted = digits(query)
    let writing = CharacterSet(charactersIn: " +-().").union(.decimalDigits)
    guard wanted.count >= 3, query.unicodeScalars.allSatisfy(writing.contains) else { return nil }
    return { $0.phoneNumbers.contains { digits($0.value.stringValue).contains(wanted) } }
  }

  /// Also those of other scripts, as 0 to 9.
  static func digits(_ text: String) -> String {
    text.unicodeScalars.filter { $0.properties.numericType == .decimal }
      .compactMap { $0.properties.numericValue.map { String(Int($0)) } }.joined()
  }

  static func described(_ contact: CNContact) -> Fields {
    func label(_ text: String) -> String { shortened(text, to: 512) }
    var item: Fields = [
      "name": label(CNContactFormatter.string(from: contact, style: .fullName) ?? ""),
      "emails": contact.emailAddresses.prefix(20).map { label($0.value as String) },
      "phones": contact.phoneNumbers.prefix(20).map { label($0.value.stringValue) },
    ]
    if !contact.organizationName.isEmpty { item["organization"] = label(contact.organizationName) }
    return item
  }
}
