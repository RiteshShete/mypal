import Foundation
import UserNotifications

/// A reminder as TypeScript planned it, with its final words. iPhone shows it by itself, so nothing can be decided when it is due.
struct Planned: Codable {
  struct Button: Codable { let id, title: String }
  let id, title, body, link: String
  let task: String?
  let buttons: [Button]
  let snoozeMinutes: Double
  var at: Double // milliseconds since 1970, as in TypeScript

  private static let file = "reminders.json"
  static var all: [Planned] { Shared.read(file) }

  /// iPhone knows buttons only as part of a named category, so reminders with the same buttons share one.
  /// The placeholder is all that a locked iPhone shows while it hides what a notification says. Whether it does is iPhone's own setting.
  private var category: UNNotificationCategory {
    UNNotificationCategory(identifier: buttons.map { $0.id + ":" + $0.title }.joined(separator: "|"),
                           actions: buttons.map { UNNotificationAction(identifier: $0.id, title: $0.title) }, intentIdentifiers: [],
                           hiddenPreviewsBodyPlaceholder: "Task reminder")
  }

  init?(_ notification: UNNotification) {
    guard let json = notification.request.content.userInfo["reminder"] as? String,
          let planned = try? JSONDecoder().decode(Planned.self, from: Data(json.utf8)) else { return nil }
    self = planned
  }

  func schedule() async throws {
    let content = UNMutableNotificationContent()
    content.title = title
    content.body = body
    content.sound = .default
    content.categoryIdentifier = category.identifier
    content.userInfo = ["reminder": String(decoding: try JSONEncoder().encode(self), as: UTF8.self)]
    let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, (at - Shared.ms()) / 1000), repeats: false)
    try await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
  }

  /// Replaces everything planned before. Runs after every change, so a finished or moved task doesn't ring.
  static func plan(_ list: [Planned]) async throws {
    try Shared.write(list, file)
    let center = UNUserNotificationCenter.current()
    guard await center.notificationSettings().authorizationStatus == .authorized else { return } // planned again once allowed
    // the old categories stay: a reminder still on the lock screen would lose its buttons with them
    center.setNotificationCategories(await center.notificationCategories().union(list.map(\.category)))
    let waiting = await center.pendingNotificationRequests().map(\.identifier)
    center.removePendingNotificationRequests(withIdentifiers: waiting.filter { id in !list.contains { $0.id == id } })
    for reminder in list { try await reminder.schedule() }
  }

  func snooze() async throws {
    var later = self
    later.at = Shared.ms() + snoozeMinutes * 60_000
    try Shared.leave(["type": "snooze", "id": id, "until": later.at])
    try Shared.write(Planned.all.filter { $0.id != id } + [later], Planned.file)
    try await later.schedule()
  }
}
