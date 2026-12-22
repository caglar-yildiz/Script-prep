import MemoCore
import SwiftUI

/// Lines, characters and plain text: three ways to correct the same text.
struct EditTabs: View {
    @EnvironmentObject var model: AppViewModel
    let selected: Int

    var body: some View {
        Segments(labels: [L("edit_lines_tab"), L("edit_roles_tab"), L("edit_text_tab")], selected: selected,
                 pick: model.lines.openTab)
    }
}

/// The plain text editor for a new or saved text.
struct EditorScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let added = model.session.scriptId == nil
        let writing = added && model.editor.editorReturn != .newText
        let hasRoles = model.session.category.hasRoles
        ScreenFrame(bar: {
            TopBar(icon: "ic_close", title: L(writing ? "add_write" : "edit_title"), navigate: model.editor.leaveEditor) {
                if !added {
                    BarAction(icon: "ic_delete", label: "action_delete", action: model.home.deleteCurrent)
                }
            }
        }, content: {
            if !added && hasRoles && model.session.fullScene != nil && model.editor.editorReturn != .home {
                EditTabs(selected: 2).padding(.top, 4)
            }
            UnsureLines()
            if !added {
                // A new text is named on the screen after this one.
                Styled(L("new_text_name"), .label, Palette.textSecondary).padding(.top, 18)
                MemoField(hint: L("script_title_hint"),
                          text: Binding(get: { model.editor.editorTitle }, set: { model.editor.editorTitle = $0 }),
                          limit: EditorViewModel.maxTitleLength, error: model.editor.titleError)
                    .padding(.top, 8)
            }
            HStack {
                Styled(L("script_label"), .label, Palette.textSecondary)
                Spacer()
                Styled(L("character_counter", formatNumber(Double(JText.length(model.editor.editorText))),
                         formatNumber(Double(model.session.textLimit))), .caption, Palette.textTertiary)
            }
            .padding(.top, added ? 8 : 22)
            ScriptTextEditor(text: Binding(get: { model.editor.editorText }, set: { model.editor.editorText = $0 }),
                             hint: L(hasRoles ? "script_hint" : "solo_hint"), limit: model.session.textLimit,
                             error: model.editor.textError)
                .padding(.top, 8)
            MemoButton(L("clear_text"), icon: "ic_close", kind: .text, action: model.editor.clearEditorText)
                .padding(.top, 4)
            Card {
                HStack(alignment: .top, spacing: 12) {
                    Icon(name: "ic_info", color: Palette.textSecondary, size: 20)
                    Styled(L(hasRoles ? "editor_description" : "solo_description"), .body, Palette.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.top, 12)
            if !added {
                RowGroup {
                    ValueRow(icon: "ic_translate", title: L("text_language"), value: L(model.session.language.labelKey),
                             action: model.editor.pickEditorLanguage)
                }
                .padding(.top, 12)
            }
        }, footer: {
            FooterBar {
                MemoButton(L(writing ? "next_line" : "edit_done"), icon: added ? nil : "ic_check", kind: .primary,
                           fill: true, height: 56, action: model.editor.saveEditor)
            }
        })
    }
}

/// A tall serif text area for the script, with the cursor position kept for line review.
struct ScriptTextEditor: View {
    @Binding var text: String
    let hint: String
    let limit: Int
    var error: String?
    @FocusState private var focused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .topLeading) {
                if text.isEmpty {
                    Text(hint)
                        .font(.text(16))
                        .foregroundColor(Palette.textTertiary)
                        .padding(EdgeInsets(top: 14, leading: 16, bottom: 14, trailing: 16))
                        .allowsHitTesting(false)
                }
                TextEditor(text: limited)
                    .font(.text(16))
                    .foregroundColor(Palette.text)
                    .lineSpacing(4)
                    .scrollContentBackground(.hidden)
                    .focused($focused)
                    .padding(EdgeInsets(top: 6, leading: 11, bottom: 6, trailing: 11))
                    .frame(minHeight: 260)
            }
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Palette.surfaceHigh))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(focused ? Palette.accent : (error == nil ? Palette.outlineSoft : Palette.danger),
                              lineWidth: focused ? 2 : 1))
            if let error {
                Styled(error, .caption, Palette.danger)
            }
        }
    }

    private var limited: Binding<String> {
        Binding(get: { text }, set: { value in
            let ns = value as NSString
            text = ns.length > limit ? ns.substring(to: limit) : value
        })
    }
}

