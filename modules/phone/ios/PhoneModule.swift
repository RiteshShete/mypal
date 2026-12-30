import ExpoModulesCore
import UserNotifications
import WidgetKit

/// What TypeScript can ask of the phone. The Kotlin module has the same functions.
public final class PhoneModule: Module {
  public func definition() -> ModuleDefinition {
    Name("PalPhone")
    Events("tap")

    Constant("databaseFolder") { () -> String in Shared.privateFolder("databases", in: .applicationSupportDirectory).path }
    Constant("sharedFolder") { () -> String in Shared.folder.absoluteString }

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
/// it starts without a window, and React Native doesn't start at all, so the press has to be dealt with here.
public final class PhoneAppDelegate: ExpoAppDelegateSubscriber {
  public func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
    UNUserNotificationCenter.current().delegate = Notifications.shared
    return true
  }
}
