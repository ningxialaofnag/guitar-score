import XCTest

/// A-P20 审计 · D-104 补充测量：把曲库切到列表并杀进程重开，
/// 记录重开后的空态提示与第一张谱卡何时出现。不修改产品，不放宽原测试断言。
final class AP20UnifiedAP20StartupDiagnosisTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let firstTitleCard = "阿尔罕布拉宫的回忆, 未知作曲家"

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func launchInitial() {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "initial foreground")
        settle(1)
    }
    private func option(_ prefix: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", prefix + ",")).firstMatch
    }

    func testAP20D104_ListColdStartTransientEmpty() {
        continueAfterFailure = false
        launchInitial()
        let first = app.buttons[firstTitleCard]
        XCTAssertTrue(first.waitForExistence(timeout: 30), "baseline library eventually loads")
        let view = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "显示方式（当前：")).firstMatch
        XCTAssertTrue(view.waitForExistence(timeout: 8), "view control")
        view.tap(); settle(1)
        let list = option("列表")
        XCTAssertTrue(list.waitForExistence(timeout: 5), "list menu option")
        list.tap(); settle(2)
        XCTAssertTrue(app.buttons["显示方式（当前：列表）"].waitForExistence(timeout: 6), "list selected")
        XCTAssertTrue(first.waitForExistence(timeout: 10), "list rows loaded before relaunch")
        print("D104 before_relaunch card_frame=\(first.frame)")
        shot("ap20-d104-01-list-loaded-before-relaunch")

        app.terminate(); sleep(1)
        let launchAt = Date()
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "relaunch foreground")
        let foregroundAt = Date()
        print(String(format: "D104 launch_to_foreground_sec=%.3f", foregroundAt.timeIntervalSince(launchAt)))

        var sawEmpty = false
        var cardAt: TimeInterval? = nil
        var emptyShotAt: TimeInterval? = nil
        var index = 0
        while Date().timeIntervalSince(foregroundAt) < 30 {
            index += 1
            let t = Date().timeIntervalSince(foregroundAt)
            let cardExists = first.exists
            let hint = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "还没有指法谱")).firstMatch
            let hintExists = hint.exists
            print(String(format: "D104 sample=%d t_after_foreground=%.3f card=%d empty_hint=%d", index, t, cardExists ? 1 : 0, hintExists ? 1 : 0))
            if hintExists {
                sawEmpty = true
                if emptyShotAt == nil {
                    emptyShotAt = t
                    shot("ap20-d104-02-cold-start-empty-visible")
                }
            }
            if cardExists {
                cardAt = t
                shot("ap20-d104-03-list-loaded-after-wait")
                break
            }
            usleep(200_000)
        }
        print(String(format: "D104 summary saw_empty=%d first_empty_t=%.3f card_t=%.3f", sawEmpty ? 1 : 0, emptyShotAt ?? -1, cardAt ?? -1))
        XCTAssertTrue(sawEmpty, "cold start transient empty hint should be observed")
        XCTAssertNotNil(cardAt, "list rows should appear without user action")
        XCTAssertGreaterThan(first.frame.width, 500, "persisted list row wide after load")
    }
}