/// A role text corrected line by line, or its characters' names.
struct LinesScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let full = model.session.fullScene ?? .empty
        let range = shown(full)
        let empty = model.lines.edits.isEmpty
        ScreenFrame(bar: {
            TopBar(icon: "ic_close", title: L("edit_title"), navigate: close) {
                MemoButton(L("undo"), kind: .text, action: model.lines.undo)
                    .disabled(empty)
                    .opacity(empty ? 0.4 : 1)
            }
        }, content: {
            EditTabs(selected: model.lines.editingRoles ? 1 : 0).padding(.top, 4)
            if model.lines.editingRoles {
                Styled(L("edit_roles_hint"), .body, Palette.textSecondary).padding(.top, 16)
                RowGroup {
                    ForEach(full.roles, id: \.self) { name in
                        if name != full.roles.first {
                            RowDivider()
                        }
                        ListRow(icon: "ic_person", title: name,
                                value: P("line_count", full.lines.filter { $0.role == name }.count),
                                action: { model.lines.renameSavedRole(name) })
                    }
                }
                .padding(.top, 12)
            } else {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(range, id: \.self) { index in
                        let line = full.lines[index]
                        if !line.section.isEmpty && (index == range.lowerBound || full.lines[index - 1].section != line.section) {
                            Styled(line.section, .overline, Palette.textTertiary).padding(.top, 20)
                        }
                        LineCard(index: index, line: line).padding(.top, 8)
                    }
                }
                .padding(.top, 8)
            }
        }, footer: {
            FooterBar {
                HStack(spacing: 10) {
                    if !model.lines.editingRoles {
                        MemoButton(L("line_add"), icon: "ic_add", kind: .tonal, fill: true, height: 56) {
                            let last = range.isEmpty ? nil : full.lines[range.upperBound - 1]
                            model.dialog = DialogItem(kind: .lineEdit(index: range.upperBound, near: last, insert: true))
                        }
                    }
                    MemoButton(L("edit_done"), icon: "ic_check", kind: .primary, fill: true, height: 56, action: close)
                }
            }
        })
    }

    private func close() {
        model.show(model.lines.linesReturn)
    }

    /// Only the scene that is worked on; the whole play when none was picked.
    private func shown(_ full: ScriptScene) -> Range<Int> {
        let index = model.session.sectionIndex
        guard full.sections.indices.contains(index) else {
            return 0..<full.lines.count
        }
        return full.sections[index].start..<full.sections[index].end
    }
}

struct LineCard: View {
    @EnvironmentObject var model: AppViewModel
    let index: Int
    let line: ScriptScene.Line

    var body: some View {
        let mine = line.role == model.session.role
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)
        HStack(spacing: 0) {
            Button(action: { edit(insert: false, at: index) }) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(line.role).font(.app(13, .bold)).foregroundColor(mine ? Palette.accent : Palette.violet)
                    Serif(line.text, 17).padding(.top, 2)
                    ForEach(Array(line.notes.enumerated()), id: \.offset) { _, note in
                        Serif(note, 15, Palette.textTertiary, .italic).padding(.top, 4)
                    }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(EdgeInsets(top: 12, leading: 16, bottom: 12, trailing: 0))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Menu {
                menuItems
            } label: {
                Icon(name: "ic_more", color: Palette.textSecondary, size: 24)
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(L("text_actions", line.role))
            .padding(.trailing, 4)
        }
        .background(shape.fill(mine ? Palette.accentContainer : Palette.surface))
        .contextMenu { menuItems }
    }

    @ViewBuilder private var menuItems: some View {
        Button(L("line_edit")) { edit(insert: false, at: index) }
        Button(L("line_add_below")) { edit(insert: true, at: index + 1) }
        Button(L("line_note_below")) { model.dialog = DialogItem(kind: .note(index: index, line: line)) }
        Button(L("line_add_above")) { edit(insert: true, at: index) }
        Button(L("line_delete"), role: .destructive) { model.lines.deleteLine(index) }
    }

    private func edit(insert: Bool, at target: Int) {
        model.dialog = DialogItem(kind: .lineEdit(index: target, near: line, insert: insert))
    }
}
