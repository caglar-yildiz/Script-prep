import CoreText
import MemoCore
import SwiftUI

/// The Android app's colors, type scale and components, drawn with SwiftUI.
enum Palette {
    static let background = Color(hex: 0x111015)
    static let surface = Color(hex: 0x1B1A21)
    static let surfaceHigh = Color(hex: 0x25232D)
    static let surfaceHighest = Color(hex: 0x312E3A)
    static let outline = Color(hex: 0x3A3645)
    static let outlineSoft = Color(hex: 0x292631)
    static let text = Color(hex: 0xF5F2F8)
    static let textSecondary = Color(hex: 0xB4ADBF)
    static let textTertiary = Color(hex: 0x9C95A8)
    static let accent = Color(hex: 0xF4A98A)
    static let onAccent = Color(hex: 0x2B1610)
    static let accentContainer = Color(hex: 0x3B2924)
    static let onAccentContainer = Color(hex: 0xFFD8C9)
    static let violet = Color(hex: 0xC9B6F2)
    static let violetContainer = Color(hex: 0x2C2640)
    static let violetText = Color(hex: 0xD3CAE6)
    static let onViolet = Color(hex: 0x1D1730)
    static let teal = Color(hex: 0x8FD3C1)
    static let tealContainer = Color(hex: 0x1C312D)
    static let danger = Color(hex: 0xFF8F86)
    /// Behind a rehearsal.
    static let stage = Color(hex: 0x17141F)
    static let dangerContainer = Color(hex: 0x46262A)
    static let onDangerContainer = Color(hex: 0xFFB3AC)
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xff) / 255, green: Double((hex >> 8) & 0xff) / 255,
                  blue: Double(hex & 0xff) / 255, opacity: alpha)
    }
}

/// The app's typefaces: Hanken Grotesk for the interface and Literata for the texts themselves.
enum Typeface {
    enum Weight: String {
        case regular = "HankenGrotesk-Regular", medium = "HankenGrotesk-SemiBold", bold = "HankenGrotesk-Bold"
    }

    enum Text: String {
        case regular = "Literata-Regular", italic = "Literata-Italic", medium = "Literata-Medium"
    }

    /// The font files come with the app in a folder shared with Android; called once, before the first screen.
    static func register() {
        let files = Bundle.main.urls(forResourcesWithExtension: "ttf", subdirectory: "fonts") ?? []
        CTFontManagerRegisterFontURLs(files as CFArray, .process, true, nil)
    }
}

extension Font {
    static func app(_ size: CGFloat, _ weight: Typeface.Weight = .regular) -> Font {
        .custom(weight.rawValue, fixedSize: size)
    }

    static func text(_ size: CGFloat, _ weight: Typeface.Text = .regular) -> Font {
        .custom(weight.rawValue, fixedSize: size)
    }
}

enum TextType {
    case display, headline, title, subtitle, bodyLarge, body, label, caption, overline

    var size: CGFloat {
        switch self {
        case .display: return 28
        case .headline: return 24
        case .title: return 18
        case .subtitle: return 17
        case .bodyLarge: return 16
        case .body, .label: return 15
        case .overline: return 14
        case .caption: return 13
        }
    }

    var weight: Typeface.Weight {
        switch self {
        case .display, .headline: return .bold
        case .title, .subtitle, .label, .overline: return .medium
        case .bodyLarge, .body, .caption: return .regular
        }
    }
}

struct Styled: View {
    let value: String
    let type: TextType
    let color: Color

    init(_ value: String, _ type: TextType, _ color: Color = Palette.text) {
        self.value = value
        self.type = type
        self.color = color
    }

