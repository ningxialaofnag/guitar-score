import XCTest

/// R230 · 第一次统一审计 A-P14「批注」：M5 同一最终包、全新 AP14 专用模拟器。
/// 只经真实界面点按/拖动/长按/翻页/撤销/清除并留证，不改产品源码、不动验收期望。
/// 起点沿用 AP12 原创种子：《爱的罗曼史》第 5 / 11 页，Annotations 为空，笔色深棕/笔粗中。
final class R230AP14AuditTests: XCTestCase {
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
    private func launch(_ args: [String] = ["--skip-guide"]) {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = args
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
    private func waitPage(_ expected: String, timeout: Double = 8) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        repeat {
            if pageText() == expected { return true }
            usleep(200_000)
        } while Date() < deadline
        return false
    }
    private func waitEnabled(_ element: XCUIElement, _ expected: Bool, timeout: Double = 8) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        repeat {
            if element.exists && element.isEnabled == expected { return true }
            usleep(200_000)
        } while Date() < deadline
        return false
    }
    private func waitSelected(_ element: XCUIElement, _ expected: Bool, timeout: Double = 5) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        repeat {
            if element.exists && element.isSelected == expected { return true }
            usleep(200_000)
        } while Date() < deadline
        return false
    }
    private func openAnnotationFromTopBar() {
        let entry = app.buttons["批注"].firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 8), "annotation entry in reader top bar")
        entry.tap(); settle(1)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 8), "annotation bar")
    }
    private func drawStroke(_ y: Double = 0.31) {
        let a = app.coordinate(withNormalizedOffset: CGVector(dx: 0.30, dy: y))
        let b = app.coordinate(withNormalizedOffset: CGVector(dx: 0.70, dy: y))
        a.press(forDuration: 0.12, thenDragTo: b, withVelocity: .slow, thenHoldForDuration: 0.25)
        settle(1)
    }
    private func finishAnnotation() {
        let done = app.buttons["完成"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 5), "annotation bar before finish")
        done.tap(); settle(1)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 8), "settled back to reader")
        XCTAssertFalse(app.buttons["完成"].firstMatch.exists, "annotation bar closed")
    }
    private func navigatorButton() -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签，")).firstMatch
    }
    private func navigate(toPage number: Int) {
        let nav = navigatorButton()
        XCTAssertTrue(nav.waitForExistence(timeout: 6), "top page label opens navigator while annotating")
        nav.tap(); settle(1)
        XCTAssertTrue(containing("页码与书签").waitForExistence(timeout: 5), "navigator title")
        let jump = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "跳到第 \(number) 页")).firstMatch
        XCTAssertTrue(jump.waitForExistence(timeout: 5), "jump cell for page \(number)")
        jump.tap(); settle(2)
        XCTAssertTrue(waitPage("第 \(number) / 11 页"), "page \(number) after jump; actual=\(pageText())")
    }
}

