import XCTest

/// R230 · 第一次统一审计 A-P14 的写盘失败分支。运行前宿主把专用模拟器的
/// `Documents/Annotations` 目录换成同名普通文件，不改产品代码。
/// 期望：出现「批注未保存」，未保存稿留当前会话；杀进程重开后为空、不伪报落盘。
final class R230AP14FailureTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let stem = "爱的罗曼史"

    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name; a.lifetime = .keepAlways; add(a)
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func launch() {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "launch foreground")
        settle(2)
    }
    private func openBook() {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        if placeholder.waitForExistence(timeout: 4) {
            placeholder.tap(); settle(0.5)
            app.typeText(stem); settle(0.8)
            if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
        } else if app.buttons["清除搜索"].exists {
            app.buttons["清除搜索"].tap(); settle(1)
            placeholder.tap(); settle(0.5)
            app.typeText(stem); settle(0.8)
            if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
        }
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
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }
    private func openAnnotationFromTopBar() {
        let entry = app.buttons["批注"].firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 8), "annotation entry in reader top bar")
        entry.tap(); settle(1)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 8), "annotation bar")
    }
    private func drawStroke() {
        let a = app.coordinate(withNormalizedOffset: CGVector(dx: 0.30, dy: 0.31))
        let b = app.coordinate(withNormalizedOffset: CGVector(dx: 0.70, dy: 0.31))
        a.press(forDuration: 0.12, thenDragTo: b, withVelocity: .slow, thenHoldForDuration: 0.25)
        settle(1)
    }
    private func finishAnnotation() {
        app.buttons["完成"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 8), "settled back to reader")
    }

    func testAP14C_WriteFailureHonestInMemoryAndRelaunch() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "baseline page")
        openAnnotationFromTopBar()
        XCTAssertFalse(containing("批注未保存").exists, "no save failure before drawing")
        let undo = app.buttons["撤销"].firstMatch
        let redo = app.buttons["重做"].firstMatch
        let clear = app.buttons["清除本页"].firstMatch
        XCTAssertFalse(undo.isEnabled && redo.isEnabled && clear.isEnabled, "blank annotation controls disabled")
        shot("ap14-c01-annotation-before-failure")

        drawStroke()
        let failed = containing("批注未保存")
        XCTAssertTrue(failed.waitForExistence(timeout: 8), "failed write must be surfaced as 批注未保存; tree=\(app.debugDescription)")
        XCTAssertTrue(undo.isEnabled, "in-memory unsaved stroke remains undoable")
        XCTAssertTrue(clear.isEnabled, "in-memory unsaved stroke remains clearable")
        print("R230-AP14-C after draw saveFailed=\(failed.exists) undo=\(undo.isEnabled) clear=\(clear.isEnabled) notice=\(containing("已擦掉").exists)")
        shot("ap14-c02-write-failed-banner")

        settle(2)
        XCTAssertTrue(failed.exists, "save failure stays visible after redraw/wait")
        app.buttons["墨色 朱红"].tap(); settle(0.5)
        XCTAssertTrue(failed.exists, "changing ink does not hide save failure")
        XCTAssertTrue(undo.isEnabled && clear.isEnabled, "controls remain usable while save failed")
        shot("ap14-c03-write-failed-after-wait-and-ink")

        finishAnnotation()
        openAnnotationFromTopBar()
        let clearAgain = app.buttons["清除本页"].firstMatch
        XCTAssertTrue(clearAgain.isEnabled, "unsaved in-memory stroke survives closing and reopening the bar")
        XCTAssertTrue(containing("批注未保存").exists, "failed-save state persists on reopen within the same session")
        XCTAssertFalse(app.buttons["撤销"].firstMatch.isEnabled, "reopening the bar resets session history")
        shot("ap14-c04-reenter-unsaved-in-memory")

        finishAnnotation()
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "relaunch stays page 5")
        openAnnotationFromTopBar()
        let clear2 = app.buttons["清除本页"].firstMatch
        XCTAssertFalse(clear2.isEnabled, "failed write does not reappear as persisted")
        XCTAssertFalse(app.buttons["撤销"].firstMatch.isEnabled, "relaunch starts empty undo history")
        XCTAssertFalse(app.buttons["重做"].firstMatch.isEnabled, "relaunch starts empty redo history")
        XCTAssertFalse(containing("批注未保存").exists, "empty relaunch annotation has no stale save error")
        print("R230-AP14-C relaunch clear=\(clear2.isEnabled) undo=\(app.buttons["撤销"].firstMatch.isEnabled) redo=\(app.buttons["重做"].firstMatch.isEnabled) failed=\(containing("批注未保存").exists)")
        shot("ap14-c05-relaunch-empty-not-false-persisted")
        finishAnnotation()
        print("R230-AP14-C DONE")
    }
}
