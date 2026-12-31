import MemoCore
import SwiftUI

/// The first tab: going on where someone stopped, the ways to begin, and their texts.
struct HomeScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let scripts = model.home.scripts
        let resume = model.home.resume
        TabScreen(tab: .practise, header: { brand }) {
            if let resume {
                ResumeHero(resume: resume).padding(.top, 4)
            }
            if scripts.isEmpty && resume == nil {
                FirstSteps()
            } else {
                HStack(alignment: .top, spacing: 12) {
                    tile("ic_book", "tab_ready", "home_ready_short", violet: true) { model.show(.ready) }
                    tile("ic_add", "home_add_short_title", "home_add_short", violet: false, action: model.home.startNewText)
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, resume == nil ? 8 : 20)
                if !scripts.isEmpty {
                    SectionLabel(key: "home_texts")
                    RowGroup {
                        ForEach(Array(scripts.enumerated()), id: \.element.id) { index, entry in
                            if index > 0 {
                                RowDivider()
                            }
                            ScriptRow(entry: entry)
                        }
                    }
                    .padding(.top, 12)
                }
                if model.rehearsal.savedPlace("sample") == nil {
                    MemoButton(L("sample_button"), kind: .text, action: model.home.openSample)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 8)
                }
            }
        }
    }

    private var brand: some View {
        HStack(spacing: 4) {
            Icon(name: "memo_mark", color: Palette.accent, size: 38)
            Text(L("app_name"))
                .font(.app(16, .bold))
                .foregroundColor(Palette.text)
            Spacer()
        }
        .padding(EdgeInsets(top: 10, leading: 14, bottom: 6, trailing: 20))
    }

    private func tile(_ icon: String, _ title: String, _ detail: String, violet: Bool,
                      action: @escaping () -> Void) -> some View {
        TileCard(color: violet ? Palette.violetContainer : Palette.surfaceHigh, minHeight: 120,
                 padding: EdgeInsets(top: 18, leading: 16, bottom: 16, trailing: 12), action: action) {
            Icon(name: icon, color: violet ? Palette.violet : Palette.accent, size: 28)
            Styled(L(title), .subtitle).padding(.top, 12)
            Text(L(detail))
                .font(.app(14))
                .foregroundColor(violet ? Palette.violetText : Palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 1)
        }
    }
}

/// A card that is as tall as the one beside it.
struct TileCard<Content: View>: View {
    let color: Color
    let minHeight: CGFloat
    let padding: EdgeInsets
    let action: () -> Void
    @ViewBuilder let content: () -> Content

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 24, style: .continuous)
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0, content: content)
                .multilineTextAlignment(.leading)
                .padding(padding)
                .frame(maxWidth: .infinity, minHeight: minHeight, maxHeight: .infinity, alignment: .topLeading)
                .background(shape.fill(color))
                .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
    }
}

/// The text someone stopped in the middle of, to go on with one tap.
struct ResumeHero: View {
    @EnvironmentObject var model: AppViewModel
    let resume: HomeViewModel.Resume

    var body: some View {
        Card(color: Palette.accentContainer, padding: EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 20)) {
            Styled(L("home_resume"), .overline, Palette.onAccentContainer)
            Serif(resume.title, 28, Palette.text, .medium, spacing: 0)
                .lineLimit(2)
                .padding(.top, 2)
            Styled(resume.detail, .body, Palette.onAccentContainer).padding(.top, 4)
            ProgressLine(done: resume.line, total: resume.total, height: 6).padding(.top, 14)
            MemoButton(L("next_line"), icon: "ic_play", kind: .primary, fill: true, height: 56) {
                model.home.goOn(resume)
            }
            .padding(.top, 16)
        }
    }
}

