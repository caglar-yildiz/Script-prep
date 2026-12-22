import MemoCore
import SwiftUI

/// Every dialog that needs more than an alert: choices, forms and lists, as a sheet.
struct DialogSheet: View {
    @EnvironmentObject var model: AppViewModel
    let item: DialogItem

    var body: some View {
        Group {
            switch item.kind {
            case .message:
                EmptyView()
            case let .choice(title, options, details, selected, pick):
                ChoiceDialog(title: title, options: options, details: details, selected: selected, pick: pick)
            case let .pages(source, category, narrator):
                PagesDialog(source: source, category: category, narrator: narrator)
            case let .lineEdit(index, near, insert):
                LineDialog(index: index, near: near, insert: insert)
            case let .note(index, line):
                NoteDialog(index: index, line: line)
            case let .renameRole(scene, from, edit):
                RenameRoleDialog(scene: scene, from: from, edit: edit)
            case let .review(index):
                ReviewDialog(index: index)
            case .overview:
                OverviewDialog()
            case .tools:
                ToolsSheet()
            case .visibility:
                VisibilitySheet()
            case .kind:
                KindSheet()
            case .backup:
                BackupSheet()
            case .about:
                AboutSheet()
            case .group(let group):
                GroupSheet(group: group)
            case .photoMore:
                PhotoMoreDialog()
            case let .textInput(title, message, value, hint, limit, words, confirm, submit):
                TextInputDialog(title: title, message: message, value: value, hint: hint, limit: limit, words: words,
                                confirm: confirm, submit: submit)
            }
        }
        .presentationDragIndicator(.visible)
        .preferredColorScheme(.dark)
        .tint(Palette.accent)
        .background(Palette.surfaceHigh.ignoresSafeArea())
    }
}

/// The shared frame of a dialog sheet: title, scrolling body and the buttons.
struct DialogFrame<Content: View, Buttons: View>: View {
    let title: String
    var message: String?
    @ViewBuilder let content: () -> Content
    @ViewBuilder let buttons: () -> Buttons

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.app(22, .bold))
                .foregroundColor(Palette.text)
                .padding(EdgeInsets(top: 24, leading: 24, bottom: 8, trailing: 24))
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if let message {
                        Styled(message, .body, Palette.textSecondary).padding(.bottom, 12)
                    }
                    content()
                }
                .padding(.horizontal, 24)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            HStack(spacing: 4) {
                Spacer()
                buttons()
            }
            .padding(EdgeInsets(top: 8, leading: 16, bottom: 16, trailing: 16))
        }
        .background(Palette.surfaceHigh.ignoresSafeArea())
    }
}

struct ChoiceDialog: View {
    @EnvironmentObject var model: AppViewModel
    let title: String
    let options: [String]
    let details: [String]?
    let selected: Int?
    let pick: (Int) -> Void

