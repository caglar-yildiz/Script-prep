import BackgroundTasks
import UIKit

/// Keeps an import going after the user leaves the app. Reading scanned pages and having Gemini tidy
/// them takes minutes, and iOS suspends an app soon after it leaves the screen. From iOS 26 a
/// continued-processing task shows the import's progress in the system and lets it run to the end;
/// before that the app asks for the short extra time iOS gives every app.
final class ImportBackgroundController {
    static let shared = ImportBackgroundController()

    /// Each import's task has an identifier of its own under this prefix; Info.plist permits them.
    private static let prefix = (Bundle.main.bundleIdentifier ?? "com.memoeverything.app") + ".import."

    private var shortTask: UIBackgroundTaskIdentifier = .invalid
    private var identifier: String?
    /// The running continued-processing task (iOS 26), kept untyped for older systems.
    private var continued: AnyObject?
    private var fraction = 0.0

    private init() {}

    /// Starts keeping the app running for an import that has just begun. Call on the main thread.
    func begin(title: String, subtitle: String) {
        end(success: false)
        fraction = 0
        shortTask = UIApplication.shared.beginBackgroundTask(withName: "import") { [weak self] in
            self?.endShortTask()
        }
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            submitContinued(title: title, subtitle: subtitle)
        }
        #endif
    }

    /// Shows what the import is doing and how far it is (0 to 1, nil while unknown).
    func update(_ subtitle: String, progress: Double?) {
        if let progress {
            fraction = min(1, max(0, progress))
        }
        #if compiler(>=6.2)
        if #available(iOS 26.0, *), let task = continued as? BGContinuedProcessingTask {
            task.updateTitle(task.title, subtitle: subtitle)
            task.progress.completedUnitCount = Int64(fraction * 1000)
        }
        #endif
    }

    /// The import ended; the system's progress shows whether it worked.
    func end(success: Bool) {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            if let task = continued as? BGContinuedProcessingTask {
                task.progress.completedUnitCount = task.progress.totalUnitCount
                task.setTaskCompleted(success: success)
            } else if let identifier {
                BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: identifier)
            }
        }
        #endif
        continued = nil
        identifier = nil
        endShortTask()
    }

    private func endShortTask() {
        if shortTask != .invalid {
            UIApplication.shared.endBackgroundTask(shortTask)
            shortTask = .invalid
        }
    }

    #if compiler(>=6.2)
    @available(iOS 26.0, *)
    private func submitContinued(title: String, subtitle: String) {
        let id = Self.prefix + UUID().uuidString
        identifier = id
        let registered = BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: .main) { [weak self] task in
            guard let task = task as? BGContinuedProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            guard let self, self.identifier == id else {
                // The import ended before the system started the task.
                task.setTaskCompleted(success: true)
                return
            }
            task.progress.totalUnitCount = 1000
            task.progress.completedUnitCount = Int64(self.fraction * 1000)
            task.expirationHandler = { [weak self] in
                // The system needs the time back; the import goes on when the app is opened again.
                if self?.continued === task {
                    self?.continued = nil
                }
                task.setTaskCompleted(success: false)
            }
            self.continued = task
        }
        guard registered else {
            identifier = nil
            return
        }
        let request = BGContinuedProcessingTaskRequest(identifier: id, title: title, subtitle: subtitle)
        request.strategy = .fail
        do {
            try BGTaskScheduler.shared.submit(request)
        } catch {
            // The short extra time still applies.
            identifier = nil
        }
    }
    #endif
}
