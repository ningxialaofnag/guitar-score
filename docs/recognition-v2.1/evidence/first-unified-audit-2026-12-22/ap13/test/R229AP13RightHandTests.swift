import XCTest

/// R229 · 第一次统一审计 A-P13 的右手点按弹框补验：底栏「右手 m」→ p/i/m/a 全列 → 选 a →
/// 只改右手、撤销 / 重做 → 保存 → 杀进程重开仍是右手 a。
/// 与 R229AP13AuditTests 同一 AP12 原创种子、全新 AP13 专用模拟器、M5 最终包；本轮不改产品源码。
final class R229AP13RightHandTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func launch() {
        app.terminate(); settle(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add entry")
    }
    private func openBook() {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder")
        placeholder.tap(); settle(0.5)
        app.typeText(stem); settle(0.8)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
        let book = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label MATCHES %@)", stem, ".*[0-9]+ 页.*")).firstMatch
        XCTAssertTrue(book.waitForExistence(timeout: 10), "S03 generated book card via search")
        book.tap(); settle(4)
    }
    private func ensureChrome() {
        if !any("工具").waitForExistence(timeout: 4) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome")
    }
    private func openEditor() {
        ensureChrome()
        any("工具").tap(); settle(1)
        let edit = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "指法编辑")).firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: 8), "工具里的指法编辑")
        edit.tap(); settle(2)
        XCTAssertTrue(any("改指法").waitForExistence(timeout: 90), "指法编辑底栏")
        settle(2)
        XCTAssertTrue(containing("还有 9 个音暂时没有指法；这些音要先到「校对」里处理，其余音现在仍可改。").waitForExistence(timeout: 20),
                      "进入编辑时明确告知 9 个跳过音暂不可改、其余可改；tree=\(app.debugDescription)")
    }

    func testAP13F_RightHandPopupUndoRedoRelaunch() {
        continueAfterFailure = false
        launch(); openBook(); openEditor()
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m").waitForExistence(timeout: 15),
                      "进入编辑默认选中第 51 小节首音，右手 m")
        let right = app.buttons["右手 m"].firstMatch
        XCTAssertTrue(right.waitForExistence(timeout: 8), "底栏右手入口")
        shot("ap13-f01-before-right-popup")
        right.tap(); settle(1)
        XCTAssertTrue(containing("这个音的右手手指").waitForExistence(timeout: 8), "右手小弹框")
        for letter in ["p", "i", "m", "a"] {
            XCTAssertTrue(app.buttons[letter].firstMatch.exists, "右手弹框有 \(letter)")
        }
        XCTAssertTrue(containing("p 拇指 · i 食指 · m 中指 · a 无名指").exists, "右手字母中文名说明")
        shot("ap13-f02-right-hand-four-choices")
        app.buttons["a"].firstMatch.tap(); settle(2)
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 a").waitForExistence(timeout: 10),
                      "选 a 后只换右手，弦品左手不变")
        XCTAssertTrue(containing("有未保存的指法修改").exists, "右手改变进入未保存状态")
        shot("ap13-f03-right-hand-a")

        let undo = app.buttons["撤销"].firstMatch
        XCTAssertTrue(undo.isEnabled, "右手改变后撤销可用"); undo.tap(); settle(2)
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m").waitForExistence(timeout: 8),
                      "撤销回右手 m")
        XCTAssertTrue(app.buttons["重做"].isEnabled, "撤销后重做可用")
        shot("ap13-f04-undo-right-m")
        app.buttons["重做"].firstMatch.tap(); settle(2)
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 a").waitForExistence(timeout: 8),
                      "重做回右手 a")
        shot("ap13-f05-redo-right-a")

        let save = app.buttons["保存指法"].firstMatch
        XCTAssertTrue(save.isEnabled, "右手 a 可保存"); save.tap(); settle(2)
        XCTAssertTrue(containing("已保存：重开这首谱仍会用你的指法").waitForExistence(timeout: 12),
                      "右手保存回执")
        XCTAssertFalse(save.isEnabled, "保存后无未保存改动")
        print("R229 AFTERSAVE savedTexts=\(app.staticTexts.allElementsBoundByIndex.prefix(50).map { $0.label }.filter { $0.contains("已保存") || $0.contains("处修改") }.joined(separator: " || "))")
        shot("ap13-f06-right-hand-saved")
        app.buttons["完成"].firstMatch.tap(); settle(2)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 12), "完成回读谱")

        launch(); openBook(); openEditor()
        print("R229 AFTERRELAUNCH texts=\(app.staticTexts.allElementsBoundByIndex.prefix(50).map { $0.label }.filter { $0.contains("已保存") || $0.contains("右手") }.joined(separator: " || "))")
        XCTAssertTrue(containing("2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 a").waitForExistence(timeout: 15),
                      "杀进程重开仍右手 a")
        XCTAssertTrue(app.buttons["右手 a"].firstMatch.exists, "重开后底栏右手入口写 a")
        shot("ap13-f07-relaunch-right-hand-a")
    }
}
