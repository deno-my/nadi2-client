import UIKit

/// Takes what another app shares into a chat. Nothing yet: the activation rule in Info.plist
/// matches nothing, so no share sheet offers it, and it closes at once if it is opened anyway.
final class ShareViewController: UIViewController {
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        extensionContext?.cancelRequest(withError: CocoaError(.userCancelled))
    }
}
