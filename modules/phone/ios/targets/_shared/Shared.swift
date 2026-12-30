import Foundation
import UserNotifications
import WidgetKit

/// What the app, its widgets and its share screen pass to each other. They are separate programs, and only TypeScript
/// opens the database, so a tap or a shared item waits here as one small file until myPal runs.
enum Shared {
  /// nil when the App Group is missing from the signing. The app still works by itself; widgets and sharing can't reach it.
  static let group = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: "group.com.riteshshete.mypal")
  static let folder = privateFolder("pal", in: group ?? .applicationSupportDirectory)

  /// Left out of iCloud backups, because myPal promises that nothing leaves the phone.
  static func privateFolder(_ name: String, in parent: URL) -> URL {
    var url = parent.appending(path: name)
    try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
    var values = URLResourceValues()
    values.isExcludedFromBackup = true
    try? url.setResourceValues(values)
    return url
  }

  static func ms(_ date: Date = .now) -> Double { (date.timeIntervalSince1970 * 1000).rounded() }

  /// One file per tap, so programs writing at the same moment never touch the same file. Names sort by time.
  static func leave(_ tap: [String: Any]) throws {
    let taps = folder.appending(path: "taps")
    try FileManager.default.createDirectory(at: taps, withIntermediateDirectories: true)
    let file = taps.appending(path: "\(Int(ms()))-\(UUID().uuidString).json")
    try JSONSerialization.data(withJSONObject: tap.merging(["at": ms()]) { $1 }).write(to: file, options: .atomic)
  }

  static func read<T: Decodable>(_ name: String) -> [T] {
    (try? JSONDecoder().decode([T].self, from: Data(contentsOf: folder.appending(path: name)))) ?? []
  }

  static func write(_ value: some Encodable, _ name: String) throws {
    try JSONEncoder().encode(value).write(to: folder.appending(path: name), options: .atomic)
  }

  /// Ticks a task or takes the tick back, from a notification or a widget. Shown at once; the database follows when myPal runs.
  static func setDone(_ task: String, _ done: Bool) async throws {
    try leave(["type": "done", "id": task, "done": done])
    let center = UNUserNotificationCenter.current(), reminder = "todo:" + task
    if done {
      center.removePendingNotificationRequests(withIdentifiers: [reminder])
      center.removeDeliveredNotifications(withIdentifiers: [reminder])
    } else if let planned = Planned.all.first(where: { $0.id == reminder && $0.at > ms() }) {
      try await planned.schedule()
    }
    try Moment.tick(task, done)
    WidgetCenter.shared.reloadAllTimelines()
  }
}
