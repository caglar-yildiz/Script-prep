import MemoCore
import SwiftUI

/// Chooses a scene of a text with named sections.
struct SectionsScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let full = model.session.fullScene ?? .empty
        ScreenFrame(bar: {
            TopBar(icon: "ic_back", title: nil, navigate: model.back) {
                BarAction(icon: "ic_edit", label: "edit_scene", action: model.lines.editLines)
            }
        }, content: {
            PageTitle(title: model.session.scriptTitle, subtitle: L("choose_scene"))
            Card(color: Palette.accentContainer, action: { model.session.selectSection(-1) }) {
                HStack(spacing: 0) {
                    IconTile(icon: "ic_book", tint: Palette.onAccent, background: Palette.accent, size: 44)
                    VStack(alignment: .leading, spacing: 0) {
                        Styled(L("entire_script"), .subtitle, Palette.onAccentContainer)
                        Styled(P("line_count", full.lines.count), .body, Palette.onAccentContainer).opacity(0.75)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.leading, 14)
                    Icon(name: "ic_chevron_right", color: Palette.onAccentContainer, size: 22)
                }
            }
            .padding(.top, 24)

            // With a role chosen, the scenes it is in stand out and the others step back.
            if model.session.category.hasRoles && full.roles.count > 1 {
                Button(action: model.session.chooseSectionsRole) {
                    Chip(label: marked(full) ? L("sections_your_role", model.session.role.map(model.session.properName) ?? "") : L("choose_practice_role"),
                         icon: "ic_person", foreground: Palette.onAccentContainer, background: Palette.accentContainer)
                }
                .buttonStyle(.plain)
                .accessibilityHint(L("choose_practice_role"))
                .padding(.top, 14)
            }

            SectionLabel(key: "sections_label")
            RowGroup {
                ForEach(Array(full.sections.enumerated()), id: \.offset) { index, section in
                    sectionRow(index, section, mine: marked(full) ? linesOfRole(full, section) : -1)
                    if index < full.sections.count - 1 {
                        RowDivider()
                    }
                }
            }
            .padding(.top, 10)
        })
    }

    private func marked(_ full: ScriptScene) -> Bool {
        model.session.category.hasRoles && model.session.role.map { full.roles.contains($0) } == true
    }

    private func linesOfRole(_ full: ScriptScene, _ section: ScriptScene.Section) -> Int {
        full.lines[section.start..<section.end].filter { $0.role == model.session.role }.count
    }

    /// A scene in the list. `mine` is how many of its lines are the chosen role's: the number is in
    /// the accent colour when there are some, and the row steps back when there are none; below 0 no
    /// role is marked.
    private func sectionRow(_ index: Int, _ section: ScriptScene.Section, mine: Int) -> some View {
        let count = section.end - section.start
        let isIn = mine > 0
        var detail = P("line_count", count)
        if mine >= 0 {
            detail += " · " + (isIn ? P("scene_role_lines", mine) : L("scene_role_absent"))
        }
        return Button(action: { model.session.selectSection(index) }) {
            HStack(spacing: 0) {
                Text(String(format: "%02d", index + 1))
                    .font(.app(14, .medium))
                    .foregroundColor(isIn ? Palette.onAccentContainer : Palette.textSecondary)
                    .frame(width: 38, height: 38)
                    .background(RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(isIn ? Palette.accentContainer : Palette.surfaceHighest))
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(isIn ? Palette.accent : Color.clear, lineWidth: 1))
                VStack(alignment: .leading, spacing: 0) {
                    Text(section.title.isEmpty ? L("untitled_scene", index + 1) : section.title)
                        .font(.app(17, .medium))
                        .foregroundColor(Palette.text)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Styled(detail, .caption, isIn ? Palette.accent : Palette.textTertiary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.leading, 14)
                Icon(name: "ic_chevron_right", color: Palette.textTertiary, size: 22)
            }
            .padding(EdgeInsets(top: 12, leading: 16, bottom: 12, trailing: 12))
            .frame(minHeight: 64)
            .contentShape(Rectangle())
            .opacity(mine == 0 ? 0.5 : 1)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(Rectangle()), tint: Color.white.opacity(0.12)))
    }
}

