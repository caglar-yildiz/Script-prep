import MemoCore
import SwiftUI

// MARK: - The bar of the main screens

/// The app's main screens, in the bar at the bottom.
enum MainTab: CaseIterable {
    case practise, ready, team, profile

    var label: String {
        switch self {
        case .practise: return "tab_practise"
        case .ready: return "tab_ready"
        case .team: return "tab_team"
        case .profile: return "tab_profile"
        }
    }

    var icon: String {
        switch self {
        case .practise: return "ic_headphones"
        case .ready: return "ic_book"
        case .team: return "ic_people"
        case .profile: return "ic_person"
        }
    }

    /// The team's tab shows in builds that carry a Firebase project.
    static var shown: [MainTab] {
        allCases.filter { $0 != .team || EnsembleController.available }
    }
}

struct TabBar: View {
    let selected: MainTab
    let open: (MainTab) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(MainTab.shown, id: \.self) { tab in
                let on = tab == selected
                Button(action: { if !on { open(tab) } }) {
                    VStack(spacing: 4) {
                        Icon(name: tab.icon, color: on ? Palette.onAccent : Palette.textSecondary, size: 22)
                            .frame(width: 60, height: 30)
                            .background(Capsule().fill(on ? Palette.accent : Color.clear))
                        Text(L(tab.label))
                            .font(.app(12, on ? .bold : .medium))
                            .foregroundColor(on ? Palette.text : Palette.textSecondary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity, minHeight: 52, alignment: .top)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(L(tab.label))
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .padding(EdgeInsets(top: 12, leading: 4, bottom: 4, trailing: 4))
        .frame(maxWidth: .infinity)
        .background(Palette.surface.ignoresSafeArea(edges: .bottom))
    }
}

// MARK: - Choices

/// A row of choices of which one is on, with an optional small number after each.
struct Segments: View {
    let labels: [String]
    var counts: [Int]?
    let selected: Int
    var track: Color = Palette.surfaceHigh
    let pick: (Int) -> Void

    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(labels.enumerated()), id: \.offset) { index, label in
                let on = index == selected
                Button(action: { if !on { pick(index) } }) {
                    title(index, label)
                        .foregroundColor(on ? Palette.onAccent : Palette.textSecondary)
                        .lineLimit(2)
                        .minimumScaleFactor(0.8)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 4)
                        .padding(.vertical, 2)
                        .frame(maxWidth: .infinity, minHeight: 44, maxHeight: .infinity)
                        .background(RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .fill(on ? Palette.accent : Color.clear))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(4)
        .background(RoundedRectangle(cornerRadius: 26, style: .continuous).fill(track))
    }

    private func title(_ index: Int, _ label: String) -> Text {
        let size: CGFloat = labels.count > 3 ? 14 : 15
        guard let counts else {
            return Text(label).font(.app(size, .medium))
        }
        return Text(label).font(.app(size, .medium)) + Text("  \(counts[index])").font(.app(size * 0.86, .medium))
    }
}

/// A filter that is on or off.
struct ChoiceChip: View {
    let label: String
    let on: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(.app(15, .medium))
                .foregroundColor(on ? Palette.onViolet : Palette.text)
                .lineLimit(1)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(Capsule().fill(on ? Palette.violet : Palette.surfaceHigh))
                .contentShape(Capsule())
        }
        .buttonStyle(PressStyle(shape: ErasedShape(Capsule())))
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// A card to pick one thing with: a name, a detail under or beside it, and a mark when picked.
struct PickCard: View {
    let name: String
    var detail = ""
    let on: Bool
    var beside = false
    /// On a sheet the cards are one step lighter than the panel they lie on.
    var raised = false
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        Button(action: action) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    Styled(name, .title)
                    if !beside && !detail.isEmpty {
                        more
                    }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                if beside {
                    more
                } else if on {
                    Icon(name: "ic_check", color: Palette.accent, size: 24)
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 10)
            .frame(minHeight: beside ? 60 : 72)
            .background(shape.fill(on ? Palette.accentContainer : raised ? Palette.surfaceHigh : Palette.surface))
            .overlay(shape.strokeBorder(on ? Palette.accent : Color.clear, lineWidth: 2))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(detail.isEmpty ? name : name + ", " + detail)
        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
    }

    private var more: some View {
        Styled(detail, .body, on ? Palette.onAccentContainer : Palette.textSecondary)
    }
}

/// A row with its value at the end, in the accent colour; a long value goes under the title.
struct ValueRow: View {
    let icon: String?
    let title: String
    let value: String
    let action: (() -> Void)?

