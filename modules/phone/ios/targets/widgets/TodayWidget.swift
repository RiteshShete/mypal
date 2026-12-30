import AppIntents
import SwiftUI
import WidgetKit

@main
struct PalWidgets: WidgetBundle {
  var body: some Widget {
    TodayWidget()
    LockScreenWidget()
  }
}

// shortcut: only the medium size on the Home Screen, the others and the three other widgets come with step 9 of the build plan
struct TodayWidget: Widget {
  var body: some WidgetConfiguration {
    StaticConfiguration(kind: "Today", provider: TodayProvider()) { TodayView(entry: $0) }
      .configurationDisplayName("Today")
      .description("Your top tasks and progress. Tick one off.")
      .supportedFamilies([.systemMedium])
      .contentMarginsDisabled()
  }
}

struct TodayEntry: TimelineEntry {
  let date: Date
  let moment: Moment?
  /// What stands where the tasks would be.
  var nothing: String { moment.map { $0.totalCount == 0 ? "Nothing due today" : "All done for today" } ?? "Open myPal once to fill this widget" }
}

struct TodayProvider: TimelineProvider {
  private static let sample = Moment(at: 0, until: 0, day: "", hello: "Good morning", date: "Wed 16 Dec", tasks: [
    .init(id: "1", title: "Send invoice", meta: "Overdue", late: true),
    .init(id: "2", title: "Call plumber", meta: "5:00 PM", late: false),
    .init(id: "3", title: "Read chapter 3", meta: "Today", late: false),
  ], done: 2, total: 5)

  func placeholder(in context: Context) -> TodayEntry { TodayEntry(date: .now, moment: Self.sample) }

  func getSnapshot(in context: Context, completion: @escaping (TodayEntry) -> Void) {
    completion(TodayEntry(date: .now, moment: context.isPreview ? Self.sample : Moment.current(Moment.all)))
  }

  /// One entry for now, one for every planned change, and one when a ticked task may go.
  func getTimeline(in context: Context, completion: @escaping (Timeline<TodayEntry>) -> Void) {
    let moments = Moment.all, now = Shared.ms()
    let changes = moments.flatMap { [$0.at, $0.until] } + moments.flatMap(\.tasks).compactMap(\.tickedAt).map { $0 + Moment.tickStays }
    let times = [now] + Set(changes.filter { $0 > now }).sorted()
    completion(Timeline(entries: times.map { TodayEntry(date: Date(timeIntervalSince1970: $0 / 1000), moment: Moment.current(moments, $0)) }, policy: .never))
  }
}

/// Runs in the widget, without opening myPal.
struct TickTask: AppIntent {
  static let title: LocalizedStringResource = "Tick a task"
  static let isDiscoverable = false
  @Parameter(title: "Task") var id: String
  @Parameter(title: "Done") var done: Bool

  init() {}
  init(id: String, done: Bool) {
    self.id = id
    self.done = done
  }

  func perform() async throws -> some IntentResult {
    try await Shared.setDone(id, done)
    return .result()
  }
}

struct TodayView: View {
  let entry: TodayEntry
  @Environment(\.widgetRenderingMode) private var mode

  var body: some View {
    content
      .foregroundStyle(Color("textPrimary"))
      .padding(12)
      .frame(maxWidth: .infinity, maxHeight: .infinity)
      .widgetURL(URL(string: "mypal://plan"))
      .modifier(CardBackground(color: Color("surface")))
  }

  @ViewBuilder private var content: some View {
    if let moment = entry.moment {
      let rows = moment.rows(at: Shared.ms(entry.date)).prefix(3)
      HStack(spacing: 12) {
        VStack(alignment: .leading, spacing: 2) {
          Text(moment.hello).font(.title3.weight(.medium).width(.condensed)).lineLimit(2)
          Text(moment.date).font(.caption).foregroundStyle(Color("textSecondary"))
          Spacer(minLength: 0)
          Ring(done: moment.doneCount, total: moment.totalCount)
        }
        .frame(width: 100, alignment: .leading)
        VStack(alignment: .leading, spacing: 0) {
          if rows.isEmpty { Text(entry.nothing).foregroundStyle(Color("textSecondary")).padding(.vertical, 12) }
          ForEach(rows) { TaskRow(task: $0) }
        }
        .font(.subheadline)
        .padding(.horizontal, 12)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(Color("inset").opacity(mode.faint), in: RoundedRectangle(cornerRadius: 14))
      }
    } else {
      Text(entry.nothing).foregroundStyle(Color("textSecondary"))
    }
  }
}

struct TaskRow: View {
  let task: Moment.Row
  private var done: Bool { task.tickedAt != nil }

  var body: some View {
    // before iOS 17 a widget has no buttons, so a tap there opens myPal
    if #available(iOS 17, *) {
      Button(intent: TickTask(id: task.id, done: !done)) { row }
        .buttonStyle(.plain)
        .accessibilityLabel("\(task.title), \(done ? "done" : task.meta)")
        .accessibilityHint(done ? "Marks it not done" : "Marks it done")
    } else {
      row
    }
  }

  private var row: some View {
    HStack(spacing: 8) {
      Image(systemName: done ? "checkmark.square.fill" : "square").font(.title3).foregroundStyle(Color(done ? "primary" : "textTertiary"))
      Text(task.title).strikethrough(done).foregroundStyle(Color(done ? "textSecondary" : "textPrimary")).privacySensitive()
      Spacer(minLength: 4)
      if !done { Text(task.meta).font(.caption).foregroundStyle(Color(task.late ? "error" : "textSecondary")).layoutPriority(1) }
    }
    .lineLimit(1)
    .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
    .contentShape(Rectangle())
  }
}

struct Ring: View {
  let done, total: Int
  @Environment(\.widgetRenderingMode) private var mode

  var body: some View {
    ZStack {
      Circle().stroke(Color("track").opacity(mode.faint), lineWidth: 4)
      Circle().trim(from: 0, to: total == 0 ? 0 : min(1, Double(done) / Double(total)))
        .stroke(Color("ring"), style: StrokeStyle(lineWidth: 4, lineCap: .round)).rotationEffect(.degrees(-90))
      Text("\(done)/\(total)").font(.caption.weight(.medium))
    }
    .frame(width: 40, height: 40)
    .padding(2) // half of the line is drawn outside the circle
    .accessibilityElement(children: .ignore)
    .accessibilityLabel("\(done) of \(total) tasks done")
  }
}

private extension WidgetRenderingMode {
  /// On a tinted or clear Home Screen every colour turns white. What lies behind something else has to be see-through there, or it hides it.
  var faint: Double { self == .fullColor ? 1 : 0.2 }
}

struct CardBackground: ViewModifier {
  let color: Color

  func body(content: Content) -> some View {
    if #available(iOS 17, *) { content.containerBackground(color, for: .widget) } else { content.background(color) }
  }
}
