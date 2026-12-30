import Foundation

/// What the Today widget shows from one moment (at) to the next (until). TypeScript works them out for the coming days,
/// so the widget is right at midnight without myPal running, and holds no rules of its own.
struct Moment: Codable {
  struct Row: Codable, Identifiable {
    let id, title, meta: String
    let late: Bool
    var tickedAt: Double?
    var tickedOn: String?
  }
  let at, until: Double
  let day, hello, date: String
  var tasks: [Row]
  let done, total: Int

  static let file = "today.json"
  static let tickStays: Double = 2 * 60_000 // a ticked task stays in place this long, so a wrong tap can be undone
  static var all: [Moment] { Shared.read(file) }
  /// nil after the last planned day.
  static func current(_ all: [Moment], _ now: Double = Shared.ms()) -> Moment? { all.first { $0.at <= now && now < $0.until } }

  func rows(at now: Double) -> [Row] { tasks.filter { $0.tickedAt.map { now - $0 < Moment.tickStays } ?? true } }
  var doneCount: Int { done + tasks.filter { $0.tickedOn == day }.count }
  var totalCount: Int { total - tasks.filter { $0.tickedOn != nil && $0.tickedOn != day }.count } // ticked on an earlier day: gone by now

  static func tick(_ task: String, _ done: Bool) throws {
    var moments = all
    let today = current(moments)?.day
    for i in moments.indices {
      for j in moments[i].tasks.indices where moments[i].tasks[j].id == task {
        moments[i].tasks[j].tickedAt = done ? Shared.ms() : nil
        moments[i].tasks[j].tickedOn = done ? today : nil
      }
    }
    try Shared.write(moments, file)
  }
}
