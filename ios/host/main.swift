import UIKit
import GuitarScoreApp

// T-0303：iPad 应用入口。
// 不建 Xcode 工程：shell 的界面全在 Kotlin/Compose 侧（GuitarScoreApp.framework），
// Swift 这里只负责「拿到一个 UIViewController 放进窗口」，与渲染 spike 的组装方式一致
// （见 docs/handoff/render-spike.md §2.1）。真机签名/上架时再换成 Xcode 工程。

class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.rootViewController = MainViewControllerKt.MainViewController()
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