/// The first tab before there is any text: the ways to begin.
struct FirstSteps: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        Text(L("home_first_title"))
            .font(.app(38, .bold))
            .tracking(-0.76)
            .foregroundColor(Palette.text)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 28)
        Card(color: Palette.accent, padding: EdgeInsets(top: 20, leading: 16, bottom: 16, trailing: 16)) {
            Button(action: { model.show(.ready) }) {
                heading("ic_book", "home_ready_title", "home_ready_detail", Palette.onAccent, Palette.onAccent, Palette.onAccent)
            }
            .buttonStyle(.plain)
            KindTiles(background: Color(hex: 0xFFC6AE), color: Palette.onAccent).padding(.top, 16)
        }
        .padding(.top, 32)
        card("ic_add", "home_add_title", "home_add_detail", action: model.home.startNewText).padding(.top, 14)
        if EnsembleController.available {
            card("ic_people", "home_join_title", "home_join_detail") { model.home.openEnsemble() }.padding(.top, 10)
        }
        MemoButton(L("home_sample"), kind: .text, action: model.home.openSample)
            .frame(maxWidth: .infinity)
            .padding(.top, 12)
    }

    private func card(_ icon: String, _ title: String, _ detail: String, action: @escaping () -> Void) -> some View {
        Card(color: Palette.surfaceHigh, padding: EdgeInsets(top: 18, leading: 16, bottom: 18, trailing: 16), action: action) {
            heading(icon, title, detail, Palette.accent, Palette.text, Palette.textSecondary)
        }
    }

    /// An icon, a name with a detail, and an arrow.
    private func heading(_ icon: String, _ title: String, _ detail: String, _ iconColor: Color, _ color: Color,
                         _ detailColor: Color) -> some View {
        HStack(spacing: 14) {
            Icon(name: icon, color: iconColor, size: 30).padding(.leading, 4)
            VStack(alignment: .leading, spacing: 1) {
                Text(L(title)).font(.app(19, .medium)).foregroundColor(color)
                Styled(L(detail), .body, detailColor)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            Icon(name: "ic_chevron_right", color: color, size: 24)
        }
        .contentShape(Rectangle())
    }
}

/// Three small tiles that open the lists of ready texts.
struct KindTiles: View {
    @EnvironmentObject var model: AppViewModel
    let background: Color
    let color: Color

    var body: some View {
        let counts = model.ready.counts
        HStack(spacing: 8) {
            ForEach(Array(ReadyTexts.Kind.allCases.enumerated()), id: \.element) { index, kind in
                let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)
                Button(action: { model.ready.openList(kind) }) {
                    VStack(spacing: 0) {
                        if let counts {
                            Text(String(counts[index])).font(.app(20, .bold))
                        }
                        Text(ReadyViewModel.kindName(kind)).font(.app(14, .medium)).lineLimit(1).minimumScaleFactor(0.8)
                    }
                    .foregroundColor(color)
                    .padding(.horizontal, 4)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, minHeight: 64)
                    .background(shape.fill(background))
                    .contentShape(shape)
                }
                .buttonStyle(PressStyle(shape: ErasedShape(shape), tint: Color.black.opacity(0.13)))
                .accessibilityLabel(ReadyViewModel.kindName(kind) + (counts.map { ", \($0[index])" } ?? ""))
            }
        }
    }
}

struct ScriptRow: View {
    @EnvironmentObject var model: AppViewModel
    let entry: Script