extension R230AP14AuditTests {
    /// 顶栏入口：空历史；四色三档；先后两笔用朱红粗/靛蓝细；切回深棕中不动旧笔；
    /// 两次撤销/两次重做成对；橡皮只擦一笔并可撤销恢复；清页先确认（取消保留、确认清空且不可撤销）；
    /// 再画两笔、完成、杀进程重开：笔迹加载、朱红粗仍选中、撤销重做是新会话禁用。
    func testAP14A_TopBarInkWidthUndoEraserClearPersist() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "baseline page")
        shot("ap14-a01-reader-baseline")

        openAnnotationFromTopBar()
        let undo = app.buttons["撤销"].firstMatch
        let redo = app.buttons["重做"].firstMatch
        let clear = app.buttons["清除本页"].firstMatch
        XCTAssertTrue(undo.exists && redo.exists && clear.exists, "annotation bar controls")
        XCTAssertFalse(undo.isEnabled, "blank history undo disabled")
        XCTAssertFalse(redo.isEnabled, "blank history redo disabled")
        XCTAssertFalse(clear.isEnabled, "blank page clear disabled")
        for ink in ["墨色 深棕", "墨色 墨黑", "墨色 靛蓝", "墨色 朱红"] {
            XCTAssertTrue(app.buttons[ink].exists, "four ink choices: \(ink)")
        }
        for width in ["笔粗 细", "笔粗 中", "笔粗 粗"] {
            XCTAssertTrue(app.buttons[width].exists, "three width choices: \(width)")
        }
        XCTAssertTrue(app.buttons["墨色 深棕"].isSelected, "seed ink brown selected")
        XCTAssertTrue(app.buttons["笔粗 中"].isSelected, "seed width medium selected")
        XCTAssertTrue(app.buttons["笔"].isSelected, "pen selected by default")
        XCTAssertFalse(app.buttons["橡皮"].isSelected, "eraser not selected by default")
        XCTAssertFalse(containing("批注未保存").exists, "normal start has no save error")
        let inkStates = ["墨色 深棕", "墨色 墨黑", "墨色 靛蓝", "墨色 朱红"].map { "\($0):\(app.buttons[$0].isSelected)" }.joined(separator: ",")
        let widthStates = ["笔粗 细", "笔粗 中", "笔粗 粗"].map { "\($0):\(app.buttons[$0].isSelected)" }.joined(separator: ",")
        print("R230-AP14-A blank undo=\(undo.isEnabled) redo=\(redo.isEnabled) clear=\(clear.isEnabled) ink=\(inkStates) widths=\(widthStates)")
        shot("ap14-a02-annotation-empty")

        app.buttons["墨色 朱红"].tap(); XCTAssertTrue(waitSelected(app.buttons["墨色 朱红"], true), "red selected")
        app.buttons["笔粗 粗"].tap(); XCTAssertTrue(waitSelected(app.buttons["笔粗 粗"], true), "bold selected")
        drawStroke(0.31)
        XCTAssertTrue(waitEnabled(undo, true), "first stroke undo available")
        XCTAssertTrue(waitEnabled(clear, true), "first stroke clear available")
        XCTAssertFalse(redo.isEnabled, "first stroke has no redo")
        print("R230-AP14-A first stroke undo=\(undo.isEnabled) redo=\(redo.isEnabled) clear=\(clear.isEnabled)")
        shot("ap14-a03-first-red-bold")

        app.buttons["墨色 靛蓝"].tap(); XCTAssertTrue(waitSelected(app.buttons["墨色 靛蓝"], true), "blue selected")
        app.buttons["笔粗 细"].tap(); XCTAssertTrue(waitSelected(app.buttons["笔粗 细"], true), "fine selected")
        drawStroke(0.41)
        XCTAssertTrue(waitEnabled(clear, true), "two strokes clear available")
        XCTAssertTrue(undo.isEnabled, "two strokes undo available")
        shot("ap14-a04-two-strokes-red-bold-blue-fine")

        app.buttons["墨色 深棕"].tap(); XCTAssertTrue(waitSelected(app.buttons["墨色 深棕"], true), "brown selected again")
        app.buttons["笔粗 中"].tap(); XCTAssertTrue(waitSelected(app.buttons["笔粗 中"], true), "medium selected again")
        shot("ap14-a05-selection-changed-old-strokes-unchanged")

        undo.tap(); settle(0.8)
        XCTAssertTrue(containing("已撤销").waitForExistence(timeout: 3), "undo notice")
        XCTAssertTrue(clear.isEnabled, "undo second stroke leaves first clearable")
        XCTAssertTrue(redo.isEnabled, "undo enables redo")
        shot("ap14-a06-undo-second-stroke")

        undo.tap(); settle(0.8)
        XCTAssertTrue(waitEnabled(clear, false), "undo both makes clear disabled")
        XCTAssertTrue(redo.isEnabled, "redo available after undoing both")
        shot("ap14-a07-undo-both-empty")

        redo.tap(); settle(0.8)
        XCTAssertTrue(containing("已重做").waitForExistence(timeout: 3), "redo notice")
        XCTAssertTrue(waitEnabled(clear, true), "redo first stroke restores clear")
        XCTAssertTrue(redo.isEnabled, "second redo still available")
        shot("ap14-a08-redo-first-stroke")

        redo.tap(); settle(0.8)
        XCTAssertTrue(waitEnabled(redo, false), "redo exhausted after both restored")
        XCTAssertTrue(undo.isEnabled, "undo available after redo both")
        XCTAssertTrue(clear.isEnabled, "both strokes back")
        shot("ap14-a09-redo-both-strokes")

        app.buttons["橡皮"].tap(); settle(0.4)
        XCTAssertTrue(app.buttons["橡皮"].isSelected, "eraser selected")
        XCTAssertTrue(containing("橡皮：点一笔擦掉；擦错了可以点「撤销」恢复。").exists, "eraser explanation")
        shot("ap14-a10-eraser-mode")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.50, dy: 0.31)).tap(); settle(1)
        XCTAssertTrue(containing("已擦掉 1 笔").waitForExistence(timeout: 4), "eraser removes one stroke")
        XCTAssertTrue(clear.isEnabled, "one other stroke still remains")
        XCTAssertTrue(undo.isEnabled, "erasure undo available")
        shot("ap14-a11-erased-first-stroke")
        undo.tap(); settle(0.8)
        XCTAssertTrue(containing("已撤销").waitForExistence(timeout: 3), "undo erasure notice")
        XCTAssertTrue(clear.isEnabled, "undo restores erased stroke")
        shot("ap14-a12-undo-erasure-restored")

        clear.tap(); settle(0.5)
        let dlgTitle = containing("清除本页批注？")
        XCTAssertTrue(dlgTitle.waitForExistence(timeout: 4), "clear confirmation title")
        XCTAssertTrue(containing("将清除本页 2 条笔迹，清除后无法撤销。").exists, "clear confirmation states count and irreversible")
        shot("ap14-a13-clear-confirm-two")
        app.buttons["取消"].firstMatch.tap(); settle(0.7)
        XCTAssertFalse(dlgTitle.exists, "cancel closes clear dialog")
        XCTAssertTrue(clear.isEnabled, "cancel keeps strokes")
        XCTAssertTrue(undo.isEnabled, "cancel does not clear history")
        shot("ap14-a14-clear-cancelled")

        clear.tap(); settle(0.5)
        XCTAssertTrue(dlgTitle.waitForExistence(timeout: 4), "second clear confirmation")
        app.buttons["清除"].firstMatch.tap(); settle(1)
        XCTAssertFalse(dlgTitle.exists, "confirm closes clear dialog")
        XCTAssertTrue(waitEnabled(clear, false), "confirmed clear removes all strokes")
        XCTAssertFalse(undo.isEnabled, "confirmed clear resets undo")
        XCTAssertFalse(redo.isEnabled, "confirmed clear resets redo")
        shot("ap14-a15-cleared-empty")

        // Confirm clear wiped old ink; then create the final two persisted strokes with distinct ink/width.
        app.buttons["笔"].tap(); settle(0.3)
        XCTAssertTrue(waitSelected(app.buttons["笔"], true), "pen reselected")
        app.buttons["墨色 朱红"].tap(); XCTAssertTrue(waitSelected(app.buttons["墨色 朱红"], true), "red selected for saved stroke")
        app.buttons["笔粗 粗"].tap(); XCTAssertTrue(waitSelected(app.buttons["笔粗 粗"], true), "bold selected for saved stroke")
        drawStroke(0.31)
        XCTAssertTrue(waitEnabled(clear, true), "saved first stroke present")
        app.buttons["墨色 靛蓝"].tap(); XCTAssertTrue(waitSelected(app.buttons["墨色 靛蓝"], true), "blue selected for saved second stroke")
        app.buttons["笔粗 细"].tap(); XCTAssertTrue(waitSelected(app.buttons["笔粗 细"], true), "fine selected for saved second stroke")
        drawStroke(0.41)
        XCTAssertTrue(waitEnabled(clear, true), "two saved strokes present")
        app.buttons["墨色 朱红"].tap(); XCTAssertTrue(waitSelected(app.buttons["墨色 朱红"], true), "red reselected as last choice")
        app.buttons["笔粗 粗"].tap(); XCTAssertTrue(waitSelected(app.buttons["笔粗 粗"], true), "bold reselected as last choice")
        shot("ap14-a16-two-saved-strokes-last-choice-red-bold")
        XCTAssertFalse(containing("批注未保存").exists, "normal saves have no failure")
        finishAnnotation()
        shot("ap14-a17-reader-after-finish")

        launch(); openBook(); ensureChrome()
        XCTAssertTrue(waitPage("第 5 / 11 页"), "relaunch stays page 5; actual=\(pageText())")
        openAnnotationFromTopBar()
        let undo2 = app.buttons["撤销"].firstMatch
        let redo2 = app.buttons["重做"].firstMatch
        let clear2 = app.buttons["清除本页"].firstMatch
        XCTAssertTrue(waitEnabled(clear2, true), "relaunched annotation loads saved strokes")
        XCTAssertFalse(undo2.isEnabled, "relaunched annotation has fresh undo history")
        XCTAssertFalse(redo2.isEnabled, "relaunched annotation has fresh redo history")
        XCTAssertTrue(waitSelected(app.buttons["墨色 朱红"], true), "ink red survives relaunch")
        XCTAssertTrue(waitSelected(app.buttons["笔粗 粗"], true), "width bold survives relaunch")
        XCTAssertTrue(app.buttons["笔"].isSelected, "tool is pen after relaunch")
        print("R230-AP14-A relaunch undo=\(undo2.isEnabled) redo=\(redo2.isEnabled) clear=\(clear2.isEnabled) red=\(app.buttons["墨色 朱红"].isSelected) bold=\(app.buttons["笔粗 粗"].isSelected)")
        shot("ap14-a18-relaunch-strokes-and-selected-red-bold")
        finishAnnotation()
        print("R230-AP14-A DONE")
    }
}

