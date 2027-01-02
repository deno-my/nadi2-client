import SwiftUI
import WatchKit

/// The colours of the app's dark theme.
enum Ink {
    static let text = Color(hex: "#F2F3F5")!
    static let soft = Color(hex: "#C9CCD2")!
    static let muted = Color(hex: "#A4A8B0")!
    static let bubble = Color(hex: "#1D1E21")!
    static let button = Color(hex: "#2A2B2F")!
    static let space = Color(hex: "#2F3033")!
    static let badge = Color(hex: "#26272B")!
    static let onMain = Color(hex: "#111214")!
    static let bad = Color(hex: "#FF9592")!
    static let stop = Color(hex: "#E5484D")!
    static let working = Color(hex: "#3FA266")!
    static let unread = Color(hex: "#3E93FF")!
    static let count = Color(hex: "#006CEB")!
    static let track = Color(hex: "#FCFCFC")!.opacity(0.08)
}

/// Sizes are for the 41 mm Watch. Larger ones show everything a little larger.
@MainActor let k: CGFloat = WKInterfaceDevice.current().screenBounds.width > 190 ? 1.12 : 1

/// Words that grow with the text size chosen on the Watch.
private struct Words: ViewModifier {
    let size: CGFloat
    let weight: Font.Weight
    @ScaledMetric(relativeTo: .body) private var grown: CGFloat = 100

    func body(content: Content) -> some View { content.font(.system(size: size * k * grown / 100, weight: weight)) }
}

extension View {
    func words(_ size: CGFloat, _ weight: Font.Weight = .regular) -> some View { modifier(Words(size: size, weight: weight)) }
}

/// One of the app's own icons, which grows with the text beside it.
struct Icon: View {
    let name: String
    let size: CGFloat
    @ScaledMetric(relativeTo: .body) private var grown: CGFloat = 100

    init(_ name: String, _ size: CGFloat) {
        self.name = name
        self.size = size
    }

    var body: some View {
        Image(name).renderingMode(.template).resizable().scaledToFit()
            .frame(width: size * k * grown / 100, height: size * k * grown / 100)
            .accessibilityHidden(true)
    }
}

/// The name of a screen: at the left beside the button that leaves it, across from the time. watchOS would put it under the time.
private struct ScreenTitle: ViewModifier {
    let title: Text
    let leaves: Bool

    /// watchOS puts its button further in on the larger Watches.
    private var start: CGFloat { leaves ? (k > 1 ? 56 : 46) : 14 * k }

    func body(content: Content) -> some View {
        content
            .navigationBarTitleDisplayMode(.inline)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            // Else what is under a sheet shines through.
            .background(.black)
            .presentationBackground(.black)
            .overlay(alignment: .top) {
                // What scrolls under the title and the time fades out.
                LinearGradient(stops: [.init(color: .black, location: 0.7), .init(color: .clear, location: 1)], startPoint: .top, endPoint: .bottom)
                    .frame(height: (leaves ? 48 : 38) * k).ignoresSafeArea().allowsHitTesting(false)
            }
            .overlay(alignment: .topLeading) {
                GeometryReader { space in
                    title.font(.system(size: (leaves ? 12.5 : 16) * k, weight: .semibold)).foregroundStyle(Ink.text).lineLimit(1)
                        // Leaves the time its place.
                        .frame(maxWidth: space.size.width - start - 52 * k, alignment: .leading)
                        .frame(height: 30 * k)
                        .padding(.leading, start).padding(.top, (leaves ? 15 : 8) * k)
                        .accessibilityAddTraits(.isHeader)
                }
                .ignoresSafeArea()
                .allowsHitTesting(false)
            }
    }
}

extension View {
    func screenTitle(_ title: LocalizedStringKey, leaves: Bool = true) -> some View { modifier(ScreenTitle(title: Text(title), leaves: leaves)) }
    func screenTitle(name: String) -> some View { modifier(ScreenTitle(title: Text(name), leaves: true)) }

    /// Buttons that stay at the bottom, as low as the round corners let them.
    func foot(shown: Bool = true, @ViewBuilder _ buttons: () -> some View) -> some View {
        safeAreaInset(edge: .bottom, spacing: 0) {
            if shown {
                buttons().padding(.horizontal, 10 * k).padding(.vertical, 8 * k)
                    // What scrolls under the buttons fades out, so no words show around them.
                    .background { LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.22)], startPoint: .top, endPoint: .bottom) }
            }
        }
            .ignoresSafeArea(.container, edges: .bottom)
    }
}

