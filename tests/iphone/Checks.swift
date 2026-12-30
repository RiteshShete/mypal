import XCTest

/// Uses myPal in a simulator as a person would, with the app closed whenever that is the hard case.
/// Every step leaves a picture, so a failed run shows where it stopped.
final class Checks: XCTestCase {
  let myPal = XCUIApplication(bundleIdentifier: "com.riteshshete.mypal")
  let phone = XCUIApplication(bundleIdentifier: "com.apple.springboard")
  let taskInWidget = "label BEGINSWITH 'Check ' AND elementType == \(XCUIElement.ElementType.button.rawValue)"
  var banner: XCUIElement { phone.descendants(matching: .any)["NotificationShortLookView"].firstMatch }

  override func setUp() {
    continueAfterFailure = false
    myPal.terminate() // the robot can't use a copy that it didn't open itself
  }

  /// A reminder comes while myPal is closed. Snooze brings it back, Complete finishes the task, and myPal knows when it opens.
  func test1ReminderButtonsWhileClosed() {
    remind()
    picture("1-reminder-planned")
    myPal.terminate()

    press("Snooze 1 min", picture: "2-reminder")
    press("Complete", picture: "3-reminder-after-snooze")
    XCTAssertNotEqual(myPal.state, .runningForeground, "a button must not open myPal")

    openChecks()
    find(myPal, "label MATCHES 'Check [0-9]+: done.*'")
    picture("4-task-done")
  }

  /// A link shared from Safari while myPal is closed is there when it opens.
  func test2ShareFromSafari() {
    let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
    safari.open(URL(string: "https://example.com")!)
    find(safari, "label CONTAINS 'Example Domain'", timeout: 60)
    sleep(3) // its bar is still sliding in, and a tap would miss
    picture("5-safari")
    let share = safari.buttons["Share"].firstMatch
    if !share.waitForExistence(timeout: 5) { find(safari, "label IN {'More', 'Page Menu', 'More Menu'}").tap() }
    find(safari, "label == 'Share'").tap()
    let target = find(safari, "label == 'myPal'", timeout: 30)
    picture("6-share-menu")
    target.tap()
    find(safari, "label == 'Saved to myPal'")
    picture("7-saved")

    openChecks()
    find(myPal, "label CONTAINS 'example.com'")
    picture("8-shared-item")
  }

  /// Ticking a task in the widget finishes it and stops its reminder, all with myPal closed.
  func test3TickInWidget() {
    addWidget()
    picture("9-widget-added")
    remind()
    myPal.terminate()
    XCUIDevice.shared.press(.home)
    let task = find(phone, taskInWidget)
    picture("10-widget-task")
    XCUIDevice.shared.appearance = .dark
    sleep(2)
    picture("10b-widget-dark")
    XCUIDevice.shared.appearance = .light
    task.tap()
    sleep(3)
    picture("11-widget-ticked")
    XCTAssertFalse(banner.waitForExistence(timeout: 75), "a finished task must not ring")

    openChecks()
    XCTAssertFalse(myPal.staticTexts.matching(NSPredicate(format: "label MATCHES 'Check [0-9]+: open.*'")).firstMatch.exists)
    picture("12-ticked-task-done")
  }

  /// A tinted Home Screen turns every colour of a widget white, which must not hide the tasks.
  func test4WidgetOnTintedHomeScreen() {
    remind()
    editHome("Customize")
    find(phone, "label == 'Tinted'").tap()
    XCUIDevice.shared.press(.home)
    find(phone, taskInWidget)
    sleep(3)
    picture("13-widget-tinted")
  }

  // MARK: - Steps

  private func openChecks() {
    myPal.open(URL(string: "mypal://checks")!)
    XCTAssert(myPal.buttons["Remind me in 1 minute"].waitForExistence(timeout: 60), myPal.debugDescription)
    sleep(2) // the saved taps are filed right after the first screen
  }

  /// The first time, iPhone asks whether myPal may send notifications.
  private func remind() {
    openChecks()
    myPal.buttons["Delete the check tasks"].tap() // those of the test before
    myPal.buttons["Remind me in 1 minute"].tap()
    let allow = phone.buttons["Allow"]
    if allow.waitForExistence(timeout: 5) { allow.tap() }
    find(myPal, "label BEGINSWITH 'Close myPal now'")
  }

  private func press(_ button: String, picture name: String) {
    XCTAssert(banner.waitForExistence(timeout: 100), "no reminder came")
    picture(name)
    banner.press(forDuration: 1.5)
    find(phone, "label == '\(button)'").tap()
    picture(name + "-pressed")
  }

  /// Holds an empty place on the Home Screen, then picks from its Edit menu.
  private func editHome(_ choice: String) {
    XCUIDevice.shared.press(.home)
    phone.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7)).press(forDuration: 2)
    find(phone, "label == 'Edit'").tap()
    find(phone, "label == '\(choice)'").tap()
  }

  private func addWidget() {
    editHome("Add Widget")
    let search = phone.searchFields.firstMatch
    XCTAssert(search.waitForExistence(timeout: 20), phone.debugDescription)
    search.tap()
    search.typeText("myPal")
    picture("9a-widget-search")
    find(phone, "label == 'myPal' AND elementType != \(XCUIElement.ElementType.icon.rawValue)").tap()
    find(phone, "label ENDSWITH 'Add Widget'").tap()
    sleep(10) // Home pressed too early throws the widget away
    XCUIDevice.shared.press(.home)
    sleep(3)
  }

  @discardableResult
  private func find(_ app: XCUIApplication, _ what: String, timeout: TimeInterval = 20) -> XCUIElement {
    let element = app.descendants(matching: .any).matching(NSPredicate(format: what)).firstMatch
    if !element.waitForExistence(timeout: timeout) {
      picture("failed")
      XCTFail("not found: \(what)\n\(app.debugDescription)")
    }
    return element
  }

  private func picture(_ name: String) {
    let folder = ProcessInfo.processInfo.environment["PICTURES"]!
    try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "\(folder)/\(name).png"))
  }
}
