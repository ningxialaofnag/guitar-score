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

/// R79：系统「用吉他谱务打开」送来的 MusicXML。
///
/// Compose 根控制器在 SceneDelegate 里创建，冷启动时 URL 已经先到了；先把 URL 排在这里，
/// 等根控制器创建并进入窗口后再投给 Kotlin。App 已经在前台时由
/// `scene(_:openURLContexts:)` 直接投递。
final class IncomingDocumentRelay {
    static let shared = IncomingDocumentRelay()
    private var ready = false
    private var pending: [URL] = []

    func receive(_ url: URL) {
        guard url.isFileURL else { return }
        if ready {
            deliver(url)
        } else {
            pending.append(url)
        }
    }

    /// 根控制器已经创建；把启动时排队的文件按到达顺序交给 Kotlin 收件箱。
    func attach() {
        guard !ready else { return }
        ready = true
        let queued = pending
        pending.removeAll()
        for url in queued { deliver(url) }
    }

    private func deliver(_ url: URL) {
        let name = url.lastPathComponent
        // 「在当前位置打开」的 URL 来自别的文件提供方，需在读取期间持有安全作用域授权。
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let data = try Data(contentsOf: url)
            ExternalDocumentBridge.shared.openDocument(
                name: name,
                base64: data.base64EncodedString()
            )
        } catch {
            // 只把文件名交给 Kotlin；系统错误原文不进入用户界面。
            ExternalDocumentBridge.shared.openDocumentFailed(name: name)
        }
    }
}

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
        for context in connectionOptions.urlContexts {
            IncomingDocumentRelay.shared.receive(context.url)
        }
        let w = UIWindow(windowScene: windowScene)
        let content = MainViewControllerKt.MainViewController()
        w.rootViewController = PedalHostViewController(content: content)
        window = w
        w.makeKeyAndVisible()
        applyReadingOrientation()
        IncomingDocumentRelay.shared.attach()
    }

    /// R79：App 已在前台时，从「文件」或另一个 App 再次选择「用吉他谱务打开」。
    func scene(_ scene: UIScene, openURLContexts URLContexts: Set<UIOpenURLContext>) {
        for context in URLContexts {
            IncomingDocumentRelay.shared.receive(context.url)
        }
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
