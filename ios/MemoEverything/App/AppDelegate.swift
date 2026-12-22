import UIKit

/// UIKit's application delegate, connected to the SwiftUI app by `@UIApplicationDelegateAdaptor`
/// in `MemoEverythingApp`. It sets up what must be ready before the first screen and receives the
/// system events SwiftUI does not pass on.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        // Ensemble rehearsal needs the Firebase project file (ios/GoogleService-Info.plist); without
        // it the feature stays hidden.
        EnsembleController.configure()
        AudioSessions.usePlayback()
        return true
    }

    /// The AI voice download finished while the app was closed.
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        if identifier == NeuralVoiceController.sessionIdentifier {
            NeuralVoiceController.shared.backgroundCompletion = completionHandler
        } else {
            completionHandler()
        }
    }
}