/// A text's own page: the role and scene, the tools in plain sight, and what else can be done with it.
struct SetupScreen: View {
    @EnvironmentObject var model: AppViewModel
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        let scene = model.session.scene
        let hasRoles = model.session.category.hasRoles
        ScreenFrame(bar: {
            TopBar(icon: "ic_back", title: nil, navigate: model.back) {
                BarAction(icon: "ic_edit", label: "edit_scene", action: model.lines.editLines)
                if model.session.scriptId != nil {
                    BarAction(icon: "ic_delete", label: "action_delete", action: model.home.deleteCurrent)
                }
            }
        }, content: {
            Serif(model.session.scriptTitle, 32, Palette.text, .medium, spacing: 1)
            Styled(P(hasRoles ? "line_count" : "part_count", scene.lines.count)
                + (hasRoles ? " · " + P("role_count", scene.roles.count) : ""), .bodyLarge, Palette.textSecondary)
                .padding(.top, 6)
            ResumeCard()
            choices(hasRoles).padding(.top, 18)
            SectionLabel(key: "tools_title")
            tools.padding(.top, 12)
            SectionLabel(key: "with_text")
            more(hasRoles).padding(.top, 12)
        }, footer: {
            FooterBar {
                HStack(spacing: 10) {
                    MemoButton(L("listen_mode"), icon: "ic_headphones", kind: .tonal, height: 56) {
                        model.rehearsal.run(.listen)
                    }
                    .fixedSize(horizontal: true, vertical: false)
                    MemoButton(L("practice_start"), icon: "ic_play", kind: .primary, fill: true, height: 56) {
                        model.rehearsal.run(.practice)
                    }
                }
            }
        })
    }

    @ViewBuilder private func choices(_ hasRoles: Bool) -> some View {
        if hasRoles || model.session.severalSections {
            RowGroup {
                if hasRoles {
                    ValueRow(icon: "ic_person", title: L("text_role"),
                             value: model.session.role.map(model.session.properName) ?? "",
                             action: model.session.showRoleOptions)
                }
                if model.session.severalSections {
                    if hasRoles {
                        RowDivider()
                    }
                    ValueRow(icon: "ic_list", title: L("text_section"), value: model.session.currentSectionTitle,
                             action: { model.show(.sections) })
                }
            }
        }
    }

    private var tools: some View {
        VStack(spacing: 10) {
            HStack(alignment: .top, spacing: 10) {
                tool("ic_eye", "tool_my_line", RehearsalViewModel.visibilityName(model.rehearsal.lineVisibility)) {
                    model.dialog = DialogItem(kind: .visibility)
                }
                tool("ic_volume", "tool_partner", model.cast.engineSummary) { model.show(.voices) }
            }
            .fixedSize(horizontal: false, vertical: true)
            HStack(alignment: .top, spacing: 10) {
                tool("ic_next", "tool_speed", SettingsViewModel.speedName(model.settings.readingSpeed)) {
                    model.dialog = DialogItem(kind: .tools)
                }
                tool("ic_mic", "tool_hands_free", L(model.rehearsal.handsFreeEnabled ? "tool_on" : "tool_off"),
                     locked: !model.subscription.premium, action: model.rehearsal.toggleHandsFree)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func tool(_ icon: String, _ title: String, _ value: String, locked: Bool = false,
                      action: @escaping () -> Void) -> some View {
        TileCard(color: Palette.surface, minHeight: 0, padding: EdgeInsets(top: 16, leading: 16, bottom: 14, trailing: 12),
                 action: action) {
            HStack(spacing: 0) {
                Icon(name: icon, color: Palette.accent, size: 26)
                Spacer(minLength: 0)
                if locked {
                    PremiumBadge()
                }
            }
            .frame(minHeight: 28)
            Styled(L(title), .subtitle).padding(.top, 12)
            Styled(value, .body, Palette.textSecondary).lineLimit(2).padding(.top, 1)
        }
    }

    private func more(_ hasRoles: Bool) -> some View {
        RowGroup {
            ListRow(icon: "ic_video", title: L("film_title"), value: L("film_detail"), action: model.rehearsal.film,
                    trailing: { PremiumMark() })
            if EnsembleController.available, hasRoles, let id = model.session.scriptId {
                RowDivider()
                if id.hasPrefix(EnsembleRules.localPrefix) {
                    ListRow(icon: "ic_people", title: L("ensemble_title"), value: L("text_team_open_detail"), action: {
                        model.home.openEnsemble(group: String(id.dropFirst(EnsembleRules.localPrefix.count)))
                    })
                } else {
                    ListRow(icon: "ic_people", title: L("share_team_title"), value: L("share_team_detail"),
                            action: { model.home.openEnsemble(share: id) })
                }
            }
            RowDivider()
            ListRow(icon: "ic_book", title: L("read_script"), value: nil, action: { model.show(.reader) })
        }
    }
}

/// The end of a Premium feature's row: an arrow with Premium, its badge without.
struct PremiumMark: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        if model.subscription.premium {
            Icon(name: "ic_chevron_right", color: Palette.textTertiary, size: 22)
        } else {
            PremiumBadge()
        }
    }
}

/// Continue where the last rehearsal of this text stopped.
struct ResumeCard: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        if let saved = model.rehearsal.savedPosition, let full = model.session.fullScene {
            let target = full.forSection(saved.section)
            let detail = resumeDetail(saved, target)
            Card(color: Palette.accentContainer, action: { model.rehearsal.resume(saved) }) {
                HStack(spacing: 0) {
                    IconTile(icon: "ic_play", tint: Palette.onAccent, background: Palette.accent, size: 44)
                    VStack(alignment: .leading, spacing: 0) {
                        Styled(L("resume_title"), .subtitle, Palette.onAccentContainer)
                        Styled(detail, .body, Palette.onAccentContainer).opacity(0.8).padding(.top, 2)
                        Text(target.lines[saved.position].text)
                            .font(.text(14))
                            .foregroundColor(Palette.onAccentContainer)
                            .opacity(0.7)
                            .lineLimit(2)
                            .padding(.top, 4)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.leading, 14)
                    Icon(name: "ic_chevron_right", color: Palette.onAccentContainer, size: 22)
                }
            }
            .padding(.top, 12)
        }
    }

    private func resumeDetail(_ saved: SavedPosition, _ target: ScriptScene) -> String {
        var detail = L("line_progress", saved.position + 1, target.lines.count)
        if saved.section >= 0 {
            detail += " · " + model.session.sectionTitle(saved.section)
        }
        if model.session.category.hasRoles && saved.mode == .practice && target.roles.contains(saved.role) {
            detail += " · " + model.session.properName(saved.role)
        }
        return detail
    }
}

