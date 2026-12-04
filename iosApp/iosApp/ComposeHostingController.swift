import UIKit
import ComposeApp

/// The window's root view controller: hosts the Compose UI and answers UIKit's status-bar and
/// home-indicator questions.
///
/// It is the root deliberately, not a child of a SwiftUI hosting controller. UIKit asks only the
/// root (and whatever the root designates) for `preferredStatusBarStyle`, and a `UIHostingController`
/// does not pass that question on to a view controller embedded through `UIViewControllerRepresentable`
/// — so under the SwiftUI app lifecycle the app's status-bar style was never consulted, and there was
/// no way to reach the home indicator at all.
///
/// The overrides read `IosSystemBarsBridge`, which reads kmptoolkit's system-bars controller.
/// Once this controller is attached as its host, the library invalidates both UIKit caches itself on
/// every change, on the main thread; there is nothing else to wire.
final class ComposeHostingController: UIViewController {
    private let composeController: UIViewController

    init() {
        self.composeController = MainViewControllerKt.MainViewController()
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()

        // What shows under the Compose view during a transition.
        view.backgroundColor = .systemBackground

        addChild(composeController)
        view.addSubview(composeController.view)
        composeController.view.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            composeController.view.topAnchor.constraint(equalTo: view.topAnchor),
            composeController.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            composeController.view.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            composeController.view.trailingAnchor.constraint(equalTo: view.trailingAnchor),
        ])
        composeController.didMove(toParent: self)

        // No matching detachHost(), and deliberately no deinit to put one in: the controller holds
        // this host strongly, which is what keeps it the window's root for the life of the process —
        // exactly what it is. A host that is genuinely replaced must be released by whoever replaces it.
        IosSystemBarsBridge.shared.attachHost(host: self)
    }

    override var preferredStatusBarStyle: UIStatusBarStyle {
        UIStatusBarStyle(rawValue: Int(IosSystemBarsBridge.shared.preferredStatusBarStyle)) ?? .darkContent
    }

    override var prefersStatusBarHidden: Bool {
        IosSystemBarsBridge.shared.prefersStatusBarHidden
    }

    override var preferredStatusBarUpdateAnimation: UIStatusBarAnimation {
        .slide
    }

    override var prefersHomeIndicatorAutoHidden: Bool {
        IosSystemBarsBridge.shared.prefersHomeIndicatorAutoHidden
    }
}
