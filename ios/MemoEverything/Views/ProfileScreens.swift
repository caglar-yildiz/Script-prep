import MemoCore
import SwiftUI

/// The profile: Premium, then short boxes; the longer settings open on their own screens.
struct ProfileScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let premium = model.subscription.premium
        let ensemble = EnsembleController.available ? EnsembleController.shared : nil
        let signedIn = ensemble?.user != nil
        TabScreen(tab: .profile, header: { EmptyView() }) {
            Styled(L("tab_profile"), .display).padding(.top, 8)
            if signedIn, let name = ensemble?.name, !name.isEmpty {
                Styled(name, .bodyLarge, Palette.textSecondary).padding(.top, 2)
            }
            Card(color: Palette.violetContainer, padding: EdgeInsets(top: 18, leading: 20, bottom: 18, trailing: 16),
                 action: model.openPremium) {
                HStack(spacing: 16) {
                    Icon(name: "ic_star", color: Palette.violet, size: 24)
                    VStack(alignment: .leading, spacing: 2) {
                        Styled(L(premium ? "premium_active_title" : "profile_premium"), .subtitle)
                        Styled(L(premium ? "premium_active_description" : "profile_premium_detail"), .body, Palette.violetText)
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Icon(name: "ic_chevron_right", color: Palette.violet, size: 22)
                }
            }
            .padding(.top, 16)

            SectionLabel(key: "settings_tab")
            RowGroup {
                ListRow(icon: "ic_volume", title: L("profile_voice"), value: L(voiceName), action: { model.show(.voiceSettings) })
                RowDivider()
                ListRow(icon: "ic_translate", title: L("language_title"), value: L(AppLanguage.current.labelKey),
                        action: model.settings.showLanguageOptions)
            }
            .padding(.top, 12)

            RowGroup {
                if let ensemble {
                    let linked = signedIn && ensemble.linked
                    ListRow(icon: "ic_person", title: L(linked ? "profile_account" : "profile_account_link"),
                            value: linked ? ensemble.email ?? "" : L("profile_account_detail"),
                            action: { model.show(.account) })
                    RowDivider()
                }
                ListRow(icon: "ic_file", title: L("profile_backup"), value: P("library_count", model.home.scripts.count),
                        action: { model.dialog = DialogItem(kind: .backup) })
            }
            .padding(.top, 14)

            RowGroup {
                ListRow(icon: "ic_feedback", title: L("feedback_title"), value: nil, action: model.settings.sendFeedback)
                RowDivider()
                ListRow(icon: "ic_info", title: L("settings_about"), value: L("profile_about_detail"),
                        action: { model.dialog = DialogItem(kind: .about) })
            }
            .padding(.top, 14)
        }
    }

    private var voiceName: String {
        guard model.subscription.premium else {
            return "voice_engine_device"
        }
        switch model.cast.voiceEngine {
        case .device: return "voice_engine_device"
        case .ai: return "ai_voice_title"
        case .studio: return "studio_title"
        }
    }
}

/// Which device voice reads each language, and the AI voice.
struct VoiceSettingsScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        let target = model.settings.settingsLanguage ?? Strings.interfaceLanguage
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: L("profile_voice"), navigate: model.back) }) {
            Styled(L("voice_settings_description"), .body, Palette.textSecondary)
            RowGroup {
                ListRow(icon: "ic_translate", title: L("voice_language"), value: L(target.labelKey), action: {
                    model.settings.chooseLanguage(target) { model.settings.settingsLanguage = $0 }
                })
                RowDivider()
                if !model.settings.deviceVoiceAvailable(target) {
                    ListRow(icon: "ic_volume", title: L("voice_settings"), value: L("speech_unavailable"), action: nil)
                } else {
                    let voices = model.settings.offlineVoices(target)
                    let selected = model.settings.selectedVoiceIndex(target)
                    let current = selected == 0 ? L("voice_default")
                        : model.settings.voiceOptionLabel(selected, voices[selected - 1])
                    if voices.count <= 1 {
                        ListRow(icon: "ic_volume", title: L("voice_choose"),
                                value: current + "\n" + L("voice_no_alternatives"), action: nil)
                    } else {
                        ListRow(icon: "ic_volume", title: L("voice_choose"), value: current, action: model.settings.showVoiceOptions)
                    }
                    RowDivider()
                    ListRow(icon: "ic_play", title: L("voice_preview"), value: target.sample, action: model.settings.previewVoice)
                }
            }
            .padding(.top, 12)
            AiVoiceSettings()
        }
    }
}