    var body: some View {
        HStack(spacing: 0) {
            Button(action: { model.home.openSavedScript(entry) }) {
                VStack(alignment: .leading, spacing: 2) {
                    Serif(entry.title.isEmpty ? L("imported_title") : entry.title, 19, Palette.text, .medium, spacing: 0)
                        .lineLimit(2)
                    Text(model.home.scriptSummary(entry))
                        .font(.app(14))
                        .foregroundColor(Palette.textSecondary)
                        .lineLimit(2)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(EdgeInsets(top: 11, leading: 18, bottom: 11, trailing: 0))
                .frame(minHeight: 66)
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(shape: ErasedShape(Rectangle()), tint: Color.white.opacity(0.12)))
            Menu {
                actions
            } label: {
                Icon(name: "ic_more", color: Palette.textSecondary, size: 24)
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(L("text_actions", entry.title))
            .padding(.trailing, 4)
        }
        .contextMenu { actions }
    }

    @ViewBuilder private var actions: some View {
        Button(L("action_practice")) { model.home.openSavedScript(entry) }
        Button(L("edit_scene")) { model.home.editSaved(entry) }
        Button(L("action_delete"), role: .destructive) { model.home.confirmDelete(entry) }
    }
}

// MARK: - Adding a text

struct SourceScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        ScreenFrame(bar: { TopBar(icon: "ic_close", title: nil, navigate: model.back) }) {
            PageTitle(title: L("choose_text_source"), subtitle: L("add_text_detail"))
            if model.importer.importing {
                importing
            } else {
                HStack(alignment: .top, spacing: 12) {
                    tile("ic_pdf", "add_pdf", "add_pdf_detail") { model.pickingPdf = true }
                    tile("ic_photo_camera", "add_photo", "add_photo_detail", action: model.importer.choosePhotoSource)
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 22)
                RowGroup {
                    ListRow(icon: "ic_paste", title: L("add_paste"), value: L("add_paste_detail"),
                            action: model.home.pasteFromClipboard)
                    RowDivider()
                    ListRow(icon: "ic_file", title: L("add_file"), value: L("add_file_detail"),
                            action: { model.pickingFile = true })
                    RowDivider()
                    ListRow(icon: "ic_edit", title: L("add_write"), value: L("add_write_detail"),
                            action: model.home.writeNewText)
                }
                .padding(.top, 12)
                if !model.session.shareAfterSave {
                    Card(color: Palette.violetContainer,
                         padding: EdgeInsets(top: 18, leading: 18, bottom: 18, trailing: 18)) {
                        Styled(L("add_no_text"), .title)
                        Styled(L("add_no_text_detail"), .body, Palette.violetText).padding(.top, 2)
                        KindTiles(background: Palette.violet, color: Palette.onViolet).padding(.top, 14)
                    }
                    .padding(.top, 20)
                }
            }
        }
    }

    @ViewBuilder private var importing: some View {
        Card(padding: EdgeInsets(top: 20, leading: 18, bottom: 20, trailing: 18)) {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 16) {
                    ProgressView().tint(Palette.accent).frame(width: 28, height: 28)
                    Styled(model.importer.importStatus ?? L("importing"), .subtitle)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                // Reading scanned pages and tidying them can take minutes: a bar shows how far it is.
                ImportBar(progress: model.importer.importProgress)
            }
        }
        .padding(.top, 24)
        if !model.importer.importCancelled {
            MemoButton(L("cancel"), icon: "ic_close", kind: .text) { model.importer.cancelImport() }
                .padding(.top, 8)
        }
    }

    private func tile(_ icon: String, _ title: String, _ detail: String, action: @escaping () -> Void) -> some View {
        TileCard(color: Palette.accentContainer, minHeight: 132,
                 padding: EdgeInsets(top: 18, leading: 18, bottom: 18, trailing: 14), action: action) {
            Icon(name: icon, color: Palette.accent, size: 32)
            Styled(L(title), .title).padding(.top, 16)
            Styled(L(detail), .body, Palette.onAccentContainer).padding(.top, 2)
        }
    }
}

