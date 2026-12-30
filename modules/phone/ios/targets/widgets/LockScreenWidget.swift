import SwiftUI
import WidgetKit

/// The small widgets above and below the clock on the Lock Screen. iPhone draws them in one colour, and a tap opens myPal.
struct LockScreenWidget: Widget {
  var body: some WidgetConfiguration {
    StaticConfiguration(kind: "LockScreen", provider: TodayProvider()) { LockScreenView(entry: $0) }
      .configurationDisplayName("Today")
      .description("Your next tasks and progress.")
      .supportedFamilies([.accessoryRectangular, .accessoryCircular, .accessoryInline])
  }
}

struct LockScreenView: View {
  let entry: TodayEntry
  @Environment(\.widgetFamily) private var family

  private var done: Int { entry.moment?.doneCount ?? 0 }
  private var total: Int { entry.moment?.totalCount ?? 0 }
  private var next: [Moment.Row] { entry.moment?.rows(at: Shared.ms(entry.date)).filter { $0.tickedAt == nil } ?? [] }
  private var spoken: String { entry.moment == nil ? entry.nothing : "\(done) of \(total) tasks done" }

  var body: some View {
    content
      .widgetURL(URL(string: "mypal://plan"))
      .modifier(CardBackground(color: .clear))
  }

  // titles are marked as private, so iPhone's own setting for widgets on a locked phone can hide them
  @ViewBuilder private var content: some View {
    switch family {
    case .accessoryCircular:
      Gauge(value: Double(done), in: 0...Double(max(total, 1))) { Text("Today") } currentValueLabel: { Text(entry.moment == nil ? "–" : "\(done)/\(total)") }
        .gaugeStyle(.accessoryCircularCapacity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken)
    case .accessoryInline:
      Text(next.first.map { "\($0.title), \($0.meta)" } ?? entry.nothing).privacySensitive()
    default:
      VStack(alignment: .leading, spacing: 1) {
        Text("Today \(done)/\(total)").font(.headline).widgetAccentable().accessibilityLabel("Today, " + spoken)
        if next.isEmpty { Text(entry.nothing).lineLimit(2) }
        ForEach(next.prefix(2)) { task in
          HStack(spacing: 4) {
            Text(task.title).privacySensitive()
            Spacer(minLength: 4)
            Text(task.meta).foregroundStyle(.secondary).layoutPriority(1)
          }
        }
      }
      .font(.subheadline)
      .lineLimit(1)
      .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }
  }
}