/// Settings: the AI voice download, switch, preview and removal.
struct AiVoiceSettings: View {
    @EnvironmentObject var model: AppViewModel
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        let size = L("ai_voice_size", model.cast.downloadMegabytes)
        SectionLabel(key: "ai_voice_title")
        Styled(L("ai_voice_description"), .body, Palette.textSecondary).padding(.top, 8)
        RowGroup {
            if !NeuralVoiceController.isSupported {
                ListRow(icon: "ic_star", title: L("ai_voice_title"), value: L("ai_voice_unsupported"), action: nil)
            } else if !model.subscription.premium {
                ListRow(icon: "ic_star", title: L("ai_voice_title"), value: size,
                        action: { model.subscription.showPaywall("ai_voice_title") }) { PremiumBadge() }
            } else {
                switch neural.state {
                case .notInstalled:
                    ListRow(icon: "ic_star", title: L("ai_voice_download"), value: size, action: model.cast.confirmAiDownload)
                case .downloading:
                    DownloadProgress()
                case .failed:
                    ListRow(icon: "ic_star", title: L("ai_voice_failed"),
                            value: L("ai_voice_failed_detail", neural.lastError) + "\n" + L("ai_voice_retry"),
                            action: neural.retry)
                default:
                    ListRow(icon: "ic_star", title: L("voice_engine_title"),
                            value: L(model.cast.voiceEngine == .device ? "voice_engine_device"
                                     : model.cast.voiceEngine == .ai ? "ai_voice_title" : "studio_title"),
                            action: model.cast.chooseVoiceEngine)
                    RowDivider()
                    ListRow(icon: "ic_play", title: L("voice_preview"),
                            value: neural.isReady ? L("ai_voice_preview_detail", model.cast.aiVoiceName(0)) : L("ai_voice_loading"),
                            action: { model.cast.previewAiVoice(0) })
                    RowDivider()
                    ListRow(icon: "ic_delete", title: L("ai_voice_delete"), value: size, action: model.cast.confirmAiDelete)
                }
            }
        }
        .padding(.top, 12)
    }
}

/// Download status that updates itself while the files arrive.
struct DownloadProgress: View {
    @ObservedObject var neural = NeuralVoiceController.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ListRow(icon: "ic_star", title: L("ai_voice_title"), value: L("ai_voice_keep_open"), action: nil) {
                MemoButton(L("cancel"), kind: .text) { neural.cancelDownload() }
            }
            Styled(neural.waitingForNetwork ? L("ai_voice_waiting") : L("ai_voice_downloading", neural.progress),
                   .label, Palette.accent)
                .padding(.horizontal, 16)
                .padding(.bottom, 6)
            ProgressLine(done: neural.progress, total: 100)
                .padding(.horizontal, 16)
                .padding(.bottom, 12)
        }
    }
}

struct AccountScreen: View {
    @EnvironmentObject var model: AppViewModel

    var body: some View {
        ScreenFrame(bar: { TopBar(icon: "ic_back", title: L("profile_account"), navigate: model.back) }) {
            EnsembleAccountSection()
        }
    }
}

/// Settings: the ensemble identity, Google linking and sign-in, name and sign-out.
struct EnsembleAccountSection: View {
    @EnvironmentObject var model: AppViewModel
    @State private var refresh = 0

    var body: some View {
        if EnsembleController.available {
            let ensemble = EnsembleController.shared
            Styled(EnsembleAccount.status(ensemble), .body, Palette.textSecondary).padding(.top, 8)
                .id(refresh)
            RowGroup {
                if ensemble.user == nil {
                    ListRow(icon: "ic_people", title: L("ensemble_title"), value: L("ensemble_home_detail"),
                            action: { model.home.openEnsemble() })
                    RowDivider()
                    ListRow(icon: "ic_person", title: L("ensemble_sign_in_apple"), value: L("ensemble_returning"), action: {
                        EnsembleAccount.connect(.apple, model) { refresh += 1 }
                    })
                    RowDivider()
                    ListRow(icon: "ic_person", title: L("ensemble_sign_in"), value: L("ensemble_returning"), action: {
                        EnsembleAccount.connect(.google, model) { refresh += 1 }
                    })
                } else {
                    let name = ensemble.name
                    ListRow(icon: "ic_person", title: L("ensemble_rename"),
                            value: name.isEmpty ? L("ensemble_unnamed") : name, action: {
                        EnsembleAccount.askName(model) { refresh += 1 }
                    })
                    RowDivider()
                    if ensemble.linked {
                        ListRow(icon: "ic_close", title: L("ensemble_sign_out"), value: ensemble.email, action: {
                            EnsembleAccount.confirmSignOut(model) { refresh += 1 }
                        })
                    } else {
                        ListRow(icon: "ic_people", title: L("ensemble_link_apple"), value: L("ensemble_link_detail"), action: {
                            EnsembleAccount.connect(.apple, model) { refresh += 1 }
                        })
                        RowDivider()
                        ListRow(icon: "ic_people", title: L("ensemble_link"), value: L("ensemble_link_detail"), action: {
                            EnsembleAccount.connect(.google, model) { refresh += 1 }
                        })
                    }
                    RowDivider()
                    ListRow(icon: "ic_delete", title: L("account_delete"), value: L("account_delete_detail"), action: {
                        EnsembleAccount.confirmDelete(model) { refresh += 1 }
                    })
                }
            }
            .padding(.top, 10)
            .id(refresh)
        }
    }
}