/// The whole scene as a manuscript.
struct ReaderScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: model.session.scriptTitle, navigate: { model.show(.setup) }) }) {
            Text(transcript)
                .lineSpacing(5)
                .textSelection(.enabled)
                .padding(.top, 8)
        }
    }

    private var transcript: AttributedString {
        var text = AttributedString()
        var previousSection = ""
        for line in model.session.scene.lines {
            if !line.section.isEmpty && line.section != previousSection {
                if !text.characters.isEmpty {
                    text += AttributedString("\n")
                }
                var heading = AttributedString(line.section + "\n\n")
                heading.font = .app(14, .medium)
                heading.foregroundColor = Palette.textTertiary
                text += heading
                previousSection = line.section
            }
            for note in line.notes {
                var direction = AttributedString(note + "\n")
                direction.font = .text(19, .italic)
                direction.foregroundColor = Palette.textTertiary
                text += direction
            }
            if model.session.category.hasRoles {
                var who = AttributedString(model.session.properName(line.role) + "\n")
                who.font = .app(14, .medium)
                who.foregroundColor = line.role == model.session.role ? Palette.accent : Palette.violet
                text += who
            }
            var spoken = AttributedString(line.text + "\n\n")
            spoken.font = .text(19)
            spoken.foregroundColor = Palette.text
            text += spoken
        }
        return text
    }
}

