// The throwaway window of the computer-use pilot (see PilotMain.kt), with made-up content only.
//
// It covers the whole main screen, so that a capture of the screen shows nothing else. It takes one
// command a line on standard input and answers each with one line of JSON. It ends on Escape, when the
// pilot is gone, and after four minutes in any case. `--check` opens no window: it prints what macOS
// allows, without asking for anything.
import AppKit

func option(_ name: String) -> String? {
	guard let index = CommandLine.arguments.firstIndex(of: name), index + 1 < CommandLine.arguments.count else { return nil }
	return CommandLine.arguments[index + 1]
}

func answer(_ values: [String: Any]) {
	guard let data = try? JSONSerialization.data(withJSONObject: values, options: [.sortedKeys]) else { return }
	FileHandle.standardOutput.write(data + Data("\n".utf8))
}

/// The program macOS names when it asks for a permission: not always the one that needs it, but the one
/// that started it. The call is private, and only this check uses it.
func responsibleProgram() -> String {
	typealias Responsible = @convention(c) (pid_t) -> pid_t
	guard let symbol = dlsym(UnsafeMutableRawPointer(bitPattern: -2), "responsibility_get_pid_responsible_for_pid") else { return "unknown" }
	var path = [CChar](repeating: 0, count: 4096)
	let pid = unsafeBitCast(symbol, to: Responsible.self)(getpid())
	return proc_pidpath(pid, &path, UInt32(path.count)) > 0 ? String(cString: path) : "unknown (process \(pid))"
}

if CommandLine.arguments.contains("--check") {
	answer([
		"screenRecording": CGPreflightScreenCaptureAccess(),
		"accessibility": AXIsProcessTrusted(),
		"program": responsibleProgram(),
	])
	exit(0)
}

final class CoverWindow: NSWindow {
	override var canBecomeKey: Bool { true }
	override var canBecomeMain: Bool { true }
}

final class FlippedView: NSView {
	override var isFlipped: Bool { true }
}

/// What is put over the button to make an earlier picture of it out of date.
final class StripesView: NSView {
	var clicks = 0
	override func mouseDown(with event: NSEvent) { clicks += 1 }
	override func draw(_ dirtyRect: NSRect) {
		NSColor.black.setFill()
		bounds.fill()
		NSColor.white.setFill()
		for x in stride(from: 0, to: bounds.width, by: 12) { NSRect(x: x, y: 0, width: 6, height: bounds.height).fill() }
	}
}

final class Pilot: NSObject, NSApplicationDelegate {
	let name = option("--name") ?? "Target"
	var window: CoverWindow!
	let field = NSTextField(string: "")
	let colours = NSPopUpButton(frame: .zero, pullsDown: false)
	let list = NSScrollView()
	let stripes = StripesView()
	var presses = 0
	var hiddenPresses = 0
	var shortcuts = 0
	var menuOpen = false
	var menuOpens = 0
	var sheetPresses = 0
	var dialogPresses = 0
	var sheet: NSWindow?