    var body: some View {
        Text(value)
            .font(.app(type.size, type.weight))
            .tracking(type == .display ? -0.28 : 0)
            .foregroundColor(color)
            .lineSpacing(type == .body || type == .bodyLarge ? 3 : 0)
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct Serif: View {
    let value: String
    let size: CGFloat
    let color: Color
    var face: Typeface.Text = .regular
    var spacing: CGFloat = 4

    init(_ value: String, _ size: CGFloat, _ color: Color = Palette.text, _ face: Typeface.Text = .regular,
         spacing: CGFloat = 4) {
        self.value = value
        self.size = size
        self.color = color
        self.face = face
        self.spacing = spacing
    }

    var body: some View {
        Text(value)
            .font(.text(size, face))
            .foregroundColor(color)
            .lineSpacing(spacing)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// An Android vector icon from the asset catalog, tinted.
struct Icon: View {
    let name: String
    var color: Color = Palette.text
    var size: CGFloat = 24

    var body: some View {
        Image(name)
            .renderingMode(.template)
            .resizable()
            .scaledToFit()
            .foregroundColor(color)
            .frame(width: size, height: size)
            .accessibilityHidden(true)
    }
}

/// A rounded square holding a centered icon.
struct IconTile: View {
    let icon: String
    let tint: Color
    let background: Color
    var size: CGFloat = 40

    var body: some View {
        RoundedRectangle(cornerRadius: size * 0.32, style: .continuous)
            .fill(background)
            .frame(width: size, height: size)
            .overlay(Icon(name: icon, color: tint, size: size * 0.5))
    }
}

/// A circular touch target with an icon and an accessible label.
struct IconButton: View {
    let icon: String
    let label: String
    var tint: Color = Palette.text
    var background: Color?
    var size: CGFloat = 48
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Circle().fill(background ?? Color.clear)
                Icon(name: icon, color: tint, size: 24)
            }
            .frame(width: size, height: size)
            .contentShape(Circle())
        }
        .buttonStyle(PressStyle(shape: ErasedShape(Circle())))
        .accessibilityLabel(label)
    }
}

/// Darkens or lightens a control while pressed, like Android's ripple.
struct PressStyle: ButtonStyle {
    var shape = ErasedShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
    var tint = Color.white.opacity(0.13)

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .overlay(shape.fill(configuration.isPressed ? tint : Color.clear))
    }
}

struct ErasedShape: Shape {
    private let path: (CGRect) -> Path

    init<S: Shape>(_ shape: S) {
        path = { shape.path(in: $0) }
    }

    func path(in rect: CGRect) -> Path {
        path(rect)
    }
}

enum ButtonKind {
    case primary, tonal, outline, text, danger
}

struct MemoButton: View {
    let label: String
    var icon: String?
    var kind: ButtonKind = .primary
    var fill = false
    var height: CGFloat = 52
    let action: (() -> Void)?

    init(_ label: String, icon: String? = nil, kind: ButtonKind = .primary, fill: Bool = false,
         height: CGFloat = 52, action: (() -> Void)?) {
        self.label = label
        self.icon = icon
        self.kind = kind
        self.fill = fill
        self.height = height
        self.action = action
    }

    private var content: Color {
        switch kind {
        case .primary: return Palette.onAccent
        case .tonal, .outline: return Palette.text
        case .danger: return Palette.danger
        case .text: return Palette.accent
        }
    }

    var body: some View {
        Button(action: { action?() }) {
            HStack(spacing: 8) {
                if let icon {
                    Icon(name: icon, color: content, size: 20)
                }
                Text(label)
                    .font(.app(16, kind == .primary ? .bold : .medium))
                    .minimumScaleFactor(0.85)
                    .foregroundColor(content)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            .padding(.leading, kind == .text ? 12 : 20)
            .padding(.trailing, kind == .text ? 12 : 20)
            .padding(.vertical, 10)
            .frame(minHeight: height)
            .frame(maxWidth: fill ? .infinity : nil)
            .background(background)
            .contentShape(Capsule())
        }
        .buttonStyle(PressStyle(shape: ErasedShape(Capsule()),
                                tint: kind == .primary ? Color.black.opacity(0.2) : Color.white.opacity(0.18)))
        .disabled(action == nil)
        .accessibilityLabel(label)
    }

    @ViewBuilder private var background: some View {
        switch kind {
        case .primary: Capsule().fill(Palette.accent)
        case .tonal: Capsule().fill(Palette.surfaceHighest)
        case .outline: Capsule().strokeBorder(Palette.outline, lineWidth: 1)
        case .danger: Capsule().strokeBorder(Palette.danger.opacity(0.4), lineWidth: 1)
        case .text: Color.clear
        }
    }
}

struct Chip: View {
    let label: String
    var icon: String?
    let foreground: Color
    let background: Color

    var body: some View {
        HStack(spacing: 6) {
            if let icon {
                Icon(name: icon, color: foreground, size: 16)
            }
            Text(label)
                .font(.app(13, .medium))
                .foregroundColor(foreground)
                .lineLimit(1)
        }
        .padding(.leading, 10)
        .padding(.trailing, icon == nil ? 10 : 12)
        .padding(.vertical, icon == nil ? 5 : 6)
        .background(Capsule().fill(background))
    }
}

/// A rounded container; tappable when an action is supplied.
struct Card<Content: View>: View {
    var color: Color = Palette.surface
    var padding = EdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 16)
    var action: (() -> Void)?
    @ViewBuilder let content: () -> Content

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 24, style: .continuous)
        let card = VStack(alignment: .leading, spacing: 0, content: content)
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(shape.fill(color))
            .clipShape(shape)
        if let action {
            Button(action: action) {
                card.contentShape(shape)
            }
            .buttonStyle(PressStyle(shape: ErasedShape(shape)))
        } else {
            card
        }
    }
}

