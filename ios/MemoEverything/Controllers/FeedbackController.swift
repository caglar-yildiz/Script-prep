import StoreKit
import UIKit

/// Settings → Send feedback and Rate the app, and the review request after a few rehearsals.
/// A port of the Android `FeedbackController`: feedback is an email to the support address with the app
/// version and phone model filled in, since those are the first questions about any problem.
enum FeedbackController {
    /// The support address; the Android app and the Worker's SUPPORT_EMAIL use the same one.
    static let address = "cayildiz01@gmail.com"
    /// The app's App Store page, opened on its review form.
    static let reviewPage = URL(string: "https://apps.apple.com/app/id6840429903?action=write-review")!

    static func send(version: String) {
        let details = L("feedback_details", version, UIDevice.current.systemVersion, deviceModel,
                        Locale.current.identifier.replacingOccurrences(of: "_", with: "-"))
        var email = URLComponents()
        email.scheme = "mailto"
        email.path = address
        email.queryItems = [
            URLQueryItem(name: "subject", value: L("feedback_subject")),
            URLQueryItem(name: "body", value: "\n\n" + details),
        ]
        guard let url = email.url else {
            return
        }
        UIApplication.shared.open(url) { opened in
            if !opened {
                // No mail account: the support page in the browser has the address and other ways in.
                UIApplication.shared.open(StudioVoicesController.worker.appendingPathComponent("support"))
            }
        }
    }

    /// Opens the review form on the app's App Store page.
    static func rate() {
        UIApplication.shared.open(reviewPage)
    }

    /// Asks for a review in the App Store's own sheet over the app. iOS decides whether it appears
    /// (at most three times a year, never in TestFlight builds) and does not say whether the actor
    /// rated, so nothing follows it.
    @MainActor
    static func askForReview() {
        if let scene = UIApplication.shared.connectedScenes
            .first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene {
            AppStore.requestReview(in: scene)
        }
    }

    /// The hardware model, such as iPhone15,2, which tells the phone apart better than "iPhone".
    private static var deviceModel: String {
        var system = utsname()
        uname(&system)
        let machine = withUnsafeBytes(of: &system.machine) { bytes in
            String(decoding: bytes.prefix(while: { $0 != 0 }), as: UTF8.self)
        }
        return machine.isEmpty ? UIDevice.current.model : machine
    }
}