/// The rehearsal: one line at a time like the words of a song, partner lines read aloud.
struct RehearsalScreen: View {
    @EnvironmentObject var model: AppViewModel
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        Group {
            if model.rehearsal.position >= model.session.scene.lines.count {
                CompletedView(total: model.session.scene.lines.count)
            } else {
                running
            }
        }
        .onAppear(perform: model.updateIdleTimer)
    }

    private var running: some View {
        let position = model.rehearsal.position
        let total = model.session.scene.lines.count
        let line = model.session.scene.lines[position]
        let myTurn = model.rehearsal.isMyTurn
        return ScreenFrame(bar: { header(line, myTurn: myTurn) }, middle: true, scrollKey: position,
                           background: Palette.stage, content: {
            LineStage(line: line, myTurn: myTurn, before: position > 0 ? model.session.scene.lines[position - 1].text : nil,
                      after: position + 1 < total ? model.session.scene.lines[position + 1] : nil)
                .padding(.horizontal, 4)
        }, footer: { controls(line, myTurn: myTurn) })
    }

    private func header(_ line: ScriptScene.Line, myTurn: Bool) -> some View {
        let position = model.rehearsal.position
        let total = model.session.scene.lines.count
        let title = model.rehearsal.reviewBase != nil ? L("done_struggled_title")
            : model.session.hasNamedSections && model.session.sectionIndex >= 0 ? model.session.currentSectionTitle
            : model.session.scriptTitle
        let name = model.session.properName(line.role)
        let status = model.session.category.hasRoles ? L(myTurn ? "turn_mine" : "turn_partner", name)
            : L(myTurn ? "solo_your_turn" : "turn_reading")
        return VStack(alignment: .leading, spacing: 0) {
            TopBar(icon: "ic_close", title: title, navigate: { model.show(.setup) }) {
                Text(L("line_progress", position + 1, total))
                    .font(.app(15, .bold))
                    .foregroundColor(Palette.text)
                    .padding(.leading, 8)
                    .padding(.trailing, 12)
                    .accessibilityLabel(L("line_counter", position + 1, total))
            }
            ProgressLine(done: position, total: total, height: 6).padding(.horizontal, 20)
            Text(status)
                .font(.app(22, .bold))
                .foregroundColor(myTurn ? Palette.accent : Palette.violet)
                .fixedSize(horizontal: false, vertical: true)
                .padding(EdgeInsets(top: 18, leading: 24, bottom: 6, trailing: 24))
        }
    }

    private func controls(_ line: ScriptScene.Line, myTurn: Bool) -> some View {
        let listens = myTurn && model.rehearsal.handsFreeEnabled
        let paused = model.rehearsal.listeningPaused
        let reading = model.rehearsal.activeUtterance != nil
        let meter = model.rehearsal.meter
        let first = model.rehearsal.position == 0
        return VStack(spacing: 0) {
            WaveView(activity: myTurn ? (listens && !paused ? .listening : .waiting) : reading ? .reading : .still,
                     color: myTurn ? Palette.accent : Palette.violet,
                     level: { myTurn ? meter.microphoneNow : meter.level })
                .frame(height: 68)
                .padding(EdgeInsets(top: 4, leading: 8, bottom: 6, trailing: 8))
            Text(listens ? model.rehearsal.listeningText : myTurn ? L("speak_then_continue") : model.rehearsal.speechMessage)
                .font(.app(15))
                .foregroundColor(Palette.textSecondary)
                .multilineTextAlignment(.center)
                .lineLimit(3)
                .truncationMode(.head)
                .frame(maxWidth: .infinity)
            if listens && paused {
                MemoButton(L("listen_again"), icon: "ic_mic", kind: .text, height: 48, action: model.rehearsal.listenIfNeeded)
            }
            // A long wait for the actor's next line: jump to three lines before it to hear the cues.
            // Listening, too: the app reads every part, and the actor's own lines come up in their turn.
            let away = model.rehearsal.linesToTurn
            if away > 3 {
                MemoButton(P("jump_to_turn", away), kind: .text, height: 48, action: model.rehearsal.jumpToTurn)
            }
            tools(myTurn: myTurn, reading: reading).padding(.top, 12)
            HStack(spacing: 10) {
                IconButton(icon: "ic_previous", label: L("previous_line"), tint: first ? Palette.textTertiary : Palette.text,
                           background: Palette.surfaceHighest, size: 64, action: model.rehearsal.previousLine)
                    .opacity(first ? 0.5 : 1)
                    .disabled(first)
                MemoButton(L("next_line"), icon: "ic_next", kind: .primary, fill: true, height: 64) {
                    model.rehearsal.moveTo(model.rehearsal.position + 1, autoPlay: true)
                }
            }
            .padding(.top, 12)
        }
        .padding(EdgeInsets(top: 0, leading: 16, bottom: 12, trailing: 16))
        .frame(maxWidth: 680)
    }

    private func tools(myTurn: Bool, reading: Bool) -> some View {
        let practice = model.rehearsal.mode == .practice
        let visibility = model.rehearsal.lineVisibility
        return HStack(spacing: 8) {
            if practice {
                StageTool(icon: "ic_eye", title: L("tool_my_line"), value: RehearsalViewModel.visibilityName(visibility)) {
                    model.dialog = DialogItem(kind: .visibility)
                }
            }
            if myTurn {
                let covered = visibility != .full && !model.rehearsal.revealLine
                StageTool(icon: "ic_lightbulb", title: L("tool_hint"), value: L(covered ? "tool_hint_show" : "tool_hint_shown"),
                          enabled: covered, action: model.rehearsal.reveal)
            } else {
                StageTool(icon: reading ? "ic_stop" : "ic_play", title: L("tool_partner"),
                          value: L(reading ? "tool_partner_stop" : "tool_partner_again"),
                          enabled: reading || model.rehearsal.canPlay, action: model.rehearsal.togglePlay)
            }
            if practice {
                let on = model.rehearsal.handsFreeEnabled
                StageTool(icon: on ? "ic_mic" : "ic_mic_off", title: L("tool_hands_free"), value: L(on ? "tool_on" : "tool_off"),
                          action: model.rehearsal.toggleHandsFree)
            } else {
                StageTool(icon: "ic_list", title: L("edit_lines_tab"),
                          value: L("line_progress", model.rehearsal.position + 1, model.session.scene.lines.count)) {
                    model.dialog = DialogItem(kind: .overview)
                }
            }
            StageTool(icon: "ic_settings", title: L("tool_tools"), value: L("tool_tools_detail")) {
                model.dialog = DialogItem(kind: .tools)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

/// A tool of the rehearsal: what it is and how it is set.
struct StageTool: View {
    let icon: String
    let title: String
    let value: String
    var enabled = true
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        Button(action: action) {
            VStack(spacing: 1) {
                Icon(name: icon, size: 24).padding(.bottom, 2)
                Text(title).font(.app(13, .bold)).foregroundColor(Palette.text)
                Text(value).font(.app(13)).foregroundColor(Palette.textSecondary)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.75)
            .padding(.horizontal, 3)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, minHeight: 80, maxHeight: .infinity)
            .background(shape.fill(Palette.surfaceHigh))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.5)
        .accessibilityLabel(title + ", " + value)
    }
}

/// The current line, large, with the one before and after it. It comes up from below like the next
/// line of a song, and its words light up as they are read.
struct LineStage: View {
    @EnvironmentObject var model: AppViewModel
    let line: ScriptScene.Line
    let myTurn: Bool
    let before: String?
    let after: ScriptScene.Line?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var arrived = false

    var body: some View {
        let visibility = model.rehearsal.lineVisibility
        let shown = myTurn && !model.rehearsal.revealLine ? visibility.visibleText(line.text) : line.text
        // Long lines are set smaller, so more of them is in view at once.
        let size: CGFloat = shown.isEmpty ? 24 : shown.count > 400 ? 22 : shown.count > 160 ? 26 : 32
        VStack(alignment: .leading, spacing: 22) {
            if let before {
                side(before)
            }
            VStack(alignment: .leading, spacing: 6) {
                if !line.notes.isEmpty {
                    Serif(line.notes.joined(separator: "\n"), 17, Palette.textSecondary, .italic)
                }
                if !myTurn && model.rehearsal.activeUtterance != nil {
                    SungText(text: line.text, size: size, meter: model.rehearsal.meter)
                } else {
                    Serif(shown.isEmpty ? L("line_hidden") : shown, size, shown.isEmpty ? Palette.textTertiary : Palette.text,
                          .medium, spacing: size * 0.1)
                }
            }
            if let after {
                let mineNext = model.rehearsal.mode == .practice && after.role == model.session.role
                side(mineNext && visibility != .full ? L("line_yours") : after.text)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .offset(y: arrived || reduceMotion ? 0 : 46)
        .opacity(arrived || reduceMotion ? 1 : 0.2)
        .onAppear {
            withAnimation(.easeOut(duration: 0.38)) {
                arrived = true
            }
        }
    }

    private func side(_ text: String) -> some View {
        Serif(text, 17, Palette.textTertiary).lineLimit(3)
    }
}

/// A line whose words light up while they are read.
struct SungText: View {
    let text: String
    let size: CGFloat
    let meter: SpeechMeter

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.05)) { _ in
            let line = text as NSString
            let heard = min(line.length, meter.heard)
            (Text(line.substring(to: heard)).foregroundColor(Palette.text)
                + Text(line.substring(from: heard)).foregroundColor(Palette.text.opacity(0.4)))
                .font(.text(size, .medium))
                .lineSpacing(size * 0.1)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(text)
    }
}

/// The end of a rehearsal: how it went, the lines to look at again and what could come next.
struct CompletedView: View {
    @EnvironmentObject var model: AppViewModel
    let total: Int

    var body: some View {
        let practised = model.rehearsal.mode == .practice && total > 0
        let struggled = practised ? model.rehearsal.struggledLines : []
        ScreenFrame(bar: { TopBar(icon: "ic_close", title: nil, navigate: { model.show(.setup) }) }, content: {
            Text(L(model.session.category.hasRoles ? "done_title" : "done_title_solo"))
                .font(.app(40, .bold))
                .foregroundColor(Palette.text)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 12)
            Styled(!practised ? L("completed_detail", total) : struggled.isEmpty ? L("results_clean")
                : L("done_struggled", struggled.count, total), .title, Palette.textSecondary)
                .padding(.top, 8)
            if !struggled.isEmpty {
                struggledLines(struggled).padding(.top, 28)
            }
            Styled(L("done_next"), .subtitle).padding(.top, 28)
            next(practised: practised, struggled: struggled).padding(.top, 12)
        }, footer: {
            FooterBar {
                if struggled.isEmpty {
                    MemoButton(L("restart"), icon: "ic_replay", kind: .primary, fill: true, height: 56,
                               action: model.rehearsal.restart)
                } else {
                    MemoButton(struggled.count == 1 ? L("results_practice_one") : L("results_practice", struggled.count),
                               icon: "ic_play", kind: .primary, fill: true, height: 56) {
                        if model.subscription.premium {
                            model.rehearsal.startReview(struggled)
                        } else {
                            model.subscription.showPaywall("premium_review")
                        }
                    }
                }
                MemoButton(L("finish_today"), kind: .text, fill: true, action: model.returnToLibrary).padding(.top, 4)
            }
        })
    }

    private func struggledLines(_ struggled: [Int]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Styled(L("done_struggled_title"), .subtitle)
                Spacer()
                if !model.subscription.premium {
                    PremiumBadge()
                }
            }
            if model.subscription.premium {
                ForEach(struggled.prefix(6), id: \.self) { index in
                    Card(padding: EdgeInsets(top: 16, leading: 18, bottom: 16, trailing: 18)) {
                        Serif(model.session.scene.lines[index].text, 20).lineLimit(3)
                        Styled(reasons(index), .body, Palette.onAccentContainer).padding(.top, 4)
                    }
                }
            } else {
                Card(action: { model.subscription.showPaywall("premium_review") }) {
                    Styled(L("premium_review_description"), .body, Palette.textSecondary).multilineTextAlignment(.leading)
                }
            }
        }
    }

    private func reasons(_ index: Int) -> String {
        [model.rehearsal.revealedLines.contains(index) ? L("reason_hint_long") : nil,
         model.rehearsal.retriedLines.contains(index) ? L("reason_retry_long") : nil,
         model.rehearsal.missedLines.contains(index) ? L("reason_missed_long") : nil]
            .compactMap { $0 }.joined(separator: " · ")
    }

    private func next(practised: Bool, struggled: [Int]) -> some View {
        RowGroup {
            if practised, let harder {
                ListRow(icon: "ic_eye", title: L("done_harder"), value: L(harder == .hint ? "done_harder_word"
                    : harder == .initials ? "done_harder_letters" : "done_harder_none"), action: {
                    model.rehearsal.setVisibility(harder)
                    model.rehearsal.restart()
                })
                RowDivider()
            }
            ListRow(icon: "ic_video", title: L("film_title"), value: L("done_film_detail"), action: model.rehearsal.film,
                    trailing: { PremiumMark() })
            if !struggled.isEmpty {
                RowDivider()
                ListRow(icon: "ic_replay", title: L("restart"), value: nil, action: model.rehearsal.restart)
            }
            if total > 0 {
                RowDivider()
                ListRow(icon: "ic_previous", title: L("previous_line"), value: nil, action: {
                    model.rehearsal.moveTo(model.rehearsal.position - 1, autoPlay: false)
                })
            }
        }
    }

    /// The same run with less of the actor's lines to see; nil when they are hidden already.
    private var harder: LineVisibility? {
        let levels = LineVisibility.allCases
        guard let index = levels.firstIndex(of: model.rehearsal.lineVisibility), index + 1 < levels.count else {
            return nil
        }
        return levels[index + 1]
    }
}