/// A settings-style row: an icon when there is one, title and value, and a chevron or another trailing view.
struct ListRow<Trailing: View>: View {
    let icon: String?
    let title: String
    var value: String?
    var action: (() -> Void)?
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        let row = HStack(spacing: 0) {
            if let icon {
                Icon(name: icon, color: Palette.accent, size: 24).padding(.trailing, 16)
            }
            VStack(alignment: .leading, spacing: 2) {
                Styled(title, .subtitle)
                if let value, !value.isEmpty {
                    Styled(value, .body, Palette.textSecondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.trailing, 8)
            trailing()
        }
        .padding(EdgeInsets(top: 12, leading: 18, bottom: 12, trailing: 14))
        .frame(minHeight: 64)
        .contentShape(Rectangle())
        if let action {
            Button(action: action) {
                row
            }
            .buttonStyle(PressStyle(shape: ErasedShape(Rectangle()), tint: Color.white.opacity(0.12)))
        } else {
            row
        }
    }
}

extension ListRow where Trailing == AnyView {
    init(icon: String?, title: String, value: String?, action: (() -> Void)?) {
        self.icon = icon
        self.title = title
        self.value = value
        self.action = action
        let tappable = action != nil
        trailing = {
            AnyView(Group {
                if tappable {
                    Icon(name: "ic_chevron_right", color: Palette.textTertiary, size: 22)
                }
            })
        }
    }
}

/// A compact on/off switch drawn to match the theme.
struct ToggleKnob: View {
    let on: Bool

    var body: some View {
        ZStack(alignment: on ? .trailing : .leading) {
            Capsule()
                .fill(on ? Palette.accent : Palette.surfaceHighest)
                .overlay(Capsule().strokeBorder(on ? Color.clear : Palette.outline, lineWidth: 1))
            Circle()
                .fill(on ? Palette.onAccent : Palette.textSecondary)
                .frame(width: 20, height: 20)
                .padding(.horizontal, 4)
        }
        .frame(width: 48, height: 28)
        .accessibilityHidden(true)
    }
}

/// A small "Premium" badge with a lock, used on features the free plan cannot open.
struct PremiumBadge: View {
    var body: some View {
        Chip(label: L("premium_tab"), foreground: Palette.violet, background: Palette.violetContainer)
            .accessibilityHidden(true)
    }
}

struct RowDivider: View {
    var inset: CGFloat = 0

    var body: some View {
        Rectangle()
            .fill(Palette.outlineSoft)
            .frame(height: 1)
            .padding(.leading, inset)
    }
}

/// A thin horizontal progress indicator.
struct ProgressLine: View {
    let done: Int
    let total: Int
    var height: CGFloat = 4

    var body: some View {
        GeometryReader { geometry in
            let share = CGFloat(max(0, min(done, max(1, total)))) / CGFloat(max(1, total))
            ZStack(alignment: .leading) {
                Capsule().fill(Palette.surfaceHighest)
                Capsule().fill(Palette.accent).frame(width: geometry.size.width * share)
            }
        }
        .frame(height: height)
    }
}

/// A text field with the app's filled look and an accent outline while editing.
struct MemoField: View {
    let hint: String
    @Binding var text: String
    var multiline = false
    var minLines = 1
    var serif = false
    var limit = Int.max
    var capitalization: TextInputAutocapitalization = .sentences
    var keyboard: UIKeyboardType = .default
    var error: String?
    /// A field on a sheet or card is one step lighter, with an edge.
    var raised = false
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Group {
                if multiline {
                    TextField(hint, text: limited, axis: .vertical)
                        .lineLimit(minLines...)
                } else {
                    TextField(hint, text: limited)
                }
            }
            .font(serif ? .text(16) : .app(16))
            .foregroundColor(Palette.text)
            .tint(Palette.accent)
            .textInputAutocapitalization(capitalization)
            .keyboardType(keyboard)
            .focused($focused)
            .padding(EdgeInsets(top: 14, leading: 16, bottom: 14, trailing: 16))
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(raised ? Palette.surfaceHighest : Palette.surfaceHigh))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(focused ? Palette.accent : error != nil ? Palette.danger : raised ? Palette.outline : .clear,
                              lineWidth: focused ? 2 : 1))
            if let error {
                Styled(error, .caption, Palette.danger)
            }
        }
    }

    private var limited: Binding<String> {
        Binding(get: { text }, set: { value in
            text = (value as NSString).length > limit ? (value as NSString).substring(to: limit) : value
        })
    }
}

extension View {
    /// Fills the screen with the app background behind any content.
    func memoBackground() -> some View {
        background(Palette.background.ignoresSafeArea())
    }
}
