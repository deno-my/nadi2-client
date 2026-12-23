import AppKit
import WebKit

// A web view with no window on screen, for the screenshots: offscreen-web <html file> <width> <height>.
// Reads one command a line and answers each with a line: title, resize <width> <height>, picture <points wide> <png file>.
let arguments = CommandLine.arguments
let app = NSApplication.shared
app.setActivationPolicy(.prohibited)
let size = NSRect(x: 0, y: 0, width: Double(arguments[2])!, height: Double(arguments[3])!)
let configuration = WKWebViewConfiguration()
configuration.websiteDataStore = .nonPersistent()
let window = NSWindow(contentRect: size, styleMask: [.borderless], backing: .buffered, defer: false)
let web = WKWebView(frame: size, configuration: configuration)
window.contentView = web
web.loadHTMLString(try! String(contentsOfFile: arguments[1], encoding: .utf8), baseURL: nil)

func answer(_ text: String) {
	print(text.replacingOccurrences(of: "\n", with: " "))
	fflush(stdout)
}

func run(_ command: [String]) {
	switch command.first {
	case "title": answer(web.title ?? "")
	case "resize":
		window.setContentSize(NSSize(width: Double(command[1])!, height: Double(command[2])!))
		answer("ok")
	case "picture":
		let snapshot = WKSnapshotConfiguration()
		snapshot.snapshotWidth = NSNumber(value: Double(command[1])! * 2 / window.backingScaleFactor)
		web.takeSnapshot(with: snapshot) { image, _ in
			guard let picture = image?.cgImage(forProposedRect: nil, context: nil, hints: nil) else { return answer("none") }
			let png = NSBitmapImageRep(cgImage: picture).representation(using: .png, properties: [:])!
			try! png.write(to: URL(fileURLWithPath: command[2]))
			answer("ok")
		}
	default: exit(0)
	}
}

Thread.detachNewThread {
	while let line = readLine() {
		DispatchQueue.main.async { run(line.split(separator: " ").map(String.init)) }
	}
	exit(0)
}
app.run()
