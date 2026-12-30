import UserNotifications

final class Notifications: NSObject, UNUserNotificationCenterDelegate {
  static let shared = Notifications()
  var onTap: (() -> Void)?

  func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification, withCompletionHandler show: @escaping (UNNotificationPresentationOptions) -> Void) {
    show([.banner, .list, .sound])
  }

  func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse, withCompletionHandler finished: @escaping () -> Void) {
    Task { @MainActor in // iPhone crashes the app if "finished" is called on another thread
      do {
        try await handle(response)
        onTap?()
      } catch {
        NSLog("[myPal] A notification button failed: %@", error.localizedDescription)
      }
      finished() // from here on iPhone may stop the app, so everything is written by now
    }
  }

  private func handle(_ response: UNNotificationResponse) async throws {
    guard let reminder = Planned(response.notification) else { return }
    switch response.actionIdentifier {
    case "done": if let task = reminder.task { try await Shared.setDone(task, true) }
    case "snooze": try await reminder.snooze()
    case UNNotificationDefaultActionIdentifier: try Shared.leave(["type": "open", "link": reminder.link])
    default: break
    }
  }
}
