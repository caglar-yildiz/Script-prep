import MemoCore
import SwiftUI

/// The ready plays, scenes and monologues: searched and filtered in one list for each.
struct ReadyListScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let ready = model.ready
        TabScreen(tab: .ready, header: { header }) {
            if ready.texts == nil {
                ReadyWaiting(failed: ready.failed, retry: ready.refresh)
            } else {
                FlowLayout(spacing: 8) {
                    ForEach(ReadyTexts.Filter.of(ready.kind), id: \.self) { filter in
                        ChoiceChip(label: L(Self.name(filter)), on: ready.filters[ready.kind] == filter) { ready.toggle(filter) }
                    }
                }
                results.padding(.top, 14)
            }
        }
        .onAppear {
            if ready.texts == nil {
                ready.refresh()
            }
        }
    }

    private var header: some View {
        let ready = model.ready
        return VStack(spacing: 0) {
            HStack(spacing: 8) {
                Styled(L("tab_ready"), .display).frame(maxWidth: .infinity, alignment: .leading)
                Button(action: ready.chooseLanguage) {
                    HStack(spacing: 6) {
                        Icon(name: "ic_translate", color: Palette.textSecondary, size: 16)
                        Text(L(ready.language.labelKey)).font(.app(13, .medium)).foregroundColor(Palette.textSecondary)
                    }
                    .padding(.horizontal, 12)
                    .frame(minHeight: 40)
                    .background(Capsule().fill(Palette.surfaceHigh))
                    .contentShape(Capsule())
                }
                .buttonStyle(PressStyle(shape: ErasedShape(Capsule())))
                .accessibilityLabel(L("ready_language") + ": " + L(ready.language.labelKey))
            }
            if let counts = ready.counts {
                Segments(labels: ReadyTexts.Kind.allCases.map(ReadyViewModel.kindName), counts: counts,
                         selected: ReadyTexts.Kind.allCases.firstIndex(of: ready.kind) ?? 0) {
                    ready.pick(ReadyTexts.Kind.allCases[$0])
                }
                .padding(.top, 14)
                search.padding(.top, 12)
            }
        }
        .padding(EdgeInsets(top: 14, leading: 20, bottom: 8, trailing: 20))
    }

    private var search: some View {
        HStack(spacing: 10) {
            Icon(name: "ic_search", color: Palette.textSecondary, size: 22)
            TextField(L("ready_search_" + model.ready.kind.rawValue.lowercased()),
                      text: Binding(get: { model.ready.query }, set: { model.ready.query = $0 }))
                .font(.app(16))
                .foregroundColor(Palette.text)
                .autocorrectionDisabled()
                .submitLabel(.search)
            if !model.ready.query.isEmpty {
                IconButton(icon: "ic_close", label: L("clear_text"), tint: Palette.textSecondary, size: 44) {
                    model.ready.query = ""
                }
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, 8)
        .frame(minHeight: 48)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Palette.surfaceHigh))
    }

    @ViewBuilder private var results: some View {
        let ready = model.ready
        let filter = ready.filters[ready.kind]
        switch ready.kind {
        case .plays:
            let plays = ready.texts?.plays(ready.query, filter) ?? []
            list("ready_play_count", plays) { play in
                ReadyRow(play: play, title: play.title, by: play.author, detail: play.tags.prefix(3).joined(separator: " · ")) {
                    ready.open(play)
                }
            }
        case .scenes:
            let scenes = ready.texts?.scenes(ready.query, filter) ?? []
            list("ready_scene_count", scenes) { scene in
                ReadyRow(play: nil, title: scene.title, by: scene.by, detail: scene.meta) { ready.open(scene) }
            }
        case .monologues:
            let monologues = ready.texts?.monologues(ready.query, filter) ?? []
            list("ready_monologue_count", monologues) { monologue in
                ReadyRow(play: nil, title: monologue.quote, by: monologue.by, detail: monologue.tags.joined(separator: " · ")) {
                    ready.open(monologue)
                }
            }
        }
    }

    @ViewBuilder private func list<Item: Identifiable, Row: View>(_ count: String, _ items: [Item],
                                                                  @ViewBuilder row: @escaping (Item) -> Row) -> some View {
        if items.isEmpty {
            Styled(L("ready_none"), .bodyLarge, Palette.textSecondary).padding(.top, 12)
            MemoButton(L("ready_clear"), kind: .tonal, action: model.ready.clearSearch).padding(.top, 16)
        } else {
            Styled(P(count, items.count), .body, Palette.textSecondary).padding(.bottom, 8)
            LazyVStack(alignment: .leading, spacing: 0) {
                ForEach(items) { item in
                    RowDivider()
                    row(item)
                }
            }
        }
    }

    static func name(_ filter: ReadyTexts.Filter) -> String {
        switch filter {
        case .comedy: return "ready_comedy"
        case .drama: return "ready_drama"
        case .tragedy: return "ready_tragedy"
        case .short: return "ready_short"
        case .fewActors: return "ready_few_actors"
        case .mixed: return "ready_mixed"
        case .men: return "ready_men"
        case .women: return "ready_women"
        case .forWoman: return "ready_for_woman"
        case .forMan: return "ready_for_man"
        }
    }
}

