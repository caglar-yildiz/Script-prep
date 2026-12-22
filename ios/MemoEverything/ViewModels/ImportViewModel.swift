import Combine
import MemoCore
import UIKit

/// Importing a text from a PDF, a file or page photos; the result opens in the editor.
final class ImportViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    /// Longer PDFs ask which pages to import.
    static let pageChoiceFrom = 30
    /// The share of the import bar for reading scanned pages; Gemini's tidying takes the rest.
    private static let readingShare = 0.6

    @Published var importing = false
    @Published var importStatus: String?
    /// How far the import is, 0 to 1, or nil while unknown.
    @Published var importProgress: Double?
    /// Page photos taken with the camera for the import in progress, in order.
    @Published var takenPhotos: [Data] = []
    private var importCancel = CancelFlag()
    private var importReview: OcrReview?
    private var pendingPdfURL: URL?

    var importCancelled: Bool {
        importCancel.isCancelled
    }

    /// Reads a picked file. For a PDF, `firstPage` and `lastPage` (from 1) choose the pages; 0
    /// reads a short PDF whole and asks which pages of a long one to read.
    func startImport(_ url: URL, pdf: Bool, firstPage: Int = 0, lastPage: Int = 0) {
        importReview = pdf ? OcrReview() : nil
        let selectedCategory = session.category
        let narrator = self.narrator
        beginImport()
        let cancel = importCancel
        runImport(failure: pdf ? "pdf_import_failed" : "import_failed") {
            if !pdf {
                let result = try ScriptImport.readText(url, lengthLimit: EditorViewModel.maxScriptLength)
                self.deliverImport(result, pdf: nil, category: selectedCategory, narrator: narrator)
                return
            }
            let source = try PdfSource.open(url, cancel: cancel)
            let pages = source.pageCount
            if firstPage > 0 {
                try self.readPdfPages(url, source, min(firstPage, pages), min(lastPage, pages), selectedCategory, narrator)
            } else if pages > Self.pageChoiceFrom {
                DispatchQueue.main.async {
                    self.choosePages(url, source, selectedCategory, narrator)
                }
            } else {
                try self.readPdfPages(url, source, 1, pages, selectedCategory, narrator)
            }
        }
    }

    private func beginImport() {
        importing = true
        importStatus = nil
        importProgress = nil
        importCancel = CancelFlag()
        // Keeps the import going when the user switches to another app.
        ImportBackgroundController.shared.begin(title: L("import_notification_title"), subtitle: L("importing"))
    }

    private func runImport(failure: String, _ step: @escaping () throws -> Void) {
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                try step()
            } catch ImportError.cancelled {
                DispatchQueue.main.async { self.finishImport() }
            } catch ImportError.lengthLimit {
                DispatchQueue.main.async { self.failImport("import_too_long") }
            } catch ImportError.noText {
                DispatchQueue.main.async {
                    self.failImport(failure == "photo_import_failed" ? "photo_no_text" : "pdf_no_text")
                }
            } catch {
                DispatchQueue.main.async { self.failImport(failure) }
            }
        }
    }

    /// Runs on the import thread.
    private func readPdfPages(_ url: URL, _ source: PdfSource, _ first: Int, _ last: Int,
                              _ selectedCategory: TextCategory, _ narrator: String) throws {
        defer { source.close() }
        let result = try PdfScriptReader.read(source, first: first, last: last,
                                              lengthLimit: EditorViewModel.maxScriptLength,
                                              progress: { done, total in
                                                  DispatchQueue.main.async {
                                                      self.showImportStatus(L("importing_scanned", done + 1, total),
                                                                          progress: Self.readingShare * Double(done) / Double(max(1, total)))
                                                  }
                                              },
                                              tidying: { done, total in
                                                  DispatchQueue.main.async {
                                                      self.showImportStatus(L("importing_tidying", done, total),
                                                          progress: Self.readingShare + (1 - Self.readingShare) * Double(done) / Double(max(1, total)))
                                                  }
                                              }, cancel: importCancel, review: importReview)
        deliverImport(result, pdf: url, category: selectedCategory, narrator: narrator)
    }

    /// A long PDF often holds more than the play, or the play starts late: ask which pages to read.
    private func choosePages(_ url: URL, _ source: PdfSource, _ selectedCategory: TextCategory, _ narrator: String) {
        if importCancelled || screen != .source || session.category != selectedCategory {
            source.close()
            finishImport()
            return
        }
        pendingPdfURL = url
        dialog = DialogItem(kind: .pages(source: source, category: selectedCategory, narrator: narrator))
    }

    func pagesChosen(_ source: PdfSource, first: Int, last: Int, category selectedCategory: TextCategory,
                     narrator: String) {
        dialog = nil
        guard let url = pendingPdfURL else {
            source.close()
            finishImport()
            return
        }
        runImport(failure: "pdf_import_failed") {
            try self.readPdfPages(url, source, first, last, selectedCategory, narrator)
        }
    }

    func pagesCancelled(_ source: PdfSource) {
        dialog = nil
        source.close()
        finishImport()
    }

    /// Runs on the import thread: parses the result and opens it in the editor.
    private func deliverImport(_ result: ImportResult, pdf: URL?, category selectedCategory: TextCategory,
                               narrator: String) {
        let isPdf = pdf != nil || result.photos || result.converted
        let preview = isPdf ? selectedCategory.parse(result.text, narrator: narrator) : nil
        // Only unsure lines that made it into the text are worth checking.
        let unsure = (importReview?.items ?? []).filter { OcrText.locate(result.text, $0.text, from: 0) != nil }
        DispatchQueue.main.async {
            let wanted = !self.importCancelled
            self.finishImport()
            guard wanted, self.screen == .source, self.session.category == selectedCategory else {
                return
            }
            let editor = self.editor
            editor.reviewItems = unsure
            editor.reviewIndex = 0
            editor.remainingPages = pdf != nil && result.cutShort
                ? RemainingPages(url: pdf!, firstPage: result.lastPage + 1, lastPage: result.requestedLastPage) : nil
            let title = JText.trim(result.title)
            editor.openEditor(id: nil, title: title.isEmpty ? L("imported_title") : title, text: result.text)
            self.session.savedScript = ""
            self.session.savedTitle = ""
            if let preview {
                editor.showParsePreview(preview, notice: self.importNotice(result))
            }
        }
    }

    /// What the preview should say about scanned pages and pages left for another import.
    private func importNotice(_ result: ImportResult) -> String {
        var notice = ""
        if result.cutShort {
            notice += L("pdf_pages_cut_short", result.firstPage, result.lastPage, result.lastPage + 1,
                        result.requestedLastPage)
        }
        if result.scannedPages > 0 {
            if !notice.isEmpty {
                notice += "\n\n"
            }
            notice += P(result.photos ? "photo_pages_notice" : "scanned_pages_notice", result.scannedPages)
        }
        if result.tidiedPages < result.tidyPages {
            if !notice.isEmpty {
                notice += "\n\n"
            }
            notice += L("tidy_partial", result.tidiedPages, result.tidyPages)
            #if DEBUG
            if let failure = result.tidyFailure {
                // Test builds say why, so a failure can be traced.
                notice += "\n\n(\(failure))"
            }
            #endif
        }
        return notice
    }

    func cancelImport() {
        importCancel.cancel()
        importStatus = L("import_cancelling")
    }

    private func showImportStatus(_ status: String, progress: Double? = nil) {
        if !importCancelled {
            importStatus = status
            if let progress {
                importProgress = progress
            }
            ImportBackgroundController.shared.update(status, progress: progress)
        }
    }

    private func finishImport() {
        ImportBackgroundController.shared.end(success: !importCancelled)
        importing = false
        importStatus = nil
        importProgress = nil
    }

    private func failImport(_ message: String) {
        finishImport()
        notifyKey(message)
    }

    // MARK: - Photos

    func choosePhotoSource() {
        choose(L("create_import_photo"), [L("photo_take"), L("photo_pick")], selected: nil) { which in
            if which == 0 {
                self.takenPhotos.removeAll()
                self.takePhoto()
            } else {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                    self.app.pickingPhotos = true
                }
            }
        }
    }

    func takePhoto() {
        guard UIImagePickerController.isSourceTypeAvailable(.camera) else {
            notifyKey("photo_camera_missing")
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
            self.app.takingPhoto = true
        }
    }

    func photoTaken(_ data: Data?) {
        if let data {
            takenPhotos.append(data)
        }
        if !takenPhotos.isEmpty {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                self.dialog = DialogItem(kind: .photoMore)
            }
        }
    }

    func photosPicked(_ photos: [Data]) {
        var picked = photos
        if picked.count > PhotoOcr.maxPhotos {
            notify(L("photo_too_many", PhotoOcr.maxPhotos))
            picked = Array(picked.prefix(PhotoOcr.maxPhotos))
        }
        if !picked.isEmpty {
            startPhotoImport(picked)
        }
    }

    func startPhotoImport(_ photos: [Data]) {
        importReview = OcrReview()
        let selectedCategory = session.category
        let narrator = self.narrator
        let title = L("photo_title")
        takenPhotos.removeAll()
        beginImport()
        if screen != .source {
            show(.source)
        }
        let cancel = importCancel
        runImport(failure: "photo_import_failed") {
            let result = try PhotoOcr.read(photos, title: title, lengthLimit: EditorViewModel.maxScriptLength,
                                           progress: { done, total in
                                               DispatchQueue.main.async {
                                                   self.showImportStatus(L("importing_photo", done + 1, total),
                                                                       progress: Self.readingShare * Double(done) / Double(max(1, total)))
                                               }
                                           },
                                           tidying: { done, total in
                                               DispatchQueue.main.async {
                                                   self.showImportStatus(L("importing_tidying", done, total),
                                                          progress: Self.readingShare + (1 - Self.readingShare) * Double(done) / Double(max(1, total)))
                                               }
                                           }, cancel: cancel, review: self.importReview)
            self.deliverImport(result, pdf: nil, category: selectedCategory, narrator: narrator)
        }
    }
}