/// Who reads the other parts, and how each of them sounds.
struct VoicesScreen: View {
    @EnvironmentObject var model: AppViewModel
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        // One voice reads the lines, so only its choices are shown: studio, AI or device voices.
        let hasRoles = model.session.category.hasRoles
        let studioCast = model.cast.studioCastShown && hasRoles
        let ai = !studioCast && model.cast.useAiVoice
        let checking = model.cast.castCheck && studioCast
        let free = !model.subscription.premium && !studioCast
        ScreenFrame(bar: {
            TopBar(icon: "ic_back", title: L("voices_title"), navigate: { model.show(.setup) }) {
                if hasRoles && !free {
                    BarAction(icon: "ic_replay", label: "cast_auto", action: model.cast.resetCast)
                }
            }
        }, content: {
            if checking {
                Card(color: Palette.accentContainer) {
                    Styled(L("cast_check_title"), .subtitle, Palette.onAccentContainer)
                    Styled(L(model.studio.guessingCast ? "cast_check_guessing" : "cast_check_body"), .body,
                           Palette.onAccentContainer).padding(.top, 4)
                }
            } else {
                engines(studioCast ? .studio : ai || model.cast.voiceEngine == .ai ? .ai : .device, hasRoles: hasRoles)
                VoiceRows()
            }
            if hasRoles {
                if free {
                    // The free plan reads every character with the same device voice.
                    RowGroup {
                        ListRow(icon: "ic_people", title: L("cast_title"), value: L("cast_value"),
                                action: { model.subscription.showPaywall("cast_title") }, trailing: { PremiumBadge() })
                    }
                    .padding(.top, 28)
                } else {
                    characters(studio: studioCast, ai: ai)
                }
            }
        }, footer: {
            FooterBar {
                if checking {
                    MemoButton(L("cast_check_confirm"), icon: "ic_check", kind: .primary, fill: true, height: 56,
                               action: model.studio.confirmCastAndPrepare)
                        .disabled(model.studio.guessingCast)
                        .opacity(model.studio.guessingCast ? 0.5 : 1)
                } else {
                    MemoButton(L("tools_done"), icon: "ic_check", kind: .primary, fill: true, height: 56) { model.show(.setup) }
                }
            }
        })
    }

    @ViewBuilder private func engines(_ selected: VoiceEngine, hasRoles: Bool) -> some View {
        Styled(L("voices_who"), .subtitle)
        VStack(spacing: 10) {
            engine(.device, "voice_engine_device", "voice_engine_device_detail", selected, locked: false)
            engine(.ai, "ai_voice_title", "voice_engine_ai_detail", selected, locked: !model.subscription.premium)
            if hasRoles {
                engine(.studio, "studio_title", "voice_engine_studio_detail", selected,
                       locked: !model.subscription.premium && model.session.scriptId != nil)
            }
        }
        .padding(.top, 12)
    }

    private func engine(_ engine: VoiceEngine, _ title: String, _ detail: String, _ selected: VoiceEngine,
                        locked: Bool) -> some View {
        PickCard(name: L(title), detail: L(detail), on: engine == selected) { model.cast.pickVoiceEngine(engine) }
            .overlay(alignment: .topTrailing) {
                if locked {
                    PremiumBadge().padding(14).allowsHitTesting(false)
                }
            }
    }

    @ViewBuilder private func characters(studio: Bool, ai: Bool) -> some View {
        SectionLabel(key: "cast_title")
        if !studio && !ai && !model.settings.deviceVoiceAvailable(model.session.language) {
            Styled(L("speech_unavailable"), .bodyLarge).padding(.top, 12)
        } else {
            let cast = model.cast.currentCast()
            ForEach(model.session.fullScene?.roles ?? [], id: \.self) { character in
                if let part = cast[character] {
                    card(character, part, ai: ai, studio: studio).padding(.top, 12)
                }
            }
        }
    }

    private func card(_ character: String, _ part: VoiceCast.Part, ai: Bool, studio: Bool) -> some View {
        let name = model.session.properName(character)
        let voice = studio ? model.cast.studioVoiceLabel(part.speaker)
            : ai ? model.cast.aiVoiceName(part.speaker) + " · " + model.cast.aiVoiceGender(part.speaker) + " · "
                + model.cast.aiVoiceTrait(part.speaker)
            : model.cast.voiceLabel(part.voice)
        return Card {
            HStack(spacing: 14) {
                IconButton(icon: "ic_play", label: L("cast_preview", name), tint: Palette.onAccentContainer,
                           background: Palette.accentContainer, size: 52) { model.cast.previewCharacter(character) }
                VStack(alignment: .leading, spacing: 0) {
                    Styled(character == model.session.role ? name + " · " + L("cast_you") : name, .title)
                    Styled(voice, .body, Palette.textSecondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                MemoButton(L("voice_change"), kind: .text) {
                    if studio {
                        model.cast.chooseStudioVoice(character)
                    } else {
                        model.cast.chooseCharacterVoice(character)
                    }
                }
                .fixedSize()
                .accessibilityLabel(L("cast_voice_for", name))
            }
            // The director sets each line's pace, so studio voices have no tone or pace to choose.
            if !ai && !studio {
                options("cast_tone", ["tone_low", "tone_normal", "tone_high"],
                        VoiceCast.Tone.allCases.firstIndex(of: part.tone) ?? 1) { index in
                    var changed = part
                    changed.tone = VoiceCast.Tone.allCases[index]
                    model.cast.updateCast(character, changed)
                }
                .padding(.top, 14)
            }
            if !studio {
                options("cast_pace", ["pace_slow", "pace_normal", "pace_fast"],
                        VoiceCast.Pace.allCases.firstIndex(of: part.pace) ?? 1) { index in
                    var changed = part
                    changed.pace = VoiceCast.Pace.allCases[index]
                    model.cast.updateCast(character, changed)
                }
                .padding(.top, 12)
            }
        }
    }

    private func options(_ label: String, _ names: [String], _ selected: Int, pick: @escaping (Int) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Styled(L(label), .label, Palette.textSecondary)
            Segments(labels: names.map { L($0) }, selected: selected, track: Palette.background, pick: pick)
        }
    }
}