    var body: some View {
        DialogFrame(title: title) {
            ForEach(Array(options.enumerated()), id: \.offset) { index, option in
                Button {
                    model.dialog = nil
                    DispatchQueue.main.async {
                        pick(index)
                    }
                } label: {
                    HStack(spacing: 16) {
                        if selected != nil {
                            ZStack {
                                Circle().strokeBorder(index == selected ? Palette.accent : Palette.textSecondary,
                                                      lineWidth: 2)
                                if index == selected {
                                    Circle().fill(Palette.accent).padding(5)
                                }
                            }
                            .frame(width: 20, height: 20)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(option).font(.app(16)).foregroundColor(Palette.text)
                                .multilineTextAlignment(.leading)
                            if let details, index < details.count {
                                Text(details[index]).font(.app(13)).foregroundColor(Palette.textSecondary)
                                    .multilineTextAlignment(.leading)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(index == selected ? .isSelected : [])
            }
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { model.dialog = nil }
        }
        .presentationDetents([.medium, .large])
    }
}

/// A long PDF often holds more than the play: which pages to import.
struct PagesDialog: View {
    @EnvironmentObject var model: AppViewModel
    let source: PdfSource
    let category: TextCategory
    let narrator: String
    @State private var first = "1"
    @State private var last = ""
    @State private var firstError: String?
    @State private var lastError: String?

    var body: some View {
        let pages = source.pageCount
        DialogFrame(title: L("pdf_pages_title"), message: L("pdf_pages_message", pages, PdfSource.maxRange)) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    Styled(L("pdf_pages_first"), .label, Palette.textSecondary)
                    MemoField(hint: L("pdf_pages_first"), text: $first, limit: 4, keyboard: .numberPad, error: firstError, raised: true)
                }
                VStack(alignment: .leading, spacing: 6) {
                    Styled(L("pdf_pages_last"), .label, Palette.textSecondary)
                    MemoField(hint: L("pdf_pages_last"), text: $last, limit: 4, keyboard: .numberPad, error: lastError, raised: true)
                }
            }
            .padding(.top, 4)
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { model.importer.pagesCancelled(source) }
            MemoButton(L("pdf_pages_import"), kind: .text) {
                let start = Int(JText.trim(first)) ?? -1
                let end = Int(JText.trim(last)) ?? -1
                firstError = nil
                lastError = nil
                if start < 1 || start > pages {
                    firstError = L("pdf_pages_invalid", pages)
                } else if end < start || end > pages {
                    lastError = L("pdf_pages_invalid", pages)
                } else if end - start + 1 > PdfSource.maxRange {
                    lastError = L("pdf_pages_too_many", PdfSource.maxRange)
                } else {
                    model.importer.pagesChosen(source, first: start, last: end, category: category, narrator: narrator)
                }
            }
        }
        .onAppear {
            last = String(min(pages, PdfSource.maxRange))
        }
        .interactiveDismissDisabled()
        .presentationDetents([.medium, .large])
    }
}

/// Changes a line, or adds one in at a place.
struct LineDialog: View {
    @EnvironmentObject var model: AppViewModel
    let index: Int
    let near: ScriptScene.Line?
    let insert: Bool
    @State private var role = ""
    @State private var text = ""
    @State private var notes = ""
    @State private var roleError: String?
    @State private var textError: String?

    var body: some View {
        DialogFrame(title: L(insert ? "line_add" : "line_edit")) {
            Styled(L("line_role"), .label, Palette.textSecondary)
            MemoField(hint: L("line_role"), text: $role, limit: 40, capitalization: .characters, error: roleError, raised: true)
                .padding(.top, 6)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(model.session.fullScene?.roles ?? [], id: \.self) { name in
                        Button(action: { role = name }) {
                            Chip(label: name, foreground: Palette.text, background: Palette.surfaceHighest)
                        }
                        .buttonStyle(PressStyle(shape: ErasedShape(Capsule())))
                    }
                }
            }
            .padding(.top, 8)
            Styled(L("line_text"), .label, Palette.textSecondary).padding(.top, 16)
            MemoField(hint: L("line_text"), text: $text, multiline: true, minLines: 3, serif: true, limit: 4000,
                      error: textError, raised: true)
                .padding(.top, 6)
            Styled(L("line_notes"), .label, Palette.textSecondary).padding(.top, 16)
            MemoField(hint: L("line_note"), text: $notes, multiline: true, minLines: 2, limit: 2000, raised: true)
                .padding(.top, 6)
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { model.dialog = nil }
            MemoButton(L("script_save"), kind: .text) {
                roleError = nil
                textError = nil
                if let problem = model.lines.saveLine(index: index, near: near, insert: insert, role: role, text: text,
                                                notes: notes) {
                    if problem.field == 0 {
                        roleError = problem.message
                    } else if problem.field == 1 {
                        textError = problem.message
                    }
                }
            }
        }
        .onAppear {
            role = insert ? model.lines.suggestedRole(index) : near?.role ?? ""
            text = insert ? "" : near?.text ?? ""
            notes = insert ? "" : near?.notes.joined(separator: "\n") ?? ""
        }
        .presentationDetents([.large])
    }
}

struct NoteDialog: View {
    @EnvironmentObject var model: AppViewModel
    let index: Int
    let line: ScriptScene.Line
    @State private var note = ""

    var body: some View {
        DialogFrame(title: L("line_note_below")) {
            MemoField(hint: L("line_note"), text: $note, multiline: true, minLines: 2, limit: 2000, raised: true)
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { model.dialog = nil }
            MemoButton(L("script_save"), kind: .text) { model.lines.addNote(index: index, line: line, note: note) }
        }
        .presentationDetents([.medium])
    }
}

/// Fixes a character's name, or merges it into another character.
struct RenameRoleDialog: View {
    @EnvironmentObject var model: AppViewModel
    let scene: ScriptScene
    let from: String
    let edit: RoleEdit
    @State private var name = ""
    @State private var error: String?

