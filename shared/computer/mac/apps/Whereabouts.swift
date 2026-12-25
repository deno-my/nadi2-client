// Where the Mac is. Nothing of it is kept.
//   access    asks macOS the first time
//   current   where it is now: {latitude, longitude, accuracyMeters?, capturedAt}

import CoreLocation
import Foundation

final class Whereabouts: NSObject, CLLocationManagerDelegate {
  static let commands: [String: Command] = [
    "access": { _ in try Whereabouts().access() },
    "current": { _ in try Whereabouts().current() },
  ]

  private let manager = CLLocationManager()
  private var place: CLLocation?
  private var failed = false

  override init() {
    super.init()
    manager.delegate = self
    manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
  }

  func locationManager(_: CLLocationManager, didUpdateLocations places: [CLLocation]) {
    // An older place is one the person may have left. A negative accuracy is no place at all.
    place = places.last { $0.horizontalAccuracy >= 0 && abs($0.timestamp.timeIntervalSinceNow) <= 30 } ?? place
  }

  func locationManager(_: CLLocationManager, didFailWithError error: Error) {
    // macOS goes on looking when it does not know yet.
    if (error as? CLError)?.code != .locationUnknown { failed = true }
  }

  private var isOpen: Bool { CLLocationManager.locationServicesEnabled() && manager.authorizationStatus == .authorizedAlways }

  /// Answers come over the run loop of this thread.
  private func wait(_ seconds: TimeInterval, until done: () -> Bool) {
    let end = Date(timeIntervalSinceNow: seconds)
    while !done(), Date() < end { RunLoop.current.run(mode: .default, before: Date(timeIntervalSinceNow: 0.1)) }
  }

  private func access() throws -> Any {
    if isOpen { return true }
    guard CLLocationManager.locationServicesEnabled(), manager.authorizationStatus == .notDetermined else { throw Failure.denied }
    manager.requestWhenInUseAuthorization()
    wait(85) { manager.authorizationStatus != .notDetermined }
    // Not answered is not a no: the next request asks again.
    if manager.authorizationStatus == .notDetermined { throw Failure.failed }
    guard isOpen else { throw Failure.denied }
    return true
  }

  private func current() throws -> Any {
    guard isOpen else { throw Failure.denied }
    manager.startUpdatingLocation()
    wait(20) { place != nil || failed }
    manager.stopUpdatingLocation()
    guard let place else { throw isOpen ? Failure.failed : Failure.denied }
    var fix: Fields = [
      "latitude": place.coordinate.latitude, "longitude": place.coordinate.longitude,
      "capturedAt": Dates.text(place.timestamp),
    ]
    if place.horizontalAccuracy > 0 { fix["accuracyMeters"] = place.horizontalAccuracy }
    return fix
  }
}