/// The AI voice's row: its download, or what went wrong with it.
struct AiVoiceRow: View {
    @EnvironmentObject var model: AppViewModel
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        if !NeuralVoiceController.isSupported {
            ListRow(icon: "ic_star", title: L("ai_voice_title"), value: L("ai_voice_unsupported"), action: nil)
        } else if !model.subscription.premium {
            ListRow(icon: "ic_star", title: L("ai_voice_title"), value: L("ai_voice_off"),
                    action: { model.subscription.showPaywall("ai_voice_title") }) { PremiumBadge() }
        } else {
            switch neural.state {
            case .notInstalled:
                ListRow(icon: "ic_star", title: L("ai_voice_title"), value: L("ai_voice_tap_download", model.cast.downloadMegabytes),
                        action: model.cast.confirmAiDownload) {
                    Chip(label: L("ai_voice_download_confirm"), foreground: Palette.onAccentContainer,
                         background: Palette.accentContainer)
                }
            case .downloading:
                DownloadProgress()
            case .failed:
                ListRow(icon: "ic_star", title: L("ai_voice_failed"),
                        value: L("ai_voice_failed_detail", neural.lastError) + "\n" + L("ai_voice_retry"),
                        action: neural.retry)
            default:
                ListRow(icon: "ic_star", title: L("ai_voice_title"), value: L("ai_voice_on"), action: model.cast.chooseVoiceEngine)
            }
        }
    }
}