    var body: some View {
        let others = scene.roles.filter { $0 != from }
        DialogFrame(title: from, message: L("role_rename_hint")) {
            MemoField(hint: L("line_role"), text: $name, limit: 40, capitalization: .characters, error: error, raised: true)
            if !others.isEmpty {
                Styled(L("role_merge_into"), .label, Palette.textSecondary).padding(.top, 16)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(others, id: \.self) { other in
                            Button(action: { name = other }) {
                                Chip(label: other, foreground: Palette.text, background: Palette.surfaceHighest)
                            }
                            .buttonStyle(PressStyle(shape: ErasedShape(Capsule())))
                        }
                    }
                }
                .padding(.top, 8)
            }
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { model.dialog = nil }
            MemoButton(L("script_save"), kind: .text) {
                error = model.lines.renameRole(scene, from: from, typed: name, edit: edit)
            }
        }
        .onAppear { name = from }
        .presentationDetents([.medium, .large])
    }
}

/// An unsure line next to its picture from the page.
struct ReviewDialog: View {
    @EnvironmentObject var model: AppViewModel
    let index: Int
    @State private var text = ""
    @State private var found: (Int, Int)?
    @State private var original = ""
    @State private var ready = false

    var body: some View {
        let item = model.editor.reviewItems[index]
        DialogFrame(title: L("ocr_review_title", index + 1, model.editor.reviewItems.count)) {
            Styled(L("ocr_review_page", item.page), .label, Palette.textSecondary)
            if let image = UIImage(contentsOfFile: item.image.path) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .background(Color.white)
                    .padding(.top, 8)
                    .accessibilityLabel(L("ocr_review_picture"))
            }
            MemoField(hint: L("line_text"), text: $text, multiline: true, serif: true, limit: 4000, raised: true)
                .disabled(found == nil)
                .padding(.top, 12)
            if ready && found == nil {
                Styled(L("ocr_review_missing"), .body, Palette.textSecondary).padding(.top, 8)
            }
        } buttons: {
            MemoButton(L("action_close"), kind: .text) { model.dialog = nil }
            MemoButton(L("ocr_review_skip"), kind: .text) { model.editor.reviewSkip(index, found: found) }
            MemoButton(L(found == nil ? "ocr_review_next" : "ocr_review_save"), kind: .text) {
                model.editor.reviewSave(index, found: found, original: original, fixed: text)
            }
        }
        .onAppear {
            original = model.editor.editorText
            found = model.editor.locateReview(item)
            if let found {
                text = JText.sub(original, found.0, found.1)
            } else {
                text = item.text
            }
            ready = true
        }
        .presentationDetents([.large])
    }
}

/// Every line of the scene; tapping one rehearses from there.
struct OverviewDialog: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let lines = model.session.scene.lines
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 12) {
                Text(L("tools_jump"))
                    .font(.app(22, .bold))
                    .foregroundColor(Palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                MemoButton(L("action_close"), kind: .tonal, height: 44) { model.dialog = nil }
            }
            .padding(EdgeInsets(top: 24, leading: 20, bottom: 12, trailing: 20))
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 6) {
                        ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                            row(index, line).id(index)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.bottom, 20)
                }
                .onAppear {
                    proxy.scrollTo(max(0, model.rehearsal.position - 2), anchor: .top)
                }
            }
        }
        .background(Palette.surface.ignoresSafeArea())
        .presentationDetents([.fraction(0.75), .large])
        .roundPanel()
    }

    private func row(_ index: Int, _ line: ScriptScene.Line) -> some View {
        let mine = model.rehearsal.mode == .practice && line.role == model.session.role
        let current = index == model.rehearsal.position
        let name = model.session.properName(line.role)
        return Button {
            model.dialog = nil
            DispatchQueue.main.async {
                model.rehearsal.moveTo(index, autoPlay: true)
            }
        } label: {
            HStack(alignment: .top, spacing: 0) {
                Text(String(index + 1))
                    .font(.app(13, .medium))
                    .foregroundColor(current ? Palette.onAccent : Palette.textTertiary)
                    .frame(width: 34, alignment: .leading)
                VStack(alignment: .leading, spacing: 2) {
                    Text(current ? name + " · " + L("line_here") : name)
                        .font(.app(13, .bold))
                        .foregroundColor(current ? Palette.onAccent : mine ? Palette.accent : Palette.violet)
                    Text(line.text)
                        .font(.text(16))
                        .foregroundColor(current ? Palette.onAccent : Palette.text)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(EdgeInsets(top: 12, leading: 14, bottom: 12, trailing: 16))
            .background(RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(current ? Palette.accent : mine ? Palette.accentContainer : .clear))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(current ? .isSelected : [])
    }
}

/// How much of the actor's lines shows, each choice with one of their own lines as an example.
struct VisibilitySheet: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let example = model.rehearsal.visibilityExample
        SheetPanel(title: L("tools_visibility_question")) {
            VStack(spacing: 10) {
                ForEach(LineVisibility.allCases, id: \.self) { value in
                    PickCard(name: RehearsalViewModel.visibilityName(value), detail: detail(value, example),
                             on: value == model.rehearsal.lineVisibility, raised: true) {
                        model.dialog = nil
                        model.rehearsal.setVisibility(value)
                    }
                }
            }
        }
    }

    private func detail(_ value: LineVisibility, _ example: String) -> String {
        if value == .hidden {
            return L("line_hidden")
        }
        return example.isEmpty ? L(value.labelKey) : value.visibleText(example)
    }
}