/// In place of what is still being downloaded: a turning circle, or why it did not work and a way to try again.
struct ReadyWaiting: View {
    let failed: Bool
    let retry: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            if !failed {
                ProgressView().tint(Palette.accent).scaleEffect(1.4)
            }
            Styled(L(failed ? "ready_failed" : "ready_loading"), .bodyLarge, Palette.textSecondary)
                .multilineTextAlignment(.center)
            if failed {
                MemoButton(L("billing_retry"), icon: "ic_replay", kind: .tonal, action: retry)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 48)
    }
}

struct ReadyRow: View {
    let play: ReadyTexts.Play?
    let title: String
    let by: String
    let detail: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                if let play {
                    CoverView(play).frame(width: 54, height: 72)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Serif(title, 19, Palette.text, .medium, spacing: 0).lineLimit(3)
                    Text(ReadyViewModel.credit(by)).font(.app(14)).foregroundColor(Palette.textSecondary).lineLimit(2)
                    Text(detail).font(.app(14)).foregroundColor(Palette.violet)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                Icon(name: "ic_chevron_right", color: Palette.textSecondary, size: 22)
            }
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(shape: ErasedShape(RoundedRectangle(cornerRadius: 12, style: .continuous)),
                                tint: Color.white.opacity(0.12)))
    }
}

/// A heading that opens and closes what is under it.
struct Accordion<Content: View>: View {
    let title: String
    var more = ""
    let open: Bool
    let toggle: () -> Void
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            RowDivider()
            Button(action: toggle) {
                HStack(spacing: 8) {
                    (Text(title).foregroundColor(Palette.text) + Text(more).foregroundColor(Palette.textSecondary))
                        .font(.app(17, .medium))
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Icon(name: open ? "ic_close" : "ic_add", color: Palette.accent, size: 22)
                }
                .frame(minHeight: 54)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(open ? .isSelected : [])
            if open {
                content()
            }
        }
    }
}