	func applicationDidFinishLaunching(_ notification: Notification) {
		guard let screen = NSScreen.screens.first else { exit(1) }
		let content = FlippedView(frame: NSRect(origin: .zero, size: screen.frame.size))
		content.wantsLayer = true
		content.layer?.backgroundColor = (name == "Target" ? NSColor.systemTeal : NSColor.systemOrange).cgColor

		let title = NSTextField(labelWithString: "Nadi Bot pilot: \(name). Made-up content. Please leave the mouse and keyboard alone. Escape ends it.")
		title.font = .systemFont(ofSize: 20)
		title.frame = NSRect(x: 100, y: 60, width: 1000, height: 30)
		content.addSubview(title)
		// Says whose controls a reading is of. The other controls are the same in both windows, on purpose.
		content.addSubview(button("Window \(name)", at: NSRect(x: 100, y: 120, width: 200, height: 32), #selector(nothing)))
		content.addSubview(button("Press me", at: NSRect(x: 100, y: 180, width: 200, height: 32), #selector(pressed)))

		field.frame = NSRect(x: 100, y: 240, width: 300, height: 26)
		field.setAccessibilityLabel("Name")
		content.addSubview(field)

		colours.addItems(withTitles: ["Red", "Green", "Blue"])
		colours.frame = NSRect(x: 100, y: 300, width: 200, height: 28)
		colours.setAccessibilityLabel("Colour")
		content.addSubview(colours)
		NotificationCenter.default.addObserver(self, selector: #selector(menuOpened), name: NSMenu.didBeginTrackingNotification, object: colours.menu)
		NotificationCenter.default.addObserver(self, selector: #selector(menuClosed), name: NSMenu.didEndTrackingNotification, object: colours.menu)

		let rows = FlippedView(frame: NSRect(x: 0, y: 0, width: 260, height: 40 * 36))
		for row in 0..<40 {
			let last = row == 39
			rows.addSubview(button(last ? "Hidden item" : "Item \(row + 1)", at: NSRect(x: 10, y: row * 36 + 4, width: 220, height: 28), last ? #selector(hiddenPressed) : #selector(nothing)))
		}
		list.frame = NSRect(x: 100, y: 360, width: 280, height: 200)
		list.hasVerticalScroller = true
		list.documentView = rows
		content.addSubview(list)

		stripes.frame = NSRect(x: 80, y: 165, width: 240, height: 62)
		stripes.isHidden = true
		content.addSubview(stripes)

		let menu = NSMenu()
		let item = NSMenuItem()
		let submenu = NSMenu(title: "Pilot")
		submenu.addItem(withTitle: "Shortcut", action: #selector(shortcut), keyEquivalent: "k").target = self
		item.submenu = submenu
		menu.addItem(item)
		NSApp.mainMenu = menu

		window = CoverWindow(contentRect: screen.frame, styleMask: .borderless, backing: .buffered, defer: false)
		window.title = "Nadi Bot pilot \(name)"
		// Over other windows and the menu bar, under pop-up menus.
		window.level = NSWindow.Level(rawValue: NSWindow.Level.statusBar.rawValue + 1)
		window.contentView = content
		window.setFrame(screen.frame, display: true)
		NSApp.presentationOptions = [.hideDock, .hideMenuBar]
		comeToFront()

		NSEvent.addLocalMonitorForEvents(matching: .keyDown) { event in
			if event.keyCode == 53 { exit(0) }
			return event
		}
		DispatchQueue.main.asyncAfter(deadline: .now() + 240) { exit(0) }
		Thread.detachNewThread {
			while let line = readLine() { DispatchQueue.main.async { self.run(line) } }
			exit(0)
		}
	}

	func button(_ title: String, at frame: NSRect, _ action: Selector) -> NSButton {
		let button = NSButton(title: title, target: self, action: action)
		button.frame = frame
		return button
	}

	func comeToFront() {
		window.makeKeyAndOrderFront(nil)
		NSApp.activate(ignoringOtherApps: true)
	}

	@objc func nothing() {}
	@objc func pressed() { presses += 1 }
	@objc func hiddenPressed() { hiddenPresses += 1 }
	@objc func shortcut() { shortcuts += 1 }
	@objc func sheetPressed() {
		sheetPresses += 1
		if let sheet { window.endSheet(sheet) }
		sheet = nil
	}
	@objc func dialogPressed() {
		dialogPresses += 1
		NSApp.stopModal()
	}

	func openSheet() {
		let sheet = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 360, height: 120), styleMask: .titled, backing: .buffered, defer: false)
		sheet.contentView?.addSubview(button("Sheet button", at: NSRect(x: 80, y: 40, width: 200, height: 32), #selector(sheetPressed)))
		self.sheet = sheet
		window.beginSheet(sheet)
	}

	/// Returns when its button is pressed. Not called from a command itself: no other would be read until then.
	@objc func openDialog() {
		let dialog = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 360, height: 120), styleMask: .titled, backing: .buffered, defer: false)
		dialog.title = "Nadi Bot pilot dialog"
		dialog.isReleasedWhenClosed = false
		dialog.contentView?.addSubview(button("Dialog button", at: NSRect(x: 80, y: 40, width: 200, height: 32), #selector(dialogPressed)))
		dialog.center()
		dialog.level = NSWindow.Level(rawValue: window.level.rawValue + 1)
		NSApp.runModal(for: dialog)
		dialog.close()
	}

	@objc func menuOpened() {
		menuOpen = true
		menuOpens += 1
	}
	@objc func menuClosed() { menuOpen = false }

	func run(_ command: String) {
		switch command {
		case "front": comeToFront()
		case "change":
			stripes.isHidden = false
			window.displayIfNeeded()
		case "restore": stripes.isHidden = true
		case "sheet": openSheet()
		case "dialog": perform(#selector(openDialog), with: nil, afterDelay: 0)
		case "closeMenu": colours.menu?.cancelTracking()
		case "quit": exit(0)
		default: break
		}
		let mouse = NSEvent.mouseLocation
		let frame = window.convertToScreen(list.convert(list.bounds, to: nil))
		let height = NSScreen.screens.first?.frame.height ?? 0
		answer([
			"active": NSApp.isActive && window.isVisible && window.frame == NSScreen.screens.first?.frame,
			"presses": presses, "field": field.stringValue, "colour": colours.titleOfSelectedItem ?? "",
			"menuOpen": menuOpen, "menuOpens": menuOpens,
			"hiddenPresses": hiddenPresses, "shortcuts": shortcuts, "stripeClicks": stripes.clicks,
			"sheetPresses": sheetPresses, "dialogPresses": dialogPresses,
			"mouse": [mouse.x, height - mouse.y],
			"list": [frame.minX, height - frame.maxY, frame.width, frame.height],
		])
	}
}

let delegate = Pilot()
NSApplication.shared.setActivationPolicy(.regular)
NSApplication.shared.delegate = delegate
NSApplication.shared.run()
