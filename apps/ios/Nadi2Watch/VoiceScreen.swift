import SwiftUI

/// Listens, and hands over what was said. Closing it sends nothing, also not later.
struct VoiceScreen: View {
    let name: String
    let ear: WatchEar
    let tap: (WatchTap) -> Void
    let done: (Data, Int) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var failure: WatchFailure?
    @State private var attempt = 0

    var body: some View {
        NavigationStack {
            Group {
                if let failure {
                    FailureState(failure: failure) { attempt += 1 }
                } else {
                    listening
                }
            }
            .screenTitle(name: name)
        }
        .task(id: attempt) { await listen() }
        .onDisappear { ear.cancel() }
    }

    private func listen() async {
        failure = nil
        tap(.started)
        let heard = await ear.listen()
        guard !Task.isCancelled else { return }
        switch heard {
        case .voice(let audio, let seconds):
            tap(.stopped)
            done(audio, seconds)
            dismiss()
        case .nothing:
            tap(.stopped)
            failure = .nothingHeard
        case .refused:
            failure = .microphone
        }
    }

    private var listening: some View {
        VStack(spacing: 3 * k) {
            Button { ear.stop() } label: {
                Image("Stop").renderingMode(.template).resizable().frame(width: 20 * k, height: 20 * k).foregroundStyle(.white)
                    .frame(width: 62 * k, height: 62 * k).background(Ink.stop, in: Circle())
                    .frame(width: 84 * k, height: 84 * k).background(Ink.stop.opacity(0.28), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Stop")
            SoundBars(level: ear.level)
            Text("Listening").words(15.5, .semibold)
            Text(clock(ear.seconds)).words(13.5).monospacedDigit().foregroundStyle(Ink.soft)
        }
        .minimumScaleFactor(0.7)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// Bars that grow with the voice.
private struct SoundBars: View {
    let level: Double
    private static let heights: [CGFloat] = [6, 11, 18, 26, 15, 30, 22, 12, 24, 16, 9, 6]

    var body: some View {
        HStack(spacing: 3) {
            ForEach(Self.heights.indices, id: \.self) { i in
                Capsule().fill(Ink.bad).frame(width: 3, height: max(3, Self.heights[i] * k * 0.7 * (0.25 + level)))
            }
        }
        .frame(height: 24 * k)
        .animation(.easeOut(duration: 0.1), value: level)
        .accessibilityHidden(true)
    }
}
