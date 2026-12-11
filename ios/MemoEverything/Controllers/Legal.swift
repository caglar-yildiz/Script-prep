import Foundation
import UIKit

/// The privacy policy and terms of use, served by the studio voices Worker in the app's language.
enum Legal {
    private static let site = "https://memo-studio.cayildiz01.workers.dev"

    static var privacy: URL {
        page("privacy")
    }

    static var terms: URL {
        page("terms")
    }

    private static func page(_ name: String) -> URL {
        let language = Locale.preferredLanguages.first.map { String($0.prefix(2)) } ?? "en"
        return URL(string: "\(site)/\(name)?lang=\(language)")!
    }

    static func open(_ url: URL) {
        UIApplication.shared.open(url)
    }
}
