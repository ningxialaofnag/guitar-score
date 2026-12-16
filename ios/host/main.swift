import UIKit
import GuitarScoreApp

/// 看谱时锁定竖屏；曲库/设置/工具等操作页恢复自动旋转（用户反馈 2026-12-16）。
/// Kotlin 侧在前台/退栈时发通知，这里负责改 supportedInterfaceOrientations
/// 并要求当前 windowScene 切到竖屏，避免 iPad 继续按横屏双页排版。
final class ReadingOrientationPolicy {
    static let shared = ReadingOrientationPolicy()
    var portraitLocked = false
}

let readingOrientationNotification = Notification.Name("GuitarScoreReadingOrientationChanged")

// T-0303：iPad 应用入口。
// 不建 Xcode 工程：shell 的界面全在 Kotlin/Compose 侧（GuitarScoreApp.framework），
// Swift 这里只负责「拿到一个 UIViewController 放进窗口」，与渲染 spike 的组装方式一致
// （见 docs/handoff/render-spike.md §2.1）。真机签名/上架时再换成 Xcode 工程。

/// T-0402：包一层容器控制器，收取 Compose 视图不处理的硬件键盘按键
/// （蓝牙翻页踏板通常模拟 PageDown / 方向键 / 空格）。
/// UIKeyboardHIDUsage 的 rawValue 就是 USB HID usage，与 Kotlin 的映射表一致；
/// 返回 false 的键原样交回系统，不吞事件。
class PedalHostViewController: UIViewController {
    private let content: UIViewController

    init(content: UIViewController) {
        self.content = content
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        addChild(content)
        content.view.frame = view.bounds
        content.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(content.view)
        content.didMove(toParent: self)
    }

    override var supportedInterfaceOrientations: UIInterfaceOrientationMask {
        ReadingOrientationPolicy.shared.portraitLocked ? .portrait : .all
    }

    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        var handled = false
        for press in presses {
            guard let key = press.key else { continue }
            if PedalBridge.shared.handleKey(hidUsage: Int32(key.keyCode.rawValue)) {
                handled = true
            }
        }
        if !handled {
            super.pressesBegan(presses, with: event)
        }
    }
}

class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        true
    }
}

/// iPadOS 27 起不再允许只有 UIApplicationDelegate 的窗口生命周期：
/// 启动时 UIApplication 会因未接入 scene 生命周期在 UIKit 内部触发
/// EXC_BREAKPOINT（日志符号
/// `___UIApplicationEvaluateRuntimeIssueForNoSceneLifecycleAdoption_block_invoke`）。
/// 所以窗口改由 SceneDelegate 建，Info.plist 声明 UIApplicationSceneManifest。
/// `@objc(SceneDelegate)` 让 plist 里的类名不必带 Swift 模块前缀（本工程用 swiftc
/// 直接编译，没有 Xcode 的 PRODUCT_MODULE_NAME）。
@objc(SceneDelegate)
class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        guard let windowScene = scene as? UIWindowScene else { return }
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(readingOrientationChanged(_:)),
            name: readingOrientationNotification,
            object: nil
        )
        let w = UIWindow(windowScene: windowScene)
        let content = MainViewControllerKt.MainViewController()
        w.rootViewController = PedalHostViewController(content: content)
        window = w
        w.makeKeyAndVisible()
        applyReadingOrientation()
    }

    @objc private func readingOrientationChanged(_ note: Notification) {
        let portrait = (note.userInfo?["portrait"] as? Bool) ?? false
        ReadingOrientationPolicy.shared.portraitLocked = portrait
        applyReadingOrientation()
    }

    private func applyReadingOrientation() {
        window?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        guard ReadingOrientationPolicy.shared.portraitLocked,
              let scene = window?.windowScene else { return }
        let preferences = UIWindowScene.GeometryPreferences.iOS(interfaceOrientations: .portrait)
        scene.requestGeometryUpdate(preferences) { error in
            NSLog("GuitarScore: portrait orientation request failed: %@", error.localizedDescription)
        }
    }
}

UIApplicationMain(
    CommandLine.argc,
    CommandLine.unsafeArgv,
    nil,
    NSStringFromClass(AppDelegate.self)
)