// MARK: - Premium

struct PremiumScreen: View {
    @EnvironmentObject var model: AppViewModel
    @State private var monthlyChosen = false
    /// The tier chosen: Premium Plus rather than Premium.
    @State private var plusChosen = false

    private var billing: BillingController {
        model.billing
    }

    private var plusOffered: Bool {
        BillingController.plusProducts.contains { billing.plan($0) != nil }
    }

    /// A Premium owner may move up to Premium Plus.
    private var upgrade: Bool {
        model.subscription.premium && Premium.isPurchased && !billing.ownsPlus && plusOffered
    }

    /// The yearly and monthly products of the tier shown.
    private var products: (yearly: String, monthly: String) {
        upgrade || (plusChosen && plusOffered)
            ? (BillingController.plusYearlyProduct, BillingController.plusMonthlyProduct)
            : (BillingController.yearlyProduct, BillingController.monthlyProduct)
    }

    /// The plan the button buys: the yearly one unless the monthly one was picked.
    private var chosen: BillingController.Plan? {
        let yearly = billing.plan(products.yearly)
        let monthly = billing.plan(products.monthly)
        return monthlyChosen && monthly != nil || yearly == nil ? monthly : yearly
    }

    var body: some View {
        let active = model.subscription.premium
        ScreenFrame(bar: {
            TopBar(icon: "ic_close", title: nil, navigate: { model.show(model.premiumReturn, remember: false) })
        }, content: {
            Styled(L(!active ? "premium_headline" : billing.ownsPlus ? "premium_plus_active_title" : "premium_active_title"),
                   .display)
            if active {
                Styled(L("premium_active_description"), .bodyLarge, Palette.textSecondary).padding(.top, 6)
            }
            VStack(spacing: 0) {
                feature("ic_volume", "premium_voices")
                feature("ic_mic", "premium_voice_cue")
                feature("ic_video", "premium_video")
                feature("ic_insights", "premium_review")
            }
            .padding(.top, 12)
            if active {
                Styled(L("premium_where"), .body, Palette.textTertiary).padding(.top, 16)
                if Premium.isPurchased {
                    MemoButton(L("billing_manage"), kind: .outline, fill: true) { billing.manageSubscription() }
                        .padding(.top, 20)
                }
                if upgrade {
                    // Premium owners can move up to Premium Plus for more scripts a month.
                    Styled(L("premium_upgrade"), .title).padding(.top, 28)
                    Styled(L("tier_plus_detail"), .body, Palette.textSecondary).padding(.top, 4)
                    plans
                }
            } else {
                tiers
                plans
            }
            if Premium.canSwitchForTesting {
                let testing = Premium.isTesting
                Card {
                    Styled(L("premium_test_title"), .subtitle)
                    Styled(L("premium_test_description"), .body, Palette.textSecondary).padding(.top, 6)
                    MemoButton(L(testing ? "premium_switch_off" : "premium_switch_on"), kind: .tonal) {
                        model.subscription.setPremiumTesting(!testing)
                    }
                    .padding(.top, 12)
                }
                .padding(.top, 24)
            }
        }, footer: {
            if !active || upgrade {
                FooterBar {
                    if let chosen {
                        MemoButton(L(upgrade ? "premium_upgrade" : "premium_go"), kind: .primary, fill: true, height: 56) {
                            model.subscription.purchase(chosen)
                        }
                        .padding(.bottom, 10)
                    }
                    Styled(L("premium_cancel_any"), .caption, Palette.textSecondary).multilineTextAlignment(.center)
                    MemoButton(L("billing_restore"), kind: .text, fill: true, height: 44) {
                        billing.restore()
                        model.notifyKey("billing_loading")
                    }
                }
            }
        })
    }