/// A text that was just read: which role is yours, and what is it called?
struct NewTextScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let scene = model.session.fullScene ?? .empty
        let kind = model.session.category
        ScreenFrame(bar: { TopBar(icon: "ic_close", title: nil, navigate: model.editor.leaveNewText) }, content: {
            if kind.hasRoles && !scene.roles.isEmpty {
                PageTitle(title: L("role_question"),
                          subtitle: L("found_roles", P("line_count", scene.lines.count), P("role_count", scene.roles.count)))
                roles(scene).padding(.top, 20)
            } else {
                PageTitle(title: L("new_text_title"), subtitle: kind.hasRoles ? L("invalid_scene")
                    : L("found_parts", P("part_count", scene.lines.count)))
            }

            Styled(L("new_text_name"), .subtitle).padding(.top, 26)
            MemoField(hint: L("script_title_hint"),
                      text: Binding(get: { model.session.scriptTitle }, set: { model.session.scriptTitle = $0 }),
                      limit: EditorViewModel.maxTitleLength, error: model.editor.titleError)
                .padding(.top, 10)
            if model.editor.nameTidied {
                Styled(L("new_text_tidied"), .caption, Palette.textSecondary).padding(.top, 6)
            }

            if !model.editor.newTextNotice.isEmpty {
                Card { Styled(model.editor.newTextNotice, .body, Palette.textSecondary) }.padding(.top, 18)
            }
            UnsureLines()
            if let rest = model.editor.remainingPages {
                Card(color: Palette.accentContainer) {
                    Styled(L("pdf_rest_message", rest.firstPage, rest.lastPage), .body, Palette.onAccentContainer)
                    MemoButton(L("pdf_rest_import"), icon: "ic_pdf", kind: .text, action: model.editor.saveAndImportRest)
                        .padding(.top, 4)
                }
                .padding(.top, 14)
            }

            RowGroup {
                ListRow(icon: "ic_edit", title: L("new_text_wrong"), value: L("new_text_wrong_detail"),
                        action: model.editor.editNewText)
                RowDivider()
                ListRow(icon: "ic_quote",
                        title: L(kind.hasRoles ? "kind_scene" : kind == .speech ? "kind_speech" : "kind_poem"),
                        value: L("kind_change"), action: { model.dialog = DialogItem(kind: .kind) })
                RowDivider()
                ValueRow(icon: "ic_translate", title: L("text_language"), value: L(model.session.language.labelKey)) {
                    model.settings.chooseLanguage(model.session.language) { picked in
                        model.session.language = picked
                        model.session.languagePicked = true
                    }
                }
            }
            .padding(.top, 22)
        }, footer: {
            FooterBar {
                MemoButton(L(model.session.shareAfterSave ? "save_and_share"
                    : model.session.severalSections ? "script_save" : "save_and_start"),
                    kind: .primary, fill: true, height: 56, action: model.editor.saveNewText)
            }
        })
    }

    private func roles(_ scene: ScriptScene) -> some View {
        var counts: [String: Int] = [:]
        for line in scene.lines {
            counts[line.role, default: 0] += 1
        }
        return VStack(spacing: 10) {
            ForEach(scene.roles, id: \.self) { name in
                PickCard(name: model.session.properName(name), detail: P("line_count", counts[name] ?? 0),
                         on: name == model.session.role) { model.session.role = name }
            }
        }
    }
}

/// Lines read from a scan that need a look.
struct UnsureLines: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let left = model.editor.reviewItems.count - model.editor.reviewIndex
        if left > 0 {
            Card {
                Styled(P("ocr_review_message", left), .body)
                MemoButton(L("ocr_review_start"), icon: "ic_eye", kind: .text) {
                    model.editor.reviewLine(model.editor.reviewIndex)
                }
                .padding(.top, 4)
            }
            .padding(.top, 14)
        }
    }
}

/// A slim progress bar for an import: filled as far as it has come, or a moving stripe while that
/// is not known yet.
struct ImportBar: View {
    let progress: Double?
    @State private var phase = false

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .leading) {
                Capsule().fill(Palette.surfaceHighest)
                if let progress {
                    Capsule().fill(Palette.accent)
                        .frame(width: max(6, geometry.size.width * min(1, max(0, progress))))
                        .animation(.easeInOut(duration: 0.4), value: progress)
                } else {
                    Capsule().fill(Palette.accent)
                        .frame(width: geometry.size.width * 0.3)
                        .offset(x: phase ? geometry.size.width * 0.7 : 0)
                        .animation(.easeInOut(duration: 1).repeatForever(autoreverses: true), value: phase)
                        .onAppear { phase = true }
                }
            }
        }
        .frame(height: 6)
        .accessibilityElement()
        .accessibilityValue(progress.map { "\(Int(($0 * 100).rounded()))%" } ?? "")
    }
}