    var body: some View {
        if value.count > 18 {
            ListRow(icon: icon, title: title, value: value, action: action)
        } else {
            ListRow(icon: icon, title: title, value: nil, action: action, trailing: {
                HStack(spacing: 8) {
                    Styled(value, .label, Palette.onAccentContainer)
                        .lineLimit(2)
                        .multilineTextAlignment(.trailing)
                    if action != nil {
                        Icon(name: "ic_chevron_right", color: Palette.textTertiary, size: 22)
                    }
                }
            })
        }
    }
}

/// Views side by side that go on in the next line when there is no room left.
struct FlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? .infinity
        let rows = arrange(width, subviews)
        return CGSize(width: proposal.width ?? rows.map(\.width).max() ?? 0,
                      height: rows.map(\.height).reduce(0, +) + spacing * CGFloat(max(0, rows.count - 1)))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for row in arrange(bounds.width, subviews) {
            var x = bounds.minX
            for index in row.items {
                let size = subviews[index].sizeThatFits(ProposedViewSize(width: bounds.width, height: nil))
                subviews[index].place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
                x += size.width + spacing
            }
            y += row.height + spacing
        }
    }

    private struct Row {
        var items: [Int] = []
        var width: CGFloat = 0
        var height: CGFloat = 0
    }

    private func arrange(_ width: CGFloat, _ subviews: Subviews) -> [Row] {
        var rows: [Row] = []
        for index in subviews.indices {
            let size = subviews[index].sizeThatFits(ProposedViewSize(width: width, height: nil))
            if let last = rows.last, last.width + spacing + size.width <= width {
                rows[rows.count - 1].items.append(index)
                rows[rows.count - 1].width += spacing + size.width
                rows[rows.count - 1].height = max(last.height, size.height)
            } else {
                rows.append(Row(items: [index], width: size.width, height: size.height))
            }
        }
        return rows
    }
}

// MARK: - Panels

/// A panel that comes up from the bottom of the screen, for tools and choices, as tall as what is in it.
struct SheetPanel<Content: View>: View {
    let title: String
    /// The button beside the title; without one the panel closes from its own rows.
    var done: (() -> Void)?
    @ViewBuilder let content: () -> Content
    @State private var height: CGFloat = 360

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 12) {
                    Text(title)
                        .font(.app(22, .bold))
                        .foregroundColor(Palette.text)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if let done {
                        MemoButton(L("tools_done"), kind: .tonal, height: 44, action: done)
                    }
                }
                .padding(.bottom, 14)
                content()
            }
            .padding(EdgeInsets(top: 24, leading: 20, bottom: 12, trailing: 20))
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(GeometryReader { geometry in
                Color.clear
                    .onAppear { height = geometry.size.height }
                    .onChange(of: geometry.size.height) { height = $0 }
            })
        }
        .background(Palette.surface.ignoresSafeArea())
        .presentationDetents([.height(min(height, UIScreen.main.bounds.height * 0.88))])
        .roundPanel()
    }
}

extension View {
    /// The large corners of the app's panels, where the system lets an app choose them.
    @ViewBuilder func roundPanel() -> some View {
        if #available(iOS 16.4, *) {
            presentationCornerRadius(30)
        } else {
            self
        }
    }
}