extension R230AP14AuditTests {
    /// 长按隐藏控件后的谱面进批注：不翻页；落两页各一笔；用真实页码清单翻页后本次撤销/重做清空、
    /// 橡皮切回笔；原页笔迹仍在；完成、杀进程重开，再以同位置长按进入加载两页已存笔迹。
    func testAP14B_LongPressPageTurnHistoryAndPerPagePersist() {
        continueAfterFailure = false
        launch(); openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "baseline page")
        shot("ap14-b01-reader-page5-before-longpress")
        let center = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        center.tap(); settle(1)
        XCTAssertFalse(any("工具").exists, "chrome hidden before long press")
        shot("ap14-b02-chrome-hidden")

        let score = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.60))
        score.press(forDuration: 0.9); settle(1.5)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 8), "long press enters annotation")
        XCTAssertTrue(app.buttons["橡皮"].exists, "annotation tools visible")
        XCTAssertTrue(any("工具").exists, "annotation mode shows reader chrome")
        XCTAssertEqual(pageText(), "第 5 / 11 页", "long press does not turn page")
        let undo = app.buttons["撤销"].firstMatch
        let redo = app.buttons["重做"].firstMatch
        let clear = app.buttons["清除本页"].firstMatch
        XCTAssertFalse(undo.isEnabled, "fresh long-press session undo disabled")
        XCTAssertFalse(redo.isEnabled, "fresh long-press session redo disabled")
        XCTAssertFalse(clear.isEnabled, "fresh long-press page clear disabled")
        XCTAssertFalse(containing("批注未保存").exists, "fresh long-press session has no save error")
        shot("ap14-b03-longpress-blank-page5")

        drawStroke(0.31)
        XCTAssertTrue(waitEnabled(undo, true), "page5 stroke undo available")
        XCTAssertTrue(waitEnabled(clear, true), "page5 stroke clear available")
        shot("ap14-b04-page5-stroke")
        app.buttons["橡皮"].tap(); settle(0.4)
        XCTAssertTrue(app.buttons["橡皮"].isSelected, "eraser selected before page turn")
        shot("ap14-b05-page5-eraser-selected")

        navigate(toPage: 6)
        XCTAssertTrue(app.buttons["完成"].exists, "still in annotation after page turn")
        XCTAssertFalse(undo.isEnabled, "page turn clears undo history")
        XCTAssertFalse(redo.isEnabled, "page turn clears redo history")
        XCTAssertFalse(clear.isEnabled, "page6 has no strokes yet")
        XCTAssertTrue(app.buttons["笔"].isSelected, "page turn resets input to pen")
        XCTAssertFalse(app.buttons["橡皮"].isSelected, "page turn leaves eraser")
        print("R230-AP14-B after flip5to6 page=\(pageText()) undo=\(undo.isEnabled) redo=\(redo.isEnabled) clear=\(clear.isEnabled) pen=\(app.buttons["笔"].isSelected)")
        shot("ap14-b06-page6-history-cleared-pen-reset")

        drawStroke(0.31)
        XCTAssertTrue(waitEnabled(undo, true), "page6 stroke undo available")
        XCTAssertTrue(waitEnabled(clear, true), "page6 stroke clear available")
        shot("ap14-b07-page6-stroke")
        navigate(toPage: 5)
        XCTAssertFalse(undo.isEnabled, "second page turn clears undo history")
        XCTAssertFalse(redo.isEnabled, "second page turn clears redo history")
        XCTAssertTrue(waitEnabled(clear, true), "page5's earlier stroke still present after returning")
        shot("ap14-b08-page5-stroke-retained-history-empty")
        finishAnnotation()
        shot("ap14-b09-reader-after-finish")

        launch(); openBook(); ensureChrome()
        XCTAssertTrue(waitPage("第 5 / 11 页"), "relaunch restores page 5; actual=\(pageText())")
        center.tap(); settle(1)
        XCTAssertFalse(any("工具").exists, "chrome hidden again before second long press")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.60)).press(forDuration: 0.9); settle(1.5)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 8), "second long press enters annotation")
        let clear2 = app.buttons["清除本页"].firstMatch
        XCTAssertTrue(waitEnabled(clear2, true), "relaunch long press loads page5 saved stroke")
        XCTAssertFalse(app.buttons["撤销"].firstMatch.isEnabled, "relaunch history undo disabled")
        XCTAssertFalse(app.buttons["重做"].firstMatch.isEnabled, "relaunch history redo disabled")
        shot("ap14-b10-relaunch-longpress-loads-page5-stroke")

        navigate(toPage: 6)
        XCTAssertTrue(waitEnabled(app.buttons["清除本页"].firstMatch, true), "page6 saved stroke also loaded after relaunch")
        XCTAssertFalse(app.buttons["撤销"].firstMatch.isEnabled, "page6 relaunch undo disabled")
        XCTAssertFalse(app.buttons["重做"].firstMatch.isEnabled, "page6 relaunch redo disabled")
        shot("ap14-b11-relaunch-page6-stroke-persisted")
        finishAnnotation()
        print("R230-AP14-B DONE")
    }
}
