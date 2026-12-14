import UIKit
import GuitarScoreApp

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
    var window: UIWindow?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        let content = MainViewControllerKt.MainViewController()
        w.rootViewController = PedalHostViewController(content: content)
        w.makeKeyAndVisible()
        window = w
        return true
    }
}

UIApplicationMain(
    CommandLine.argc,
    CommandLine.unsafeArgv,
    nil,
    NSStringFromClass(AppDelegate.self)
)