/// A wide button of the app's. `main` is the one to press.
struct WideButton: ButtonStyle {
    enum Kind { case main, plain, option }

    var kind = Kind.plain
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: (kind == .option ? 13 : 20) * k, style: .continuous)
        configuration.label
            .words(15, kind == .option ? .medium : .semibold)
            .multilineTextAlignment(kind == .option ? .leading : .center)
            // A word that is a little too long gets smaller before it breaks.
            .lineLimit(kind == .option ? nil : 1).minimumScaleFactor(kind == .option ? 1 : 0.6)
            .padding(.horizontal, (kind == .option ? 13 : 5) * k)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: (kind == .option ? 36 : 38) * k, alignment: kind == .option ? .leading : .center)
            .foregroundStyle(kind == .main ? Ink.onMain : Ink.text)
            .background(kind == .main ? Ink.text : Ink.button, in: shape)
            .contentShape(shape)
            .opacity(configuration.isPressed ? 0.7 : enabled ? 1 : 0.5)
    }
}

extension ButtonStyle where Self == WideButton {
    static func wide(_ kind: WideButton.Kind = .plain) -> WideButton { WideButton(kind: kind) }
}

/// A chat's picture, as the iPhone drew it. A bot at work moves, and has the green dot.
struct ChatFace: View {
    let home: WatchHome
    let row: WatchChatRow
    let side: CGFloat
    var working = false
    var behind = Color.black

    var body: some View {
        let strip = working ? row.picture.flatMap { home.moving[$0] } : nil
        ZStack(alignment: .bottomTrailing) {
            if let strip, let image = Pictures.strip(strip) {
                MovingFace(strip: image, side: side)
            } else if let image = home.picture(row).flatMap(Pictures.image) {
                Image(uiImage: image).resizable().scaledToFit().frame(width: side, height: side)
            } else {
                // Until its picture comes.
                Circle().fill(row.color.flatMap(Color.init(hex:)) ?? Ink.button)
                    .overlay { Text(row.chat.name.prefix(1).uppercased()).font(.system(size: side * 0.45, weight: .semibold)).foregroundStyle(.white) }
                    .frame(width: side, height: side)
            }
            if working {
                let dot = max(10, side * 0.3)
                Circle().fill(Ink.working).padding(2).background(behind, in: Circle())
                    .frame(width: dot, height: dot).offset(x: 2, y: 1)
            }
        }
        .frame(width: side, height: side)
        .accessibilityHidden(true)
        .task(id: working) { if working { await home.fetchMoving(row) } }
    }
}

/// Plays the pictures of a bot at work forth and back, so the end never jumps to the start.
private struct MovingFace: View {
    let strip: UIImage
    let side: CGFloat
    @Environment(\.accessibilityReduceMotion) private var still
    @Environment(\.isLuminanceReduced) private var dimmed

    /// As long as `WatchDrawings.kt` lets pass between two of them.
    private static let step = 0.16
    /// The room around the bot in each, as a part of the bot: 12 of 100 on each side.
    private static let whole = 1.25

    var body: some View {
        TimelineView(.animation(minimumInterval: Self.step, paused: still || dimmed)) { time in
            let turn = (watchFrames - 1) * 2
            let at = still || dimmed ? 0 : Int(time.date.timeIntervalSinceReferenceDate / Self.step) % turn
            let frame = CGFloat(at < watchFrames ? at : turn - at)
            let wide = side * Self.whole
            Image(uiImage: strip).resizable()
                .frame(width: wide * CGFloat(watchFrames), height: wide)
                .offset(x: -wide * frame)
                .frame(width: wide, height: wide, alignment: .leading)
                .clipped()
                .frame(width: side, height: side)
                // The whole strip would take taps, and be read out, far outside the picture.
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }
}

/// Pictures that were read once.
@MainActor
enum Pictures {
    private static let kept = NSCache<NSData, UIImage>()

    static func image(_ data: Data) -> UIImage? {
        if let image = kept.object(forKey: data as NSData) { return image }
        guard let image = UIImage(data: data) else { return nil }
        kept.setObject(image, forKey: data as NSData)
        return image
    }

