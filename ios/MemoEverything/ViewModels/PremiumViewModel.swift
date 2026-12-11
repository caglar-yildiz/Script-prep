import Combine
import Foundation

/// Premium: whether it is on, the paywall, and buying a plan through the App Store.
final class PremiumViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    @Published private(set) var premium = Premium.isActive

    func refreshPremium() {
        premium = Premium.isActive
    }

    func showPaywall(_ feature: String) {
        alert(L(feature), L("paywall_message", L(feature)), [
            DialogButton(label: L("paywall_open")) { self.app.openPremium() },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    func setPremiumTesting(_ active: Bool) {
        Premium.setTesting(active)
        refreshPremium()
        if !active {
            rehearsal.stopListening()
        }
        notifyKey(active ? "premium_now_on" : "premium_now_off")
    }

    func onBillingChanged() {
        studioVoices.subscriptionTransactions = billing.subscriptionTransactions
        refreshPremium()
        if !premium {
            rehearsal.stopListening()
        }
    }

    func purchase(_ plan: BillingController.Plan) {
        Task { @MainActor in
            if !(await billing.purchase(plan)) {
                notifyKey("billing_failed")
            }
            refreshPremium()
        }
    }

    func priceLabel(_ plan: BillingController.Plan) -> String {
        guard let period = plan.period, period.0 == 1 else {
            return plan.price
        }
        switch period.1 {
        case "W": return L("price_per_week", plan.price)
        case "M": return L("price_per_month", plan.price)
        case "Y": return L("price_per_year", plan.price)
        default: return plan.price
        }
    }

    func trialLabel(_ plan: BillingController.Plan) -> String? {
        guard let trial = plan.trial else {
            return nil
        }
        switch trial.1 {
        case "D": return P("trial_days", trial.0)
        case "W": return P("trial_weeks", trial.0)
        case "M": return P("trial_months", trial.0)
        default: return nil
        }
    }
}
