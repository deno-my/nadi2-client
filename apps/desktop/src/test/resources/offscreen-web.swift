import AppKit
import WebKit

// A web view with no window on screen, for the screenshots: offscreen-web <html file> <width> <height>.
// Reads one command a line and answers each with a line: title, resize <width> <height>, picture <points wide> <png file>.
// For a page that talks: ready waits for it, run and inside <base64 script> run in its own frame and in the frame inside,
// heard gives what it said since, click <x> <y> and drag <x> <y> <x> <y> are the mouse, in points of the view from its top left.
let arguments = CommandLine.arguments
let app = NSApplication.shared
app.setActivationPolicy(.prohibited)
let size = NSRect(x: 0, y: 0, width: Double(arguments[2])!, height: Double(arguments[3])!)
let configuration = WKWebViewConfiguration()
configuration.websiteDataStore = .nonPersistent()
let window = NSWindow(contentRect: size, styleMask: [.borderless], backing: .buffered, defer: false)

final class Ears: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
	var heard: [String] = []
	var inside: WKFrameInfo?
	var loaded = false
	var waiting = false

	func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
		if message.name == "frame" {
			if !message.frameInfo.isMainFrame { inside = message.frameInfo }
		} else if message.frameInfo.isMainFrame, let said = message.body as? String {
			heard.append(said)
		}
	}

	func webView(_ web: WKWebView, didFinish navigation: WKNavigation!) {
		loaded = true
		if waiting { answer("ok") }
		waiting = false
	}
}
let ears = Ears()
configuration.userContentController.add(ears, name: "nadi2Page")
configuration.userContentController.add(ears, contentWorld: .defaultClient, name: "frame")
configuration.userContentController.addUserScript(WKUserScript(source: "webkit.messageHandlers.frame.postMessage(1)", injectionTime: .atDocumentEnd, forMainFrameOnly: false, in: .defaultClient))
let web = WKWebView(frame: size, configuration: configuration)
web.navigationDelegate = ears
window.contentView = web
web.loadHTMLString(try! String(contentsOfFile: arguments[1], encoding: .utf8), baseURL: nil)

func answer(_ text: String) {
	print(text.replacingOccurrences(of: "\n", with: " "))
	fflush(stdout)
}

func script(_ text: String) -> String { String(data: Data(base64Encoded: text)!, encoding: .utf8)! }

func said(_ result: Result<Any, Error>) {
	switch result {
	case .success(let value): answer("\(value)")
	case .failure(let error): answer("error \((error as NSError).userInfo["WKJavaScriptExceptionMessage"] ?? error)")
	}
}

func mouse(_ type: NSEvent.EventType, _ x: String, _ y: String) {
	let place = NSPoint(x: Double(x)!, y: window.frame.height - Double(y)!)
	let event = NSEvent.mouseEvent(with: type, location: place, modifierFlags: [], timestamp: ProcessInfo.processInfo.systemUptime, windowNumber: window.windowNumber, context: nil, eventNumber: 0, clickCount: 1, pressure: type == .leftMouseUp ? 0 : 1)!
	switch type {
	case .leftMouseDown: web.mouseDown(with: event)
	case .leftMouseDragged: web.mouseDragged(with: event)
	case .leftMouseUp: web.mouseUp(with: event)
	default: web.mouseMoved(with: event)
	}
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
	case "ready": if ears.loaded { answer("ok") } else { ears.waiting = true }
	case "run": web.evaluateJavaScript(script(command[1]), in: nil, in: .page, completionHandler: said)
	case "inside": web.evaluateJavaScript(script(command[1]), in: ears.inside, in: .page, completionHandler: said)
	case "heard":
		answer(String(data: try! JSONSerialization.data(withJSONObject: ears.heard), encoding: .utf8)!)
		ears.heard = []
	case "click":
		mouse(.leftMouseDown, command[1], command[2])
		mouse(.leftMouseUp, command[1], command[2])
		answer("ok")
	case "drag":
		mouse(.leftMouseDown, command[1], command[2])
		mouse(.leftMouseDragged, command[3], command[4])
		mouse(.leftMouseUp, command[3], command[4])
		answer("ok")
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