    private func feature(_ icon: String, _ key: String) -> some View {
        HStack(alignment: .top, spacing: 16) {
            Icon(name: icon, color: Palette.violet, size: 28)
            VStack(alignment: .leading, spacing: 2) {
                Styled(L(key), .subtitle)
                Styled(L(key + "_description"), .body, Palette.textSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 11)
        .accessibilityElement(children: .combine)
    }

    /// Premium or Premium Plus, each with how many scripts a month it gives studio voices for;
    /// a choice only while the store sells both.
    @ViewBuilder private var tiers: some View {
        if plusOffered {
            tierCard("tier_premium", "tier_premium_detail", on: !plusChosen) { plusChosen = false }
                .padding(.top, 20)
            tierCard("tier_plus", "tier_plus_detail", on: plusChosen) { plusChosen = true }
                .padding(.top, 10)
        } else if chosen != nil {
            // Only Premium is sold: nothing to choose, but its monthly allowance is still said.
            Styled(L("tier_premium_detail"), .body, Palette.textSecondary).padding(.top, 20)
        }
    }

    private func tierCard(_ name: String, _ detail: String, on: Bool, pick: @escaping () -> Void) -> some View {
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        return Button(action: pick) {
            VStack(alignment: .leading, spacing: 0) {
                Styled(L(name), .title)
                Styled(L(detail), .body, on ? Palette.onAccentContainer : Palette.textSecondary)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .background(shape.fill(on ? Palette.accentContainer : Palette.background))
            .overlay(shape.strokeBorder(on ? Palette.accent : Palette.surfaceHighest, lineWidth: 2))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
        .accessibilityLabel(L(name) + ", " + L(detail))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    /// The subscription plans from the App Store, or why they cannot be shown.
    @ViewBuilder private var plans: some View {
        if billing.pending {
            Styled(L("billing_pending"), .bodyLarge, Palette.onAccentContainer).padding(.top, 10)
        }
        if let chosen {
            if let yearly = billing.plan(products.yearly) {
                planCard(yearly, "plan_yearly", best: true, on: chosen.id == yearly.id) { monthlyChosen = false }
                    .padding(.top, 20)
            }
            if let monthly = billing.plan(products.monthly) {
                planCard(monthly, "plan_monthly", best: false, on: chosen.id == monthly.id) { monthlyChosen = true }
                    .padding(.top, 10)
            }
        } else {
            let loading = billing.status == .connecting
            Card {
                HStack(spacing: 14) {
                    if loading {
                        ProgressView().tint(Palette.accent).frame(width: 24, height: 24)
                    }
                    Styled(L(loading ? "billing_loading" : "billing_unavailable"), .body, Palette.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if !loading {
                        MemoButton(L("billing_retry"), kind: .text) { billing.connect() }
                    }
                }
            }
            .padding(.top, 20)
        }
        HStack(spacing: 4) {
            MemoButton(L("legal_privacy"), kind: .text) { Legal.open(Legal.privacy) }
            MemoButton(L("legal_terms"), kind: .text) { Legal.open(Legal.terms) }
        }
        .padding(.leading, -12)
        .padding(.top, 8)
    }

    private func planCard(_ plan: BillingController.Plan, _ name: String, best: Bool, on: Bool,
                          pick: @escaping () -> Void) -> some View {
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        let price = model.subscription.priceLabel(plan)
        let detail = [best ? L("plan_best_value") : nil, model.subscription.trialLabel(plan)].compactMap { $0 }
            .joined(separator: " · ")
        return Button(action: pick) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    Styled(L(name), .title)
                    if !detail.isEmpty {
                        Styled(detail, .body, on ? Palette.onAccentContainer : Palette.textSecondary)
                    }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                Styled(price, .subtitle).multilineTextAlignment(.trailing).frame(maxWidth: 170, alignment: .trailing)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .frame(minHeight: 68)
            .background(shape.fill(on ? Palette.accentContainer : Palette.background))
            .overlay(shape.strokeBorder(on ? Palette.accent : Palette.surfaceHighest, lineWidth: 2))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
        .accessibilityLabel([L(name), price, detail].filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