/// What cannot be undone stands apart, in red.
struct DangerRow: View {
    let icon: String
    let title: String
    let detail: String
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        Button(action: action) {
            HStack(spacing: 16) {
                Icon(name: icon, color: Palette.onDangerContainer, size: 24)
                VStack(alignment: .leading, spacing: 2) {
                    Styled(title, .subtitle, Palette.onDangerContainer)
                    Styled(detail, .body, Palette.onDangerContainer)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(EdgeInsets(top: 12, leading: 18, bottom: 12, trailing: 14))
            .frame(minHeight: 64)
            .background(shape.fill(Palette.dangerContainer))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
    }
}

// MARK: - Covers

/// The drawn cover of a ready play.
struct CoverView: View {
    let look: String
    let mark: Path

    init(_ play: ReadyTexts.Play) {
        look = play.look
        mark = Self.path(play.mark)
    }

    private var colors: [Color] {
        switch look {
        case "night": return [Color(hex: 0x5A3A30), Color(hex: 0x17131A)]
        case "day": return [Color(hex: 0xC97A54), Color(hex: 0x8A3B1E)]
        default: return [Color(hex: 0x8E3F26), Color(hex: 0x4B2016)]
        }
    }

    var body: some View {
        Canvas { context, size in
            let edge = Self.edge(CGRect(origin: .zero, size: size))
            context.fill(edge, with: .linearGradient(Gradient(colors: colors), startPoint: .zero,
                                                     endPoint: CGPoint(x: 0, y: size.height)))
            context.clip(to: edge)
            context.fill(Path(CGRect(x: 0, y: 0, width: size.width * 0.06, height: size.height)),
                         with: .color(.black.opacity(0.28)))
            context.scaleBy(x: size.width / 96, y: size.height / 128)
            context.translateBy(x: 19, y: 32)
            context.stroke(mark, with: .color(Color(hex: 0xFFE9DF)),
                           style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        }
        .accessibilityHidden(true)
    }

    /// A bound edge on the left, open pages on the right.
    private static func edge(_ rect: CGRect) -> Path {
        let bound = rect.width * 0.055
        let open = rect.width * 0.13
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + bound, y: rect.minY))
        path.addArc(tangent1End: CGPoint(x: rect.maxX, y: rect.minY), tangent2End: CGPoint(x: rect.maxX, y: rect.maxY), radius: open)
        path.addArc(tangent1End: CGPoint(x: rect.maxX, y: rect.maxY), tangent2End: CGPoint(x: rect.minX, y: rect.maxY), radius: open)
        path.addArc(tangent1End: CGPoint(x: rect.minX, y: rect.maxY), tangent2End: CGPoint(x: rect.minX, y: rect.minY), radius: bound)
        path.addArc(tangent1End: CGPoint(x: rect.minX, y: rect.minY), tangent2End: CGPoint(x: rect.maxX, y: rect.minY), radius: bound)
        path.closeSubpath()
        return path
    }

    /// Reads the drawings the exporter writes: absolute M, L, C and Z commands only.
    static func path(_ data: String) -> Path {
        var path = Path()
        var command: Character = " "
        var numbers = ""
        func draw() {
            let n = numbers.split(whereSeparator: { $0 == " " || $0 == "," }).compactMap { Double($0) }
            func point(_ i: Int) -> CGPoint {
                CGPoint(x: n[i], y: n[i + 1])
            }
            switch command {
            case "M" where n.count >= 2: path.move(to: point(0))
            case "L" where n.count >= 2: path.addLine(to: point(0))
            case "C" where n.count >= 6: path.addCurve(to: point(4), control1: point(0), control2: point(2))
            case "Z": path.closeSubpath()
            default: break
            }
        }
        for character in data {
            if "MLCZ".contains(character) {
                draw()
                command = character
                numbers = ""
            } else {
                numbers.append(character)
            }
        }
        draw()
        return path
    }
}

// MARK: - Sound waves

/// Bars that move like a music player's while a line is read or the actor speaks.
struct WaveView: View {
    enum Activity {
        case still, waiting, listening, reading
    }

    /// Between two frames: how loud the bars are shown now.
    private final class Motion {
        var shown = 0.0
        var last: Date?
    }

    let activity: Activity
    let color: Color
    /// How loud it is now, 0 to 1; below 0 when the voice does not tell.
    let level: () -> Double
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var motion = Motion()

    private static let bars = 41

    var body: some View {
        TimelineView(.animation(minimumInterval: 0.033, paused: reduceMotion || activity == .still)) { timeline in
            let date = timeline.date
            Canvas { context, size in
                draw(context, size, date)
            }
        }
        .accessibilityHidden(true)
    }

    private func draw(_ context: GraphicsContext, _ size: CGSize, _ date: Date) {
        let moving = !reduceMotion && activity != .still
        let time = moving ? date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 10_000) : 0.4
        let target: Double
        switch activity {
        case .still: target = 0
        case .waiting: target = 0.45
        case .listening: target = max(0.18, level())
        case .reading:
            let heard = level()
            target = heard < 0 ? 0.55 + 0.3 * sin(5.3 * time) * sin(2.1 * time) : heard
        }
        motion.shown = moving ? motion.shown + (target - motion.shown) * (target > motion.shown ? 0.6 : 0.22) : target
        let pace = activity == .waiting ? 1.6 : 7
        let step = size.width / CGFloat(Self.bars)
        let width = min(step * 0.5, 4)
        for i in 0..<Self.bars {
            let x = Double(i)
            let outward = 1 - abs(x - 20) / 22
            let shape = 0.45 + 0.55 * abs(sin(1.7 * x) * cos(0.6 * x))
            let beat = 0.62 + 0.38 * sin(time * pace + 1.9 * x + 3 * sin(0.7 * x))
            let height = size.height * CGFloat(min(1, max(0.07, outward * shape * beat * motion.shown * 1.25)))
            let bar = CGRect(x: step * CGFloat(i) + (step - width) / 2, y: (size.height - height) / 2,
                             width: width, height: max(width, height))
            context.fill(Path(roundedRect: bar, cornerRadius: width / 2), with: .color(color))
        }
    }
}