/// What the chosen voice needs here: the AI voice's download, or preparing the studio's lines.
struct VoiceRows: View {
    @EnvironmentObject var model: AppViewModel
    @ObservedObject var studio = StudioVoicesController.shared
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        if model.subscription.premium {
            if model.cast.voiceEngine == .ai && NeuralVoiceController.isSupported
                && ![.installed, .loading, .ready].contains(neural.state) {
                RowGroup { AiVoiceRow() }.padding(.top, 12)
            } else if model.cast.voiceEngine == .studio && model.session.category.hasRoles {
                studioRows.padding(.top, 12)
            }
        }
    }

    @ViewBuilder private var studioRows: some View {
        let total = model.studio.studioTotal
        let done = model.studio.studioReady
        // Only this scene's own preparation shows here; another scene's may run, or this one may wait.
        if model.studio.studioPreparingHere {
            RowGroup {
                if studio.stopping {
                    ListRow(icon: "ic_star", title: L("studio_title"), value: L("studio_stopping", done, total), action: nil)
                } else {
                    ListRow(icon: "ic_star", title: L("studio_title"), value: L("studio_progress", done, total), action: nil,
                            trailing: { MemoButton(L("studio_stop"), kind: .text) { studio.cancel() } })
                }
            }
        } else if model.studio.studioWaitingHere {
            RowGroup { ListRow(icon: "ic_star", title: L("studio_title"), value: L("studio_waiting"), action: nil) }
        } else {
            // Lines whose answer could not be used twice wait for the actor (Director's notes) instead
            // of being tried again by every Prepare.
            let blocked = model.studio.studioBlocked
            let notes = done > 0 || blocked > 0
            let left = done + blocked < total
            if notes || left {
                RowGroup {
                    if notes {
                        ListRow(icon: "ic_list", title: L("notes_title"),
                                value: blocked > 0 ? P("studio_blocked", blocked) : L("notes_value"),
                                action: { model.show(.notes) })
                    }
                    if notes && left {
                        RowDivider()
                    }
                    if left {
                        VStack(alignment: .leading, spacing: 4) {
                            Styled(done == 0 ? L("studio_none") : L("studio_ready", done, total), .body, Palette.textSecondary)
                            Styled(L("studio_allowance"), .caption, Palette.textTertiary)
                            MemoButton(L("studio_prepare"), icon: "ic_star", kind: .primary, fill: true, height: 52,
                                       action: model.studio.startStudio)
                                .padding(.top, 8)
                        }
                        .padding(EdgeInsets(top: 14, leading: 18, bottom: 16, trailing: 18))
                    }
                }
            }
        }
    }
}