/// The rehearsal's tools; a changed choice shows at once here and on the screen under it.
struct ToolsSheet: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let rehearsing = model.screen == .rehearsal
        let practice = model.rehearsal.mode == .practice || !rehearsing
        SheetPanel(title: L("tools_title"), done: { model.dialog = nil }) {
            if practice {
                Styled(L("tools_visibility_question"), .subtitle)
                Segments(labels: RehearsalViewModel.visibilityNames,
                         selected: LineVisibility.allCases.firstIndex(of: model.rehearsal.lineVisibility) ?? 0,
                         track: Palette.background) { model.rehearsal.setVisibility(LineVisibility.allCases[$0]) }
                    .padding(.top, 10)
                    .padding(.bottom, 18)
            }
            Styled(L("tools_speed_question"), .subtitle)
            Segments(labels: SettingsViewModel.speeds.map(SettingsViewModel.speedName),
                     selected: SettingsViewModel.speeds.firstIndex { abs($0 - model.settings.readingSpeed) < 0.01 } ?? 1,
                     track: Palette.background) { model.settings.setSpeed($0) }
                .padding(.top, 10)
                .padding(.bottom, 18)
            rows(rehearsing: rehearsing, practice: practice)
        }
    }

    @ViewBuilder private func rows(rehearsing: Bool, practice: Bool) -> some View {
        let away = rehearsing ? model.rehearsal.linesToTurn : 0
        if away > 3 {
            row("ic_next", P("jump_to_turn", away), nil) { model.rehearsal.jumpToTurn() }
        }
        row("ic_volume", L("cast_title"), model.cast.engineSummary) { model.show(.voices) }
        if rehearsing, let line = model.rehearsal.fixableLine {
            // A studio line that did not come out right can be fixed from here.
            row("ic_edit", L("fix_title"), nil) { model.studio.openFix(line) }
        }
        if practice {
            RowDivider()
            ListRow(icon: "ic_mic", title: L("tool_hands_free"), value: L("tool_hands_free_detail"), action: {
                if model.subscription.premium {
                    model.rehearsal.toggleHandsFree()
                } else {
                    model.then { model.rehearsal.toggleHandsFree() }
                }
            }, trailing: {
                if model.subscription.premium {
                    ToggleKnob(on: model.rehearsal.handsFreeEnabled)
                } else {
                    PremiumBadge()
                }
            })
            .padding(.horizontal, -14)
            toggle("ic_feedback", L("tools_cue"), L("tools_cue_detail"), model.settings.turnCueOn, model.settings.toggleTurnCue)
        }
        if model.rehearsal.sharedText {
            let team = model.rehearsal.usesTeamRecordings
            toggle("ic_people", L("team_voices_title"), L(team ? "team_voices_on" : "team_voices_off"), team,
                   model.rehearsal.toggleTeamRecordings)
        }
        if rehearsing {
            row("ic_list", L("tools_jump"), nil) { model.dialog = DialogItem(kind: .overview) }
        }
    }

    /// A row that closes the panel and goes somewhere.
    private func row(_ icon: String, _ title: String, _ value: String?, _ action: @escaping () -> Void) -> some View {
        VStack(spacing: 0) {
            RowDivider()
            ListRow(icon: icon, title: title, value: value, action: { model.then(action) })
            .padding(.horizontal, -14)
        }
    }

    private func toggle(_ icon: String, _ title: String, _ value: String, _ on: Bool,
                        _ action: @escaping () -> Void) -> some View {
        VStack(spacing: 0) {
            RowDivider()
            ListRow(icon: icon, title: title, value: value, action: action, trailing: { ToggleKnob(on: on) })
                .padding(.horizontal, -14)
                .accessibilityAddTraits(on ? .isSelected : [])
        }
    }
}