    /// Pictures side by side with how solid they are below, as `WatchDrawings.kt` makes them.
    static func strip(_ data: Data) -> UIImage? {
        if let image = kept.object(forKey: data as NSData) { return image }
        guard let both = UIImage(data: data)?.cgImage else { return nil }
        let size = CGRect(x: 0, y: 0, width: both.width, height: both.height / 2)
        guard let colors = both.cropping(to: size), let below = both.cropping(to: size.offsetBy(dx: 0, dy: size.height)),
            let gray = CGContext(
                data: nil, width: both.width, height: both.height / 2, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)
        else { return nil }
        gray.draw(below, in: size)
        guard let solid = gray.makeImage(), let clear = colors.masking(solid) else { return nil }
        let image = UIImage(cgImage: clear)
        kept.setObject(image, forKey: data as NSData)
        return image
    }
}

/// The thin line under a message that takes long to send.
struct SendingLine: View {
    @Environment(\.accessibilityReduceMotion) private var still
    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        TimelineView(.animation(paused: still || dimmed)) { time in
            let turn = time.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.1) / 1.1
            Capsule().fill(Ink.track)
                .overlay(alignment: .leading) {
                    Capsule().fill(Ink.muted).frame(width: 14).offset(x: still || dimmed ? 13 : -14 + 54 * turn)
                }
                .clipShape(Capsule())
        }
        .frame(width: 40, height: 3)
        .accessibilityLabel("Sending")
    }
}

/// What stands in the middle when there is nothing else to show: a picture, a title, a sentence, and perhaps a button.
struct PlainState<Picture: View>: View {
    let title: Text
    let text: LocalizedStringKey?
    let again: (() -> Void)?
    let picture: Picture

    init(_ title: Text, text: LocalizedStringKey? = nil, again: (() -> Void)? = nil, @ViewBuilder picture: () -> Picture) {
        self.title = title
        self.text = text
        self.again = again
        self.picture = picture()
    }

    init(title: LocalizedStringKey, text: LocalizedStringKey? = nil, again: (() -> Void)? = nil, @ViewBuilder picture: () -> Picture) {
        self.init(Text(title), text: text, again: again, picture: picture)
    }

    var body: some View {
        GeometryReader { space in
            ScrollView {
                VStack(spacing: 5 * k) {
                    picture
                    title.words(15.5, .semibold).foregroundStyle(Ink.text).accessibilityAddTraits(.isHeader)
                    if let text { Text(text).words(13.5).foregroundStyle(Ink.soft) }
                    if let again { Button("Try again", action: again).buttonStyle(.wide()).padding(.top, 5 * k) }
                }
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 5 * k)
                .frame(maxWidth: .infinity, minHeight: space.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
    }
}

/// An icon on a round ground, for a `PlainState`.
struct Badge: View {
    let icon: String
    var color = Ink.muted

    var body: some View {
        Image(icon).renderingMode(.template).resizable().scaledToFit().frame(width: 21 * k, height: 21 * k)
            .foregroundStyle(color)
            .frame(width: 40 * k, height: 40 * k)
            .background(Ink.badge, in: Circle())
            .accessibilityHidden(true)
    }
}

/// Why something cannot be done, and what the person can do about it.
struct FailureState: View {
    let failure: WatchFailure
    var again: (() -> Void)?

    var body: some View {
        switch failure {
        case .signIn:
            PlainState(title: "You are signed out", text: "Sign in to Nadi Bot on your iPhone.") { NadiFace() }
        case .unlockPhone:
            PlainState(title: "Unlock your iPhone", text: "It was restarted and is still locked.", again: again) { Badge(icon: "Smartphone") }
        case .microphone:
            PlainState(title: "Microphone is off", text: "Turn it on for Nadi Bot in Settings on your Watch.") { Badge(icon: "Mic", color: Ink.bad) }
        case .noVoice, .voiceAccount:
            PlainState(title: "Voice is not ready", text: "Check Voice settings on your iPhone.") { Badge(icon: "AudioLines") }
        case .choosePlan:
            PlainState(title: "Choose a plan on your iPhone") { Badge(icon: "Smartphone") }
        case .consent:
            PlainState(title: "Open your iPhone", text: "Nadi Bot asks you there about an AI service.") { Badge(icon: "Smartphone") }
        case .nothingHeard:
            PlainState(title: "Nothing was heard", text: "Speak a little louder.", again: again) { Badge(icon: "Mic") }
        case .reload, .rejected, .sendRejected:
            PlainState(title: "This chat cannot be opened", text: "Look at it on your iPhone.", again: again) { Badge(icon: "Smartphone") }
        default:
            PlainState(title: "Can’t reach your iPhone", text: "Keep it near your Watch.", again: again) { Badge(icon: "WifiOff") }
        }
    }
}

/// The app's own bot, for the states before there are others.
struct NadiFace: View {
    var body: some View { Image("NadiFace").resizable().scaledToFit().frame(width: 42, height: 42).accessibilityHidden(true) }
}