/// One play: what it is about, good places to start and all of its scenes.
struct ReadyPlayScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: nil, navigate: model.back) }, content: {
            if let play = model.ready.play {
                page(play)
            }
        }, footer: {
            if let play = model.ready.play {
                FooterBar {
                    HStack(spacing: 10) {
                        MemoButton(L("ready_add"), kind: .tonal, height: 56, action: model.ready.add)
                        MemoButton(L("ready_pick_role"), icon: "ic_person", kind: .primary, fill: true, height: 56) {
                            model.ready.pickRole(in: play.firstSection)
                        }
                    }
                }
            }
        })
        // Most people go on to a role, so its text is on the way while they read about the play.
        .onAppear(perform: model.ready.loadText)
    }

    @ViewBuilder private func page(_ play: ReadyTexts.Play) -> some View {
        HStack(spacing: 18) {
            CoverView(play).frame(width: 108, height: 144)
            VStack(alignment: .leading, spacing: 6) {
                Serif(play.title, play.title.count > 18 ? 26 : 34, Palette.text, .medium, spacing: 0)
                Styled(play.author, .body, Palette.textSecondary)
                Styled(play.tags.joined(separator: " · "), .label, Palette.violet)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        Styled(play.lead, .bodyLarge, Palette.textSecondary).lineSpacing(4).padding(.top, 20)

        if !play.picks.isEmpty {
            Styled(L("ready_start_here"), .subtitle).padding(.top, 24)
            RowGroup {
                ForEach(Array(play.picks.enumerated()), id: \.offset) { index, pick in
                    if index > 0 {
                        RowDivider()
                    }
                    ListRow(icon: nil, title: pick.title, value: pick.meta, action: { model.ready.open(pick) })
                }
            }
            .padding(.top, 10)
        }

        Styled(L("ready_all_scenes"), .subtitle).padding(.top, 26)
        if play.actCount < 2 {
            sections(play, Array(play.sections.indices)).padding(.top, 10)
        } else {
            VStack(spacing: 0) {
                ForEach(1...play.actCount, id: \.self) { act in
                    let inside = play.sections.indices.filter { play.sections[$0].act == act }
                    if !inside.isEmpty {
                        let open = model.ready.openAct == act
                        Accordion(title: ReadyViewModel.actName(play, act), more: " · " + P("ready_scene_count", inside.count),
                                  open: open, toggle: { model.ready.openAct = open ? -1 : act }) {
                            sections(play, inside).padding(.bottom, 12)
                        }
                    }
                }
                RowDivider()
            }
            .padding(.top, 10)
        }
        Styled(play.source, .caption, Palette.textTertiary).lineSpacing(3).padding(.top, 26)
    }

    private func sections(_ play: ReadyTexts.Play, _ indices: [Int]) -> some View {
        RowGroup {
            ForEach(indices, id: \.self) { index in
                let entry = play.sections[index]
                if index != indices.first {
                    RowDivider()
                }
                ListRow(icon: nil, title: ReadyViewModel.sectionName(entry),
                        value: entry.cast.map(model.ready.properName).joined(separator: ", "),
                        action: { model.ready.pickRole(in: index) })
            }
        }
    }
}

/// Which role is yours? One tap starts the scene with it.
struct ReadyRoleScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let ready = model.ready
        let roles = ready.roles
        let chosen = roles.contains { $0.name == ready.role } ? ready.role : roles.first?.name
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: nil, navigate: model.back) }, content: {
            Styled(L("role_question"), .display)
            Serif(ready.play?.title ?? ready.scene?.title ?? "", 18, Palette.onAccentContainer).padding(.top, 6)
            Styled(L("role_question_detail"), .bodyLarge, Palette.textSecondary).padding(.top, 4)
            if let play = ready.play, play.sections.count > 1 {
                RowGroup {
                    ValueRow(icon: "ic_list", title: L("ready_section"), value: ReadyViewModel.fullName(play, ready.section),
                             action: ready.chooseSection)
                }
                .padding(.top, 18)
            } else if let detail = ready.scene?.detail, !detail.isEmpty {
                Styled(detail, .body, Palette.textSecondary).padding(.top, 12)
            }
            if ready.hasText {
                VStack(spacing: 8) {
                    ForEach(roles, id: \.name) { entry in
                        PickCard(name: ready.properName(entry.name), detail: P("line_count", entry.lines),
                                 on: entry.name == chosen, beside: true) { ready.role = entry.name }
                    }
                }
                .padding(.top, 18)
            } else {
                ReadyWaiting(failed: ready.textFailed, retry: ready.loadText)
            }
        }, footer: {
            if ready.hasText {
                FooterBar {
                    MemoButton(L("practice_start"), icon: "ic_play", kind: .primary, fill: true, height: 56) {
                        ready.start(.practise, role: chosen)
                    }
                }
            }
        })
        .onAppear(perform: ready.loadText)
    }
}

/// A monologue with what someone needs to play it, and the ways to work on it.
struct ReadyMonologueScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: nil, navigate: model.back) }, content: {
            if let monologue = model.ready.monologue {
                page(monologue)
            }
        }, footer: {
            if let monologue = model.ready.monologue {
                FooterBar {
                    MemoButton(L(model.ready.savedPart(monologue) > 0 ? "memorize_continue" : "memorize_start"),
                               icon: "ic_play", kind: .primary, fill: true, height: 56) { model.ready.memorize(monologue) }
                    HStack(spacing: 10) {
                        MemoButton(L("listen_mode"), icon: "ic_headphones", kind: .tonal, fill: true) {
                            model.ready.start(.listen, monologue)
                        }
                        MemoButton(L("ready_camera"), icon: "ic_video", kind: .tonal, fill: true) {
                            model.ready.start(.film, monologue)
                        }
                    }
                    .padding(.top, 10)
                }
            }
        })
    }

    @ViewBuilder private func page(_ monologue: ReadyTexts.Monologue) -> some View {
        Serif(monologue.quote, 28, Palette.text, .medium, spacing: 1).padding(.top, 4)
        Styled(monologue.by, .bodyLarge, Palette.textSecondary).padding(.top, 8)
        Styled(monologue.tags.joined(separator: " · "), .label, Palette.violet).padding(.top, 6)
        Card(padding: EdgeInsets(top: 18, leading: 20, bottom: 20, trailing: 20)) {
            ForEach(Array(monologue.parts.enumerated()), id: \.offset) { index, part in
                if !part.name.isEmpty {
                    Styled(part.name, .overline, Palette.textTertiary).padding(.top, index == 0 ? 0 : 20)
                }
                Serif(part.lines.joined(separator: monologue.prose ? "\n\n" : "\n"), 18, Palette.text, spacing: 5)
                    .textSelection(.enabled)
                    .padding(.top, 6)
            }
        }
        .padding(.top, 20)
        VStack(spacing: 0) {
            note("happening", AttributedString(monologue.happening))
            note("how", Self.pairs(monologue.how, " "))
            note("words", Self.pairs(monologue.words, ": "))
            note("learn", AttributedString(monologue.learn.joined(separator: "\n\n")))
            note("source", AttributedString(monologue.source))
        }
        .padding(.top, 20)
    }

    @ViewBuilder private func note(_ key: String, _ body: AttributedString) -> some View {
        if !body.characters.isEmpty {
            let open = model.ready.openNote == key
            Accordion(title: L("ready_" + key), open: open, toggle: { model.ready.openNote = open ? nil : key }) {
                Text(body)
                    .font(.app(16))
                    .foregroundColor(Palette.textSecondary)
                    .lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.bottom, 18)
            }
        }
    }

    /// Pairs of a word and what it says, the word itself brighter.
    private static func pairs(_ pairs: [[String]], _ join: String) -> AttributedString {
        var text = AttributedString()
        for pair in pairs where pair.count > 1 {
            if !text.characters.isEmpty {
                text += AttributedString("\n\n")
            }
            var word = AttributedString(pair[0])
            word.foregroundColor = Palette.text
            text += word
            text += AttributedString(join + pair[1])
        }
        return text
    }
}