/// What a new text is: it decides how it is split and rehearsed.
struct KindSheet: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        SheetPanel(title: L("kind_question")) {
            VStack(spacing: 10) {
                option(.roleRehearsal, "kind_scene_option")
                option(.speech, "kind_speech_option")
                option(.poemOrMonologue, "kind_poem_option")
            }
        }
    }

    private func option(_ kind: TextCategory, _ name: String) -> some View {
        let count = kind.parse(model.session.script, narrator: L("solo_role")).lines.count
        return PickCard(name: L(name), detail: P(kind.hasRoles ? "line_count" : "part_count", count),
                        on: kind == model.session.category, raised: true) {
            model.dialog = nil
            model.editor.pickKind(kind)
        }
    }
}

/// All texts as one file: saving them, and bringing them back.
struct BackupSheet: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        SheetPanel(title: L("profile_backup")) {
            Styled(L("backup_description"), .body, Palette.textSecondary).padding(.bottom, 14)
            SheetRow(icon: "ic_file", title: L("backup_export"), value: P("library_count", model.home.scripts.count)) {
                model.settings.startBackupExport()
            }
            SheetRow(icon: "ic_texts", title: L("backup_import"), value: L("backup_import_detail")) {
                model.settings.startBackupImport()
            }
        }
    }
}

struct AboutSheet: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        SheetPanel(title: L("app_name")) {
            Styled(L("settings_version") + " " + model.settings.appVersion, .body, Palette.textSecondary)
                .padding(.bottom, 14)
            SheetRow(icon: "ic_star", title: L("rate_title"), value: L("rate_detail")) { model.settings.rateApp() }
            SheetRow(icon: "ic_book", title: L("licenses_title"), value: L("licenses_value")) {
                model.settings.showLicenses()
            }
            SheetRow(icon: "ic_lock", title: L("legal_privacy"), value: nil) { Legal.open(Legal.privacy) }
            SheetRow(icon: "ic_file", title: L("legal_terms"), value: nil) { Legal.open(Legal.terms) }
        }
    }
}

/// A row on a panel: the panel closes, then the row does its work.
struct SheetRow: View {
    @EnvironmentObject var model: AppViewModel
    let icon: String
    let title: String
    let value: String?
    let action: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            RowDivider()
            ListRow(icon: icon, title: title, value: value, action: { model.then(action) })
            .padding(.horizontal, -14)
        }
    }
}

/// After a page photo: take the next page, or read the text from the photos so far.
struct PhotoMoreDialog: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let count = model.importer.takenPhotos.count
        DialogFrame(title: P("photo_taken", count), message: L("photo_more_message")) {
            EmptyView()
        } buttons: {
            MemoButton(L("cancel"), kind: .text) {
                model.importer.takenPhotos.removeAll()
                model.dialog = nil
            }
            if count < PhotoOcr.maxPhotos {
                MemoButton(L("photo_more"), kind: .text) {
                    model.dialog = nil
                    model.importer.takePhoto()
                }
            }
            MemoButton(L("photo_read"), kind: .text) {
                let photos = model.importer.takenPhotos
                model.dialog = nil
                model.importer.startPhotoImport(photos)
            }
        }
        .interactiveDismissDisabled()
        .presentationDetents([.height(260)])
    }
}

/// A one-field form, such as a name or an invite code.
struct TextInputDialog: View {
    @EnvironmentObject var model: AppViewModel
    let title: String
    let message: String?
    let value: String
    let hint: String
    let limit: Int
    let words: Bool
    let confirm: String
    let submit: (String) -> String?
    @State private var text = ""
    @State private var error: String?

    var body: some View {
        DialogFrame(title: title, message: message) {
            MemoField(hint: hint, text: $text, limit: limit, capitalization: words ? .words : .characters, error: error, raised: true)
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { model.dialog = nil }
            MemoButton(confirm, kind: .text) {
                error = submit(text)
                if error == nil {
                    model.dialog = nil
                }
            }
        }
        .onAppear { text = value }
        .presentationDetents([.medium])
    }
}
