import ExpoModulesCore
import UserNotifications
import WidgetKit
import os

/// The last link that opened myPal. iPhone hands a link over only once, and React Native misses one that comes while it is still starting.
/// That is common: a reminder's button starts myPal in the background, where iPhone pauses it until the next tap.
private let lastLink = OSAllocatedUnfairLock<String?>(initialState: nil)

/// What TypeScript can ask of the phone. The Kotlin module has the same functions.
public final class PhoneModule: Module {
  public func definition() -> ModuleDefinition {
    Name("PalPhone")
    Events("tap")

    Constant("databaseFolder") { () -> String in Shared.privateFolder("databases", in: .applicationSupportDirectory).path }
    Constant("sharedFolder") { () -> String in Shared.folder.absoluteString }

    Function("link") { () -> String? in lastLink.withLock { $0 } }

    OnCreate { Notifications.shared.onTap = { [weak self] in self?.sendEvent("tap") } }

    AsyncFunction("askPermission") { () async throws -> Bool in
      try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
    }
    AsyncFunction("plan") { (json: String) async throws in
      try await Planned.plan(JSONDecoder().decode([Planned].self, from: Data(json.utf8)))
    }
    AsyncFunction("showToday") { (json: String) throws in
      try Shared.write(JSONDecoder().decode([Moment].self, from: Data(json.utf8)), Moment.file)
      WidgetCenter.shared.reloadAllTimelines()
    }
  }
}

/// iPhone reports a pressed button only to the delegate that is set by the time the app has started. When the app was closed,
/// it starts in the background and is paused again before React Native is ready, so the press has to be dealt with here.
public final class PhoneAppDelegate: ExpoAppDelegateSubscriber {
  public func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
    UNUserNotificationCenter.current().delegate = Notifications.shared
    return true
  }

  public func application(_ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
    lastLink.withLock { $0 = url.absoluteString }
    return false // while React Native is running, it gets the link by itself
  }
}