/// Learning a monologue part by part, with less and less of the text to see.
struct MemorizeScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        if let monologue = model.ready.monologue {
            let total = monologue.parts.count
            let part = min(model.ready.part, total)
            if part == total {
                finished(monologue, total)
            } else {
                learning(monologue, part, total)
            }
        } else {
            ScreenFrame(bar: { TopBar(icon: "ic_close", title: nil, navigate: model.back) }) { EmptyView() }
        }
    }

    private func bar(_ title: String, _ part: Int, _ total: Int) -> some View {
        TopBar(icon: "ic_close", title: title, navigate: model.back) {
            if part > 0 {
                BarAction(icon: "ic_previous", label: "record_previous_short") { model.ready.move(to: part - 1) }
            }
            Styled(L("line_progress", min(part + 1, total), total), .label, Palette.textSecondary)
                .padding(.leading, 8)
                .padding(.trailing, 12)
        }
    }

    private func finished(_ monologue: ReadyTexts.Monologue, _ total: Int) -> some View {
        ScreenFrame(bar: { bar(monologue.title, total, total) }, middle: true, scrollKey: total, content: {
            Text(L("memorize_done"))
                .font(.app(36, .bold))
                .foregroundColor(Palette.text)
                .fixedSize(horizontal: false, vertical: true)
            Styled(L("memorize_done_detail"), .bodyLarge, Palette.textSecondary).padding(.top, 8)
        }, footer: {
            FooterBar {
                MemoButton(L("memorize_harder"), icon: "ic_replay", kind: .primary, fill: true, height: 56,
                           action: model.ready.harder)
                MemoButton(L("finish_today"), kind: .text, fill: true, action: model.back).padding(.top, 4)
            }
        })
    }

    private func learning(_ monologue: ReadyTexts.Monologue, _ part: Int, _ total: Int) -> some View {
        let ready = model.ready
        let entry = monologue.parts[part]
        let text = entry.lines.map { ready.peek ? $0 : ready.visibility.visibleText($0) }
            .joined(separator: monologue.prose ? "\n\n" : "\n")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return ScreenFrame(bar: {
            VStack(alignment: .leading, spacing: 8) {
                bar(entry.name.isEmpty ? monologue.title : entry.name, part, total)
                Group {
                    Styled(L("how_much_shows"), .body, Palette.textSecondary)
                    Segments(labels: RehearsalViewModel.visibilityNames,
                             selected: LineVisibility.allCases.firstIndex(of: ready.visibility) ?? 0) {
                        ready.visibility = LineVisibility.allCases[$0]
                        ready.peek = false
                    }
                }
                .padding(.horizontal, 20)
            }
            .padding(.bottom, 8)
        }, middle: true, scrollKey: part, content: {
            Serif(text.isEmpty ? L("memorize_hidden") : text, 25, text.isEmpty ? Palette.textTertiary : Palette.text,
                  text.isEmpty ? .italic : .regular, spacing: 9)
        }, footer: {
            FooterBar {
                HStack(spacing: 10) {
                    let full = ready.visibility == .full
                    MemoButton(L(ready.peek ? "memorize_hide" : "memorize_show"), icon: "ic_eye", kind: .tonal, height: 56) {
                        ready.peek.toggle()
                    }
                    .disabled(full)
                    .opacity(full ? 0.5 : 1)
                    MemoButton(L(part + 1 < total ? "memorize_next" : "memorize_finish"), icon: "ic_next", kind: .primary,
                               fill: true, height: 56) { ready.move(to: part + 1) }
                }
            }
        })
    }
}
