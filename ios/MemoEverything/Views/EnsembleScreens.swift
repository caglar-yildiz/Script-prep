import AuthenticationServices
import AVFoundation
import MemoCore
import SwiftUI
import UIKit

/// The ensemble account actions shared by Settings and the ensemble screen: linking or signing in
/// with Google, changing the name and signing out.
enum EnsembleAccount {
    /// One line saying whether the identity lives on this device only or in a Google account.
    static func status(_ ensemble: EnsembleController) -> String {
        guard ensemble.user != nil else {
            return L("ensemble_account_none")
        }
        if ensemble.linked {
            return L("ensemble_account_linked", ensemble.email ?? "")
        }
        return L("ensemble_account_device")
    }

    /// The accounts an identity can be linked to, so it opens on other devices too.
    enum Provider {
        case apple, google
    }

    /// Signs in with Apple or Google, or links that account to this device's identity. When the
    /// account already has its own identity, asks before switching to it.
    static func connect(_ provider: Provider, _ model: AppViewModel, busy: (() -> Void)? = nil,
                        changed: @escaping (EnsembleController.Connection?) -> Void) {
        busy?()
        let answer: EnsembleController.Callback<EnsembleController.Connection> = { result in
            switch result {
            case .success(let connection):
                if connection == .linked {
                    model.notifyKey("ensemble_linked")
                }
                changed(connection)
            case .failure(let failure):
                changed(nil)
                if failure == .collision {
                    confirmSwitch(model, busy: busy, changed: changed)
                } else {
                    report(model, failure)
                }
            }
        }
        switch provider {
        case .apple: EnsembleController.shared.connectApple(answer)
        case .google: EnsembleController.shared.connectGoogle(answer)
        }
    }

    static func connect(_ provider: Provider, _ model: AppViewModel, done: @escaping () -> Void) {
        connect(provider, model, busy: nil) { _ in done() }
    }

