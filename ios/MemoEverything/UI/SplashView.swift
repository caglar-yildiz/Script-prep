import SwiftUI

/// The screen shown while the app opens. It starts where the launch screen ends (the badge in the
/// middle of the app background, see UILaunchScreen in project.yml), brings in the name and tagline
/// under it, then fades into the app. The Android app's Splash does the same.
struct SplashView: View {
    /// The name and tagline come in over this long, after a short pause.
    private static let wordsDelay = 0.15
    private static let wordsDuration = 0.4
    /// How long the whole splash stays once the name and tagline are fully in.
    private static let hold = 0.8

    let finished: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var wordsShown = false

    var body: some View {
        ZStack {
            Palette.background
            // At its own size, 288 points with the 108-point badge in the middle, like the launch screen.
            Image("splash_badge")
                .overlay(alignment: .top) {
                    VStack(spacing: 8) {
                        Styled(L("app_name"), .display)
                            .multilineTextAlignment(.center)
                        Serif(L("memo_tagline"), 19, Palette.textSecondary, italic: true)
                            .multilineTextAlignment(.center)
                    }
                    .frame(width: 300)
                    // Half the image, half the badge and a gap: just under the badge.
                    .offset(y: 144 + 54 + 24 + (wordsShown || reduceMotion ? 0 : 8))
                    .opacity(wordsShown ? 1 : 0)
                }
        }
        .ignoresSafeArea()
        .accessibilityHidden(true)
        .onAppear {
            withAnimation(.easeOut(duration: Self.wordsDuration).delay(Self.wordsDelay)) {
                wordsShown = true
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.wordsDelay + Self.wordsDuration + Self.hold) {
                withAnimation(.easeInOut(duration: 0.3)) {
                    finished()
                }
            }
        }
    }
}