/// Every line of the scene with what the director decided and how its voice was made.
struct NotesScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        ScreenFrame(bar: {
            TopBar(icon: "ic_back", title: L("notes_title"), navigate: { model.show(.setup) }) {
                ShareLink(item: model.studio.notesText) {
                    Icon(name: "ic_share", color: Palette.textSecondary, size: 24).frame(width: 48, height: 48)
                }
                .accessibilityLabel(L("notes_share"))
            }
        }, content: {
            Styled(L("notes_intro"), .body, Palette.textSecondary).padding(.top, 8)
            Card(color: Palette.accentContainer,
                 padding: EdgeInsets(top: 12, leading: 16, bottom: 14, trailing: 16)) {
                Styled(L("notes_reading"), .subtitle, Palette.onAccentContainer)
                Styled(model.studio.readingText, .caption, Palette.onAccentContainer).padding(.top, 6).textSelection(.enabled)
            }
            .padding(.top, 10)
            ForEach(Array(model.session.scene.lines.enumerated()), id: \.offset) { _, line in
                Card(padding: EdgeInsets(top: 12, leading: 16, bottom: 14, trailing: 16)) {
                    Styled(model.session.properName(line.role), .label, Palette.accent)
                    Serif(line.text, 17).padding(.top, 2)
                    Styled(model.studio.noteText(line), .caption, Palette.textSecondary).padding(.top, 8)
                        .textSelection(.enabled)
                    if model.subscription.premium && model.studio.studioAudio(line) != nil {
                        MemoButton(L("fix_action"), icon: "ic_edit", kind: .text) { model.studio.openFix(line) }
                            .padding(.top, 4)
                    }
                    if let failed = model.studioVoices.failure(line, model.session.language), model.studio.studioAudio(line) == nil {
                        Styled(L(failed ? "studio_failed_lasting" : "studio_failed_network"), .caption, Palette.accent)
                            .padding(.top, 8)
                        MemoButton(L("studio_retry"), icon: "ic_replay", kind: .text) { model.studio.retryStudioLine(line) }
                            .padding(.top, 4)
                    }
                }
                .padding(.top, 10)
            }
        }, footer: {
            if !model.studio.studioPreparingHere && !model.studio.studioWaitingHere {
                FooterBar {
                    MemoButton(L("notes_redirect"), icon: "ic_replay", kind: .tonal, fill: true, height: 56,
                               action: model.studio.confirmRedirect)
                }
            }
        })
    }
}

/// "Fix this line": quick wishes, the actor's own words and a word said another way; then the new take
/// plays and the actor keeps it or keeps the old one.
struct FixSheet: View {
    @EnvironmentObject var model: AppViewModel
    @State private var chosen: Set<String> = []
    @State private var request = ""
    @State private var word = ""
    @State private var say = ""

    var body: some View {
        if let line = model.studio.fixingLine {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Styled(L("fix_title"), .title)
                    Styled(line.role + ": " + line.text, .body)
                    if let take = model.studio.fixTake {
                        Styled(L("fix_ready_title"), .subtitle, Palette.accent)
                        Styled(L("fix_now", model.studio.currentReading(take.note)), .caption, Palette.textSecondary)
                        MemoButton(L("fix_listen"), icon: "ic_play", kind: .tonal, fill: true, action: model.studio.playTake)
                        MemoButton(L("fix_keep"), kind: .primary, fill: true, action: model.studio.keepTake)
                        MemoButton(L("fix_revert"), kind: .text, fill: true, action: model.studio.closeFix)
                    } else if model.studio.fixWorking {
                        HStack(spacing: 10) {
                            ProgressView()
                            Styled(L("fix_working"), .body, Palette.textSecondary)
                        }
                    } else {
                        let reading = model.studio.currentReading(model.studioVoices.noteOf(line, model.session.language))
                        if !reading.isEmpty {
                            Styled(L("fix_now", reading), .caption, Palette.textSecondary)
                        }
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                            ForEach(StudioViewModel.fixWishes, id: \.self) { wish in
                                let on = chosen.contains(wish)
                                Button {
                                    if on { chosen.remove(wish) } else { chosen.insert(wish) }
                                } label: {
                                    Text(L("fix_" + wish)).font(.app(14, .medium))
                                        .foregroundColor(on ? Palette.onAccent : Palette.textSecondary)
                                        .frame(maxWidth: .infinity, minHeight: 38)
                                        .background(Capsule().fill(on ? Palette.accent : Palette.surfaceHigh))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        MemoField(hint: L("fix_request_hint"), text: $request, multiline: true, raised: true)
                        HStack(alignment: .top, spacing: 8) {
                            MemoField(hint: L("fix_word_hint"), text: $word, raised: true)
                            MemoField(hint: L("fix_say_hint"), text: $say, raised: true)
                        }
                        Styled(L("fix_tries", model.studioVoices.fixesLeft(line, model.session.language)), .caption, Palette.textTertiary)
                        MemoButton(L("fix_go"), kind: .primary, fill: true) {
                            model.studio.makeTake(wishes: StudioViewModel.fixWishes.filter { chosen.contains($0) },
                                           request: request.trimmingCharacters(in: .whitespacesAndNewlines),
                                           word: word.trimmingCharacters(in: .whitespaces),
                                           say: say.trimmingCharacters(in: .whitespaces))
                        }
                        MemoButton(L("cancel"), kind: .text, fill: true, action: model.studio.closeFix)
                    }
                }
                .padding(20)
            }
            .background(Palette.surface.ignoresSafeArea())
        }
    }
}