    /// Asks before deleting the identity with the groups it created and its recordings.
    static func confirmDelete(_ model: AppViewModel, done: @escaping () -> Void) {
        model.alert(L("account_delete_title"), L("account_delete_body"), [
            DialogButton(label: L("account_delete"), role: .destructive) {
                model.notifyKey("account_deleting")
                EnsembleController.shared.deleteAccount { result in
                    switch result {
                    case .success:
                        model.notifyKey("account_deleted")
                    case .failure(let failure):
                        report(model, failure)
                    }
                    done()
                }
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    private static func confirmSwitch(_ model: AppViewModel, busy: (() -> Void)?,
                                      changed: @escaping (EnsembleController.Connection?) -> Void) {
        model.alert(L("ensemble_switch_title"), L("ensemble_switch_body"), [
            DialogButton(label: L("ensemble_switch_action")) {
                busy?()
                EnsembleController.shared.switchToPending { result in
                    switch result {
                    case .success(let connection):
                        changed(connection)
                    case .failure(let failure):
                        changed(nil)
                        report(model, failure)
                    }
                }
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    static func askName(_ model: AppViewModel, done: @escaping () -> Void) {
        model.dialog = DialogItem(kind: .textInput(
            title: L("ensemble_rename"), message: nil, value: EnsembleController.shared.name, hint: L("ensemble_name_hint"),
            limit: EnsembleRules.maxNameLength, words: true, confirm: L("ok")) { typed in
                let name = EnsembleRules.cleanName(typed)
                if name.isEmpty {
                    return L("ensemble_name_needed")
                }
                EnsembleController.shared.rename(name) { result in
                    if case .failure(let failure) = result {
                        report(model, failure)
                    }
                    done()
                }
                return nil
            })
    }

    /// Only a Google-linked identity can sign out: a device-only one could not come back.
    static func confirmSignOut(_ model: AppViewModel, done: @escaping () -> Void) {
        model.alert(L("ensemble_sign_out"), L("ensemble_sign_out_body"), [
            DialogButton(label: L("ensemble_sign_out"), role: .destructive) {
                EnsembleController.shared.signOut()
                done()
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    static func report(_ model: AppViewModel, _ failure: EnsembleController.Failure) {
        if let key = failure.messageKey {
            model.notifyKey(key)
        }
    }
}

/// The ensemble screens: sign-in, the list of groups, choosing a text to share and a group's page.
final class EnsembleState: ObservableObject {
    enum Page {
        case list, pick, detail
    }

    @Published var page: Page = .list
    @Published var busy = false
    @Published var entries: [EnsembleController.Entry]?
    @Published var production: EnsembleController.Production?
    @Published var members: [EnsembleController.Member]?
    @Published var signedIn = EnsembleController.shared.user != nil
    @Published var recordingFor: (EnsembleController.Production, [String])?
    @Published var sharing: InviteText?
    /// The scene picked in the open group for recording and rehearsing; -1 for the whole text.
    @Published var sceneChoice = -1
    /// Someone with one group starts on its page, the first time.
    var openedOnly = false
    var openId: String?
    var pendingCode: String?
    let recordings = EnsembleRecordings()
}

/// What someone's choices about a group do; the panel itself knows nothing about groups.
struct GroupActions {
    let title: String
    let code: String
    let account: String
    let owner: Bool
    let rename: () -> Void
    let send: () -> Void
    let openAccount: () -> Void
    let leave: () -> Void
}

/// Everything about one group, in plain words.
struct GroupSheet: View {
    @EnvironmentObject var model: AppViewModel
    let group: GroupActions

    var body: some View {
        SheetPanel(title: L("team_options")) {
            if group.owner {
                SheetRow(icon: "ic_edit", title: L("team_rename"), value: group.title, action: group.rename)
            }
            SheetRow(icon: "ic_share", title: L("team_send_code"), value: group.code, action: group.send)
            SheetRow(icon: "ic_person", title: L("ensemble_account"), value: group.account, action: group.openAccount)
            DangerRow(icon: "ic_delete", title: L(group.owner ? "ensemble_delete" : "ensemble_leave"),
                      detail: L(group.owner ? "team_delete_detail" : "team_leave_detail")) { model.then(group.leave) }
                .padding(.top, 12)
            MemoButton(L("sheet_cancel"), kind: .tonal, fill: true) { model.dialog = nil }.padding(.top, 10)
        }
    }
}

/// An invitation handed to the share sheet.
struct InviteText: Identifiable {
    let id = UUID()
    let text: String
}

/// The team tab: signing in, the groups, choosing a text to share and a group's page.
struct TeamScreen: View {
    @EnvironmentObject var model: AppViewModel
    @StateObject private var state = EnsembleState()
    @State private var typedName = ""
    @State private var nameError: String?
    private let ensemble = EnsembleController.shared

    var body: some View {
        Group {
            if !state.signedIn {
                signIn
            } else {
                switch state.page {
                case .list: list
                case .pick: pick
                case .detail: detail
                }
            }
        }
        .background(Color.clear.sheet(item: $multiRoles) { choice in
            MultiChoiceSheet(title: L("ensemble_choose_roles"), options: choice.roles, chosen: choice.chosen) { picked in
                multiRoles = nil
                if let picked {
                    saveRoles(picked)
                }
            }
        })
        .background(Color.clear.sheet(item: $state.sharing) { invite in
            ActivityView(items: [invite.text])
        })
        .fullScreenCover(isPresented: Binding(get: { state.recordingFor != nil }, set: { if !$0 { state.recordingFor = nil } })) {
            if let pair = state.recordingFor {
                RecordLinesView(production: pair.0, roles: pair.1, name: ensemble.name, section: state.sceneChoice) {
                    state.recordingFor = nil
                }
            }
        }
        .onAppear(perform: start)
        .onChange(of: model.ensembleInvite) { code in
            if code != nil {
                takeInvite()
                if let code = state.pendingCode, ensemble.user != nil {
                    join(code)
                }
            }
        }
    }

    private func takeInvite() {
        if let code = model.ensembleInvite {
            state.pendingCode = code
            state.objectWillChange.send()
            model.ensembleInvite = nil
        }
    }

    private func start() {
        takeInvite()
        let shareId = model.ensembleShare
        let group = model.ensembleGroup
        model.ensembleShare = nil
        model.ensembleGroup = nil
        typedName = ensemble.name
        guard ensemble.user != nil else {
            refreshList()
            return
        }
        if let shareId, let script = model.library.find(shareId) {
            refreshList(opening: false)
            self.share(script)
        } else if let code = state.pendingCode {
            join(code)
        } else if let group {
            open(group)
        } else {
            refreshList()
        }
    }

    /// The title of the tab, with the account or the group's options beside it.
    private func tabTitle(_ label: String = "", action: (() -> Void)? = nil) -> some View {
        HStack(spacing: 0) {
            Styled(L("team_title"), .display).frame(maxWidth: .infinity, alignment: .leading)
            if let action {
                BarAction(icon: "ic_more", label: label, action: action)
            }
        }
        .frame(minHeight: 56)
    }

    // MARK: Navigation

    private func showList() {
        state.page = .list
        state.production = nil
        state.members = nil
        state.openId = nil
        refreshList()
    }

    /// Reads the groups; with `opening`, someone's only group opens at once.
    private func refreshList(opening: Bool = true) {
        state.signedIn = ensemble.user != nil
        guard state.signedIn else {
            state.entries = nil
            return
        }
        state.busy = true
        ensemble.list { result in
            state.busy = false
            switch result {
            case .success(let entries):
                state.entries = entries
                if opening, entries.count == 1, !state.openedOnly, state.page == .list {
                    state.openedOnly = true
                    open(entries[0].id)
                }
            case .failure(let failure):
                state.entries = []
                EnsembleAccount.report(model, failure)
            }
        }
    }

    private func open(_ productionId: String) {
        if productionId != state.openId {
            state.sceneChoice = -1
        }
        state.page = .detail
        state.openId = productionId
        state.busy = true
        ensemble.load(productionId) { result in
            switch result {
            case .success(let production):
                state.production = production
                saveLocalCopy(production)
                loadMembers()
            case .failure(let failure):
                state.busy = false
                EnsembleAccount.report(model, failure)
                showList()
            }
        }
    }

    private func loadMembers() {
        guard let production = state.production else {
            return
        }
        ensemble.members(production.id) { result in
            state.busy = false
            switch result {
            case .success(let members):
                state.members = members
                state.recordings.rememberCast(production.id, members)
                syncRecordings(nil)
            case .failure(let failure):
                state.members = []
                EnsembleAccount.report(model, failure)
            }
        }
    }

    private func syncRecordings(_ then: (() -> Void)?) {
        guard let id = state.production?.id else {
            return
        }
        state.recordings.sync(id) { _ in
            guard state.production?.id == id else {
                return
            }
            if let then {
                then()
            } else {
                state.objectWillChange.send()
            }
        }
    }

    // MARK: Sign-in

    private var signIn: some View {
        TabScreen(tab: .team, header: { EmptyView() }) {
            tabTitle()
            PageTitle(title: L(state.pendingCode == nil ? "ensemble_sign_in_title" : "ensemble_invited_title"),
                      subtitle: L("ensemble_sign_in_body"))
            if state.busy {
                spinner
            } else {
                Styled(L("ensemble_name_label"), .label, Palette.textSecondary).padding(.top, 28)
                MemoField(hint: L("ensemble_name_hint"), text: $typedName, limit: EnsembleRules.maxNameLength,
                          capitalization: .words, error: nameError)
                    .padding(.top, 8)
                MemoButton(L(state.pendingCode == nil ? "ensemble_start" : "ensemble_join_action"), icon: "ic_next",
                           kind: .primary, fill: true, action: startIdentity)
                    .padding(.top, 20)
                Styled(L("ensemble_device_note"), .caption, Palette.textTertiary).padding(.top, 14)
                SectionLabel(key: "ensemble_returning")
                AppleSignInButton { connect(.apple) }
                    .padding(.top, 10)
                MemoButton(L("ensemble_sign_in"), icon: "ic_person", kind: .tonal, fill: true) { connect(.google) }
                    .padding(.top, 10)
                Styled(L("ensemble_privacy_note"), .caption, Palette.textTertiary).padding(.top, 16)
            }
        }
    }

    private var spinner: some View {
        ProgressView().tint(Palette.accent).scaleEffect(1.4).frame(maxWidth: .infinity).padding(.top, 40)
    }

    private func startIdentity() {
        let name = EnsembleRules.cleanName(typedName)
        if name.isEmpty {
            nameError = L("ensemble_name_needed")
            return
        }
        nameError = nil
        state.busy = true
        ensemble.start(name: name) { result in
            state.busy = false
            switch result {
            case .success:
                afterSignIn()
            case .failure(let failure):
                EnsembleAccount.report(model, failure)
            }
        }
    }

    private func afterSignIn() {
        state.signedIn = true
        if let code = state.pendingCode {
            join(code)
        } else {
            showList()
        }
    }

    private func connect(_ provider: EnsembleAccount.Provider) {
        let linking = ensemble.user != nil
        EnsembleAccount.connect(provider, model, busy: { state.busy = true }) { connection in
            state.busy = false
            state.signedIn = ensemble.user != nil
            if connection == .signedIn && !linking {
                afterSignIn()
            } else if connection == .signedIn {
                showList()
            } else {
                state.objectWillChange.send()
            }
        }
    }

    private func accountChanged() {
        state.signedIn = ensemble.user != nil
        if !state.signedIn {
            state.entries = nil
            state.page = .list
        } else if state.production != nil {
            loadMembers()
        } else {
            state.objectWillChange.send()
        }
    }

    private func showAccount() {
        var buttons = [DialogButton(label: L("ensemble_rename")) {
            EnsembleAccount.askName(model) { accountChanged() }
        }]
        if ensemble.linked {
            buttons.append(DialogButton(label: L("ensemble_sign_out"), role: .destructive) {
                EnsembleAccount.confirmSignOut(model) { accountChanged() }
            })
        } else {
            buttons.append(DialogButton(label: L("ensemble_link_apple")) { connect(.apple) })
            buttons.append(DialogButton(label: L("ensemble_link")) { connect(.google) })
        }
        buttons.append(DialogButton(label: L("account_delete"), role: .destructive) {
            EnsembleAccount.confirmDelete(model) { accountChanged() }
        })
        buttons.append(DialogButton(label: L("cancel"), role: .cancel))
        model.alert(ensemble.name.isEmpty ? L("ensemble_account") : ensemble.name, EnsembleAccount.status(ensemble), buttons)
    }

    // MARK: List

    private var list: some View {
        TabScreen(tab: .team, header: { EmptyView() }) {
            tabTitle("ensemble_account", action: showAccount)
            if state.busy || state.entries == nil {
                spinner
            } else if let entries = state.entries {
                if entries.isEmpty {
                    Card(color: Palette.violetContainer, padding: EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 20)) {
                        Styled(L("ensemble_sign_in_title"), .title)
                        Styled(L("ensemble_empty"), .body, Palette.violetText).padding(.top, 4)
                    }
                    .padding(.top, 12)
                }
                ForEach(entries, id: \.id) { entry in
                    Card(color: Palette.violetContainer, padding: EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 16),
                         action: { open(entry.id) }) {
                        HStack(spacing: 8) {
                            Serif(entry.title.isEmpty ? L("imported_title") : entry.title, 22, Palette.text, .medium, spacing: 0)
                                .lineLimit(2)
                                .multilineTextAlignment(.leading)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Icon(name: "ic_chevron_right", color: Palette.violet, size: 22)
                        }
                    }
                    .padding(.top, 10)
                }
                joinRows
            }
        }
    }

    /// Joining with a code and starting a group, under the groups there are.
    private var joinRows: some View {
        RowGroup {
            ListRow(icon: "ic_people", title: L("ensemble_join"), value: L("team_join_detail"), action: askCode)
            RowDivider()
            ListRow(icon: "ic_add", title: L("team_new"), value: L("team_new_detail"), action: { state.page = .pick })
        }
        .padding(.top, 20)
    }

    private func askCode() {
        model.dialog = DialogItem(kind: .textInput(
            title: L("ensemble_join"), message: nil, value: "", hint: L("ensemble_join_hint"), limit: 12,
            words: false, confirm: L("ensemble_join_action")) { code in
                DispatchQueue.main.async { join(code) }
                return nil
            })
    }

    private func join(_ code: String) {
        state.pendingCode = nil
        state.busy = true
        ensemble.lookUp(code) { result in
            switch result {
            case .success(let productionId):
                state.busy = false
                whenGroupAllowed(productionId) { joinNow(code) }
            case .failure:
                // Joining reports a wrong code or no connection the usual way.
                joinNow(code)
            }
        }
    }

    /// Runs next when the user may be in one more group: always with Premium, otherwise only
    /// while they are in none. When their groups cannot be read it goes ahead; creating or
    /// joining fails offline anyway.
    private func whenGroupAllowed(_ target: String?, _ next: @escaping () -> Void) {
        if model.subscription.premium {
            next()
            return
        }
        state.busy = true
        ensemble.list { result in
            state.busy = false
            switch result {
            case .success(let entries):
                state.entries = entries
                if EnsembleRules.mayAddGroup(premium: false, current: entries.map(\.id), target: target) {
                    next()
                } else {
                    model.alert(L("ensemble_more_groups_title"), L("ensemble_more_groups_message"), [
                        DialogButton(label: L("paywall_open")) { model.openPremium() },
                        DialogButton(label: L("cancel"), role: .cancel),
                    ])
                }
            case .failure:
                next()
            }
        }
    }

    private func joinNow(_ code: String) {
        state.busy = true
        ensemble.join(code) { result in
            state.busy = false
            switch result {
            case .success(let productionId):
                open(productionId)
            case .failure(let failure):
                EnsembleAccount.report(model, failure)
                refreshList()
            }
        }
    }

    // MARK: Share a text

    private var pick: some View {
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: L("ensemble_share"), navigate: showList) }) {
            PageTitle(title: L("ensemble_pick_text"), subtitle: L("ensemble_pick_text_detail"))
            if state.busy {
                spinner
            } else {
                let shareable = model.library.list().filter {
                    !$0.id.hasPrefix(EnsembleRules.localPrefix) && $0.category.hasRoles && !ScriptScene.parse($0.text).roles.isEmpty
                }
                if shareable.isEmpty {
                    noTexts
                } else {
                    ForEach(Array(shareable.enumerated()), id: \.element.id) { index, script in
                        let parsed = ScriptScene.parse(script.text)
                        Card(action: { share(script) }) {
                            Styled(script.title.isEmpty ? L("imported_title") : script.title, .subtitle)
                            Styled(P("role_count", parsed.roles.count) + " · " + P("line_count", parsed.lines.count),
                                   .body, Palette.textSecondary)
                                .padding(.top, 3)
                        }
                        .padding(.top, index == 0 ? 24 : 8)
                    }
                    MemoButton(L("ensemble_add_text"), icon: "ic_add", kind: .tonal, fill: true) { model.home.startTextForEnsemble() }
                        .padding(.top, 16)
                }
            }
        }
    }

    private var noTexts: some View {
        VStack(alignment: .leading, spacing: 0) {
            Card(padding: EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 20)) {
                IconTile(icon: "ic_texts", tint: Palette.accent, background: Palette.accentContainer, size: 48)
                Styled(L("ensemble_no_texts_title"), .title).padding(.top, 16)
                Styled(L("ensemble_no_texts"), .body, Palette.textSecondary).padding(.top, 6)
                MemoButton(L("ensemble_add_text"), icon: "ic_add", kind: .primary, fill: true) { model.home.startTextForEnsemble() }
                    .padding(.top, 20)
                MemoButton(L("ensemble_share_sample"), icon: "ic_play", kind: .tonal, fill: true, action: shareSample)
                    .padding(.top, 10)
            }
            .padding(.top, 24)
            Styled(L("ensemble_invited_question"), .body, Palette.textSecondary).padding(.top, 24)
            MemoButton(L("ensemble_join"), icon: "ic_people", kind: .text, action: askCode).padding(.top, 4)
        }
    }

    private func shareSample() {
        share(Script(id: "sample", title: L("sample_title"), text: L("sample_script"), category: .roleRehearsal,
                     language: Strings.interfaceLanguage))
    }

    private func share(_ script: Script) {
        whenGroupAllowed(nil) {
            let suggested = script.title.isEmpty ? L("imported_title") : script.title
            askGroupName(L("ensemble_group_name_title"), suggested) { name in
                create(script, name)
            }
        }
    }

    private func askGroupName(_ title: String, _ suggested: String, _ chosen: @escaping (String) -> Void) {
        model.dialog = DialogItem(kind: .textInput(
            title: title, message: nil, value: suggested, hint: "", limit: 80, words: false, confirm: L("ok")) { typed in
                let name = JText.collapse(JText.trim(typed))
                if name.isEmpty {
                    return L("ensemble_group_name_needed")
                }
                DispatchQueue.main.async { chosen(name) }
                return nil
            })
    }

    private func create(_ script: Script, _ title: String) {
        state.busy = true
        ensemble.create(title: title, text: script.text, category: script.category, language: script.language) { result in
            state.busy = false
            switch result {
            case .success(let productionId):
                model.library.rekey(script.id, to: EnsembleRules.localPrefix + productionId, title: title)
                open(productionId)
            case .failure(let failure):
                EnsembleAccount.report(model, failure)
            }
        }
    }

    // MARK: Group

    private var isOwner: Bool {
        guard let production = state.production, let uid = ensemble.uid else {
            return false
        }
        return uid == production.ownerUid
    }

    private var me: EnsembleController.Member? {
        guard let uid = ensemble.uid else {
            return nil
        }
        return state.members?.first { $0.uid == uid }
    }

    private func memberName(_ member: EnsembleController.Member) -> String {
        let name = member.name.isEmpty ? L("ensemble_unnamed") : member.name
        return me?.uid == member.uid ? L("ensemble_you", name) : name
    }

    private var onlyGroup: Bool {
        state.entries?.count == 1
    }

    private var detail: some View {
        TabScreen(tab: .team, header: {
            if !onlyGroup || state.production == nil || state.members == nil || state.busy {
                TopBar(icon: "ic_back", title: nil, navigate: showList) {
                    if state.production != nil && state.members != nil && !state.busy {
                        BarAction(icon: "ic_more", label: "team_options", action: showGroupActions)
                    }
                }
            }
        }) {
            if let production = state.production, let members = state.members, !state.busy {
                if onlyGroup {
                    tabTitle("team_options", action: showGroupActions)
                }
                groupContent(production, members)
            } else {
                spinner
            }
        }
    }

    @ViewBuilder private func groupContent(_ production: EnsembleController.Production, _ members: [EnsembleController.Member]) -> some View {
        let parsed = production.category.parse(production.text, narrator: L("solo_role"))
        let mine = me?.roles ?? []
        Card(color: Palette.violetContainer, padding: EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 20)) {
            Serif(production.title, 28, Palette.text, .medium, spacing: 1)
            Styled(P("team_members", members.count)
                + (mine.isEmpty ? "" : " · " + L("team_your_roles", properNames(mine, production))), .body, Palette.violetText)
                .padding(.top, 3)
            invitePill(production).padding(.top, 18)
            MemoButton(L("team_rehearse"), icon: "ic_play", kind: .primary, fill: true, height: 56) { rehearse(mine.first) }
                .padding(.top, 14)
        }
        .padding(.top, 8)

        RowGroup {
            if !mine.isEmpty {
                let own = EnsembleRules.ownLines(parsed, roles: mine)
                let done = own.filter {
                    state.recordings.mine(production.id, EnsembleRules.lineKey(role: $0.line.role, text: $0.line.text)) != nil
                }.count
                ListRow(icon: "ic_mic", title: L("record_title"), value: L("record_progress", done, own.count),
                        action: { state.recordingFor = (production, mine) })
                RowDivider()
            }
            ListRow(icon: "ic_person", title: L("ensemble_my_roles"),
                    value: mine.isEmpty ? L("ensemble_choose_roles") : properNames(mine, production),
                    action: { chooseRoles(parsed.roles, mine) })
            if parsed.sections.contains(where: { !$0.title.isEmpty }) {
                RowDivider()
                ValueRow(icon: "ic_list", title: L("scene_title"), value: sceneLabel(parsed, state.sceneChoice),
                         action: { chooseScene(parsed) })
            }
        }
        .padding(.top, 16)
        Styled(L("ensemble_recordings_hint"), .caption, Palette.textTertiary).padding(.top, 10)

        SectionLabel(key: "team_who")
        RowGroup {
            ForEach(Array(parsed.roles.enumerated()), id: \.offset) { index, role in
                let actors = members.filter { $0.roles.contains(role) }.map(memberName)
                if index > 0 {
                    RowDivider()
                }
                castRow(properNames([role], production),
                        actors.isEmpty ? L("ensemble_role_open") : actors.joined(separator: ", "), open: actors.isEmpty)
            }
            ForEach(members.filter { $0.roles.isEmpty }, id: \.uid) { member in
                RowDivider()
                castRow(memberName(member), L("ensemble_no_roles"), open: false)
            }
        }
        .padding(.top, 12)
        if onlyGroup {
            joinRows
        }
    }

    /// The group's code: a tap copies it, the button sends it.
    private func invitePill(_ production: EnsembleController.Production) -> some View {
        HStack(spacing: 8) {
            Button(action: {
                UIPasteboard.general.string = production.inviteCode
                model.notifyKey("ensemble_code_copied")
            }) {
                VStack(alignment: .leading, spacing: 0) {
                    Styled(L("ensemble_invite_code"), .caption, Palette.textSecondary)
                    Text(production.inviteCode)
                        .font(.app(22, .bold))
                        .tracking(2.6)
                        .foregroundColor(Palette.text)
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(L("ensemble_invite_code") + ": " + production.inviteCode + ". " + L("ensemble_copy_code"))
            Button(action: { sendCode(production) }) {
                HStack(spacing: 8) {
                    Icon(name: "ic_share", color: Palette.onViolet, size: 20)
                    Styled(L("team_send"), .subtitle, Palette.onViolet)
                }
                .fixedSize()
                .padding(.horizontal, 18)
                .frame(minHeight: 48)
                .background(Capsule().fill(Palette.violet))
                .contentShape(Capsule())
            }
            .buttonStyle(PressStyle(shape: ErasedShape(Capsule()), tint: Color.black.opacity(0.2)))
            .accessibilityLabel(L("ensemble_send_code"))
        }
        .padding(EdgeInsets(top: 9, leading: 18, bottom: 9, trailing: 9))
        .background(RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Palette.background))
    }

    private func sendCode(_ production: EnsembleController.Production) {
        state.sharing = InviteText(text: L("ensemble_share_message", production.title, production.inviteCode) + "\n"
            + EnsembleRules.invitePage + production.inviteCode)
    }

    private func castRow(_ name: String, _ value: String, open: Bool) -> some View {
        HStack(spacing: 12) {
            Styled(name, .subtitle).frame(maxWidth: .infinity, alignment: .leading)
            Styled(value, open ? .subtitle : .bodyLarge, open ? Palette.accent : Palette.textSecondary)
                .multilineTextAlignment(.trailing)
                .frame(maxWidth: 180, alignment: .trailing)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
        .frame(minHeight: 56)
        .accessibilityElement(children: .combine)
    }

    private func properNames(_ roles: [String], _ production: EnsembleController.Production) -> String {
        roles.map { RoleNames.proper($0, locale: production.language.locale) }.joined(separator: ", ")
    }

    private func sceneLabel(_ parsed: ScriptScene, _ index: Int) -> String {
        guard parsed.sections.indices.contains(index) else {
            return L("record_whole_text")
        }
        let title = parsed.sections[index].title
        return title.isEmpty ? L("scene_title") + " \(index + 1)" : title
    }

    /// Picks the scene that recording and Rehearse start in.
    private func chooseScene(_ parsed: ScriptScene) {
        let options = (-1..<parsed.sections.count).map { sceneLabel(parsed, $0) }
        model.choose(L("scene_title"), options, selected: state.sceneChoice + 1) { picked in
            state.sceneChoice = picked - 1
        }
    }

    private func chooseRoles(_ roles: [String], _ mine: [String]) {
        multiRoles = RoleChoice(roles: roles, chosen: Set(mine))
    }

    @State private var multiRoles: RoleChoice?

    private func saveRoles(_ roles: [String]) {
        guard let production = state.production else {
            return
        }
        state.busy = true
        ensemble.setRoles(production.id, roles: roles) { result in
            if case .failure(let failure) = result {
                state.busy = false
                EnsembleAccount.report(model, failure)
            } else {
                loadMembers()
            }
        }
    }

    private func showGroupActions() {
        guard let production = state.production else {
            return
        }
        let owner = isOwner
        model.dialog = DialogItem(kind: .group(GroupActions(
            title: production.title, code: production.inviteCode, account: ensemble.name, owner: owner,
            rename: { askGroupName(L("ensemble_rename_group"), production.title) { renameGroup($0) } },
            send: { sendCode(production) },
            openAccount: showAccount,
            leave: { confirmLeaveOrDelete(owner) })))
    }

    private func confirmLeaveOrDelete(_ owner: Bool) {
        guard let production = state.production else {
            return
        }
        model.alert(nil, L(owner ? "ensemble_delete_confirm" : "ensemble_leave_confirm", production.title), [
            DialogButton(label: L(owner ? "ensemble_delete" : "ensemble_leave"), role: .destructive) {
                leaveOrDelete(owner)
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    private func renameGroup(_ name: String) {
        guard let target = state.production else {
            return
        }
        state.busy = true
        ensemble.rename(production: target.id, title: name) { result in
            state.busy = false
            if case .failure(let failure) = result {
                EnsembleAccount.report(model, failure)
            } else {
                open(target.id)
            }
        }
    }

    private func leaveOrDelete(_ owner: Bool) {
        guard let target = state.production else {
            return
        }
        state.busy = true
        let callback: EnsembleController.Callback<Void> = { result in
            state.busy = false
            switch result {
            case .success:
                model.library.rekey(EnsembleRules.localPrefix + target.id, to: UUID().uuidString.lowercased(),
                                    title: target.title)
                state.recordings.forget(target.id)
                showList()
            case .failure(let failure):
                EnsembleAccount.report(model, failure)
            }
        }
        if owner {
            ensemble.delete(target, callback)
        } else {
            ensemble.leave(target.id, callback)
        }
    }

    /// Keeps the shared text in the library, so rehearsals work offline.
    private func saveLocalCopy(_ value: EnsembleController.Production) {
        if let uid = ensemble.uid, uid == value.ownerUid {
            for script in model.library.list() where !script.id.hasPrefix(EnsembleRules.localPrefix) && script.text == value.text {
                if model.library.list().contains(where: { $0.id == EnsembleRules.localPrefix + value.id }) {
                    model.library.delete(script.id)
                } else {
                    model.library.rekey(script.id, to: EnsembleRules.localPrefix + value.id, title: value.title)
                }
            }
        }
        model.library.put(id: EnsembleRules.localPrefix + value.id, title: value.title, text: value.text,
                          category: value.category, language: value.language)
    }

    private func rehearse(_ role: String?) {
        guard let production = state.production else {
            return
        }
        state.busy = true
        syncRecordings {
            state.busy = false
            saveLocalCopy(production)
            model.home.openEnsembleCopy(EnsembleRules.localPrefix + production.id, role: role, section: state.sceneChoice)
        }
    }
}

/// The roles offered in the multi-choice sheet.
struct RoleChoice: Identifiable {
    let id = UUID()
    let roles: [String]
    let chosen: Set<String>
}

/// Choosing several roles at once.
struct MultiChoiceSheet: View {
    let title: String
    let options: [String]
    @State var chosen: Set<String>
    let done: ([String]?) -> Void

    var body: some View {
        DialogFrame(title: title) {
            ForEach(options, id: \.self) { option in
                Button {
                    if chosen.contains(option) {
                        chosen.remove(option)
                    } else {
                        chosen.insert(option)
                    }
                } label: {
                    HStack(spacing: 16) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 4).strokeBorder(chosen.contains(option) ? Palette.accent
                                : Palette.textSecondary, lineWidth: 2)
                            if chosen.contains(option) {
                                RoundedRectangle(cornerRadius: 4).fill(Palette.accent)
                                Icon(name: "ic_check", color: Palette.onAccent, size: 16)
                            }
                        }
                        .frame(width: 20, height: 20)
                        Text(option).font(.app(16)).foregroundColor(Palette.text)
                        Spacer()
                    }
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        } buttons: {
            MemoButton(L("cancel"), kind: .text) { done(nil) }
            MemoButton(L("ok"), kind: .text) { done(options.filter(chosen.contains)) }
        }
        .preferredColorScheme(.dark)
        .presentationDetents([.medium, .large])
    }
}

/// Apple's own "Sign in with Apple" button, as its guidelines ask, in the app's dark style.
struct AppleSignInButton: View {
    let action: () -> Void

    var body: some View {
        ZStack {
            SignInWithAppleButton(.signIn, onRequest: { _ in }, onCompletion: { _ in })
                .signInWithAppleButtonStyle(.white)
                .allowsHitTesting(false)
            // The sign-in itself runs through EnsembleController.connectApple, which also links accounts.
            Color.clear.contentShape(Rectangle()).onTapGesture(perform: action)
        }
        .frame(height: 50)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L("ensemble_sign_in_apple"))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(.default) { action() }
    }
}
