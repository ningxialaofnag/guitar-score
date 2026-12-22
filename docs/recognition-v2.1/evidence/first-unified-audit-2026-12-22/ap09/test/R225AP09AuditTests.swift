import XCTest

/// 第一次统一审计 · A-P09：原谱识别完成 → 校对改谱 → 问题确认 → 保存 → 重开。
/// 只走 M5 封存的最终包和真实界面；启动只传 --skip-guide，不改产品源码。
final class R225AP09AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func buttonExact(_ label: String) -> XCUIElement { app.buttons[label].firstMatch }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(120).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(120).map { $0.label }
    }
    private func settle(_ s: Double = 1) { Thread.sleep(forTimeInterval: s) }
    private func mark(_ line: String) {
        FileHandle.standardOutput.write(Data((line + "\n").utf8))
    }
    private func launch() {
        app.terminate(); settle(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["--skip-guide"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "foreground")
        settle(2.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "library add; labels=\(labels("添加").prefix(8))")
    }
    private func clearSearchIfAny() {
        if app.buttons["清除搜索"].exists { app.buttons["清除搜索"].tap(); settle(1) }
        XCTAssertTrue(app.staticTexts["搜索标题或作曲家"].waitForExistence(timeout: 6), "empty search placeholder")
    }
    private func typeSearch(_ text: String) {
        let placeholder = app.staticTexts["搜索标题或作曲家"]
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder")
        placeholder.tap(); settle(0.4)
        app.typeText(text); settle(0.9)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.7) }
    }
    private func waitForPicker() {
        XCTAssertTrue(app.buttons["取消"].firstMatch.waitForExistence(timeout: 12), "system file picker cancel")
        let deadline = Date().addingTimeInterval(12)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "system file picker rows")
    }
    private func selectFixture(_ fragment: String) {
        let target = app.cells.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
        if !target.waitForExistence(timeout: 2.5) {
            for name in ["我的iPad", "我的 iPad", "浏览"] {
                let entry = app.staticTexts[name].firstMatch
                if entry.waitForExistence(timeout: 1.2) && entry.isHittable {
                    entry.tap(); settle(1.3)
                    if target.exists { break }
                }
            }
        }
        if !target.waitForExistence(timeout: 2) {
            let folder = app.cells.matching(
                NSPredicate(format: "identifier BEGINSWITH %@ OR label CONTAINS %@", "吉他谱务,", "吉他谱务")
            ).firstMatch
            if folder.waitForExistence(timeout: 5) { folder.tap(); settle(2) }
        }
        if !target.exists {
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "AP09-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 5) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 8), "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(24).map { $0.label })")
        print("R225 picker fixture=\(target.label)")
        target.tap(); settle(2)
    }
    private func importOriginalViaFiles() {
        clearSearchIfAny()
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add before menu")
        any("添加").tap(); settle(1)
        let entry = containing("导入原谱")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "normal original import entry; buttons=\(buttons("导入").prefix(10))")
        entry.tap(); settle(2)
        waitForPicker()
        selectFixture("AP09-fullpage")
        settle(2)
        XCTAssertFalse(containing("导入原乐谱失败").exists, "no original import failure banner")
        print("R225 imported original=AP09-fullpage")
    }
    private func originalCard() -> XCUIElement {
        clearSearchIfAny()
        typeSearch("AP09-fullpage")
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "AP09-fullpage", "1 页")).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 20), "original card AP09-fullpage; labels=\(labels("AP09").prefix(10))")
        print("R225 original card=\(card.label)")
        return card
    }
    private func waitReady(_ timeout: Double) {
        let title = any("校对乐谱")
        let failed = any("识别失败")
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if title.exists { break }
            if failed.exists { break }
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertTrue(title.exists, "proofreading ready; labels=\(labels("识别").prefix(20))")
        XCTAssertFalse(failed.exists, "recognition did not fail")
        settle(2)
    }
    private func saveScore() -> String { "保存到乐谱" }
    private func ensureReaderChrome() {
        if !any("工具").waitForExistence(timeout: 10) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15), "reader chrome visible; labels=\(labels("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no page text)"
    }

    // A. 干净原谱经长按识别进入校对（真实 sourceOriginalId 路径）：
    // 改第一音时值产生「1 处需要确认」→ 确认/撤销/重做→旧确认失效→重新确认→返回提醒继续校对→
    // Library 只读注入保存失败仍留稿→恢复后重试保存成功→打开看谱。
    func testAP09OriginalEditIssueConfirmUndoRedoLeaveGuardAndSave() {
        continueAfterFailure = false
        launch()
        importOriginalViaFiles()
        let card = originalCard()
        shot("ap09-01-original-card")
        card.press(forDuration: 1.4); settle(1.3)
        XCTAssertTrue(buttonExact("识别").waitForExistence(timeout: 6), "long-press 识别 menu; buttons=\(buttons("").prefix(25))")
        buttonExact("识别").tap()
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40), "preflight heading")
        XCTAssertTrue(app.buttons["开始识别"].waitForExistence(timeout: 10), "preflight start button")
        XCTAssertTrue(containing("AP09-fullpage").waitForExistence(timeout: 15), "preflight names AP09 page")
        shot("ap09-02-preflight")
        app.buttons["开始识别"].tap()
        waitReady(300)
        XCTAssertTrue(containing("AP09-fullpage.png").exists, "proofreading names the original file")
        XCTAssertTrue(containing("尚未保存").exists, "new recognition is unsaved")
        XCTAssertTrue(containing("未发现谱面问题").waitForExistence(timeout: 15), "initial clean issue rail")
        XCTAssertTrue(containing("2 个音无指法").exists, "existing D-096 warning visible")
        XCTAssertTrue(app.buttons["保存到乐谱"].exists, "initial save enabled")
        print("R225 READY issues=\(labels("确认").prefix(10)) rail=\(labels("谱面问题").prefix(6))")
        shot("ap09-03-proofreading-ready")

        // 点第一系统第一个音（整页模式校准坐标），打开时值弹层。
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.2065, dy: 0.220)).tap(); settle(1.2)
        XCTAssertTrue(containing("时值 · 点选即改").waitForExistence(timeout: 5), "duration popup title; labels=\(labels("时值").prefix(8))")
        XCTAssertTrue(app.buttons["全音符"].waitForExistence(timeout: 5), "whole-note choice")
        shot("ap09-04-duration-popup")
        app.buttons["全音符"].tap(); settle(2.5)

        XCTAssertTrue(containing("1 处需要确认").waitForExistence(timeout: 10), "edit creates one unresolved issue")
        XCTAssertTrue(containing("问题 · 第 1 小节 · 整小节").exists, "issue card location")
        XCTAssertTrue(containing("实际 7 拍，4/4 要求 4 拍，多了 3 拍").exists, "issue card reason")
        XCTAssertTrue(containing("怎么改：").exists, "issue card fix hint")
        let gatedSave = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "保存到乐谱（还有 1 处）")).firstMatch
        XCTAssertTrue(gatedSave.waitForExistence(timeout: 5), "save button truthfully counts remaining issue; buttons=\(buttons("保存").prefix(10))")
        XCTAssertFalse(gatedSave.isEnabled, "save is disabled while one issue remains unconfirmed")
        print("R225 AFTER_EDIT issue=\(labels("处需要确认").prefix(5)) card=\(labels("第 1 小节").prefix(5)) buttons=\(buttons("保存").prefix(5))")
        shot("ap09-05-edit-one-issue-save-gated")

        // 确认保留 → 按钮解除；撤销使旧确认失效；重做后必须重新确认。
        XCTAssertTrue(app.buttons["确认保留"].waitForExistence(timeout: 5), "confirm keep button")
        app.buttons["确认保留"].tap(); settle(1.2)
        XCTAssertTrue(containing("1 处已确认").waitForExistence(timeout: 8), "one issue acknowledged")
        XCTAssertTrue(app.buttons["保存到乐谱"].waitForExistence(timeout: 5), "save enabled after acknowledgement")
        XCTAssertTrue(app.buttons["保存到乐谱"].isEnabled, "enabled save after confirmation")
        shot("ap09-06-issue-acknowledged-save-enabled")
        print("R225 ACK text=\(labels("处已确认").prefix(5)) saveEnabled=\(app.buttons["保存到乐谱"].isEnabled)")

        XCTAssertTrue(buttonExact("↶").waitForExistence(timeout: 5), "undo button")
        XCTAssertTrue(buttonExact("↶").isEnabled, "undo enabled after edit")
        buttonExact("↶").tap(); settle(2)
        XCTAssertTrue(containing("未发现谱面问题").waitForExistence(timeout: 8), "undo restores clean score")
        XCTAssertFalse(containing("处需要确认").exists, "no issue after undo")
        shot("ap09-07-after-undo-clean")
        XCTAssertTrue(buttonExact("↷").waitForExistence(timeout: 5), "redo button")
        XCTAssertTrue(buttonExact("↷").isEnabled, "redo enabled after undo")
        buttonExact("↷").tap(); settle(2)
        XCTAssertTrue(containing("1 处需要确认").waitForExistence(timeout: 10), "redo re-raises issue without old acknowledgement")
        XCTAssertFalse(containing("1 处已确认").exists, "old acknowledgement invalidated by undo")
        shot("ap09-08-after-redo-reconfirm-required")
        XCTAssertTrue(app.buttons["确认保留"].waitForExistence(timeout: 5), "reconfirm after redo")
        app.buttons["确认保留"].tap(); settle(1.2)
        XCTAssertTrue(containing("1 处已确认").waitForExistence(timeout: 8), "reconfirmed")
        shot("ap09-09-reconfirmed-save-enabled")

        // 未保存返回提醒：继续校对留在本页，改稿与确认不丢。
        XCTAssertTrue(buttonExact("返回乐谱").waitForExistence(timeout: 5), "back to score button")
        buttonExact("返回乐谱").tap(); settle(1.2)
        XCTAssertTrue(containing("本页还没保存").waitForExistence(timeout: 6), "unsaved leave dialog title")
        XCTAssertTrue(containing("若要保留，请先点「继续校对」，再保存到乐谱").exists, "unsaved leave dialog explanation")
        XCTAssertTrue(app.buttons["继续校对"].exists, "continue proofreading button")
        shot("ap09-10-unsaved-leave-dialog")
        app.buttons["继续校对"].tap(); settle(1)
        XCTAssertTrue(any("校对乐谱").exists, "stays on proofreading")
        XCTAssertTrue(containing("1 处已确认").exists, "acknowledgement retained after staying")
        XCTAssertTrue(app.buttons["确认保留"].exists == false, "confirmed state stays confirmed")

        // 宿主把 Documents/Library 设为只读，真实保存应失败但回执不关闭校对页、不丢稿。
        print("R225_MARKER_LOCK_LIBRARY")
        mark("R225_MARKER_LOCK_LIBRARY")
        Thread.sleep(forTimeInterval: 2.0)
        let save = app.buttons["保存到乐谱"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 5), "save button after lock")
        save.tap(); settle(2)
        XCTAssertTrue(app.buttons["重试保存"].waitForExistence(timeout: 30), "save failure shows retry; buttons=\(buttons("保存").prefix(10))")
        XCTAssertTrue(any("校对乐谱").exists, "save failure keeps proofreading open")
        XCTAssertTrue(containing("尚未保存").exists, "save failure keeps unsaved state")
        XCTAssertFalse(app.buttons["打开曲谱"].exists, "no open score action after failed save")
        XCTAssertTrue(containing("1 处已确认").exists, "acknowledgement retained after failed save")
        print("R225 SAVE_FAILURE labels=\(labels("保存失败").prefix(6)) retry=\(app.buttons["重试保存"].label) buttons=\(buttons("保存").prefix(8))")
        shot("ap09-11-save-failure-stays-open")
        print("R225_MARKER_RESTORE_LIBRARY")
        mark("R225_MARKER_RESTORE_LIBRARY")
        Thread.sleep(forTimeInterval: 2.0)

        app.buttons["重试保存"].tap()
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 120), "retry save succeeds and offers open score")
        XCTAssertFalse(containing("尚未保存").exists, "saved proofreading clean subtitle")
        XCTAssertTrue(any("校对乐谱").exists, "still in proofreading after save")
        shot("ap09-12-retry-save-succeeded")
        print("R225 SAVED labels=\(labels("保存").prefix(8)) buttons=\(buttons("打开").prefix(5))")

        app.buttons["打开曲谱"].tap()
        ensureReaderChrome()
        let page = pageText()
        print("R225 OPENED reader page=\(page) title=\(labels("AP09").prefix(8))")
        XCTAssertNotEqual(page, "(no page text)", "saved edited score opens in the real reader")
        shot("ap09-13-opened-saved-edited-score")
        print("R225_MARKER_AFTER_EDIT_SAVE_OPEN")
    }

    // B. 终止后普通启动，重新从曲库打开刚保存的谱面，仍能进入看谱第 1 页。
    func testAP09EditedScoreReopensAfterTerminate() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        typeSearch("AP09-fullpage")
        let scoreCard = app.buttons.matching(
            NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "AP09-fullpage", " 页")
        ).firstMatch
        XCTAssertTrue(scoreCard.waitForExistence(timeout: 15), "saved generated score after restart; labels=\(labels("AP09").prefix(12))")
        print("R225_REOPEN card=\(scoreCard.label)")
        shot("ap09-14-library-after-restart")
        scoreCard.tap()
        ensureReaderChrome()
        let page = pageText()
        print("R225_REOPEN page=\(page)")
        XCTAssertNotEqual(page, "(no page text)", "saved edited score reopens after terminate")
        shot("ap09-15-reopened-after-restart")
    }

    private func openRecognitionImport() {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add")
        any("添加").tap(); settle(1)
        let entry = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "识别导入")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "add menu recognition import; buttons=\(buttons("识别").prefix(8))")
        entry.tap(); settle(2)
        XCTAssertTrue(any("识别导入").waitForExistence(timeout: 8), "recognition import heading")
    }
    private func selectFixtureFromPicker(_ fragment: String) {
        waitForPicker()
        selectFixture(fragment)
    }
    private func openWholePDFQueue() {
        openRecognitionImport()
        let whole = containing("按页识别整本 PDF")
        XCTAssertTrue(whole.waitForExistence(timeout: 6), "whole-book PDF recognition action; labels=\(labels("按页").prefix(8))")
        whole.tap(); settle(2)
        selectFixtureFromPicker("three-pages-omr-page")
        XCTAssertTrue(containing("已加入后台识别队列").waitForExistence(timeout: 30), "enqueue notice; labels=\(labels("已加入").prefix(5))")
    }
    private func summaryTexts() -> [String] {
        let prefixes = ["等待 ", "识别中 ", "已完成 ", "失败 ", "已取消 "]
        return app.staticTexts.allElementsBoundByIndex.map { $0.label }.filter { label in
            label.hasSuffix("页") && prefixes.contains { label.hasPrefix($0) }
        }
    }
    private func waitSummary(_ fragments: [String], timeout: Double, _ why: String) {
        let deadline = Date().addingTimeInterval(timeout)
        var current: [String] = []
        while Date() < deadline {
            current = summaryTexts()
            if current.contains(where: { s in fragments.allSatisfy { s.contains($0) } }) {
                print("R225 SUMMARY \(why)=\(current.first(where: { s in fragments.allSatisfy { s.contains($0) } })!)")
                return
            }
            Thread.sleep(forTimeInterval: 0.2)
        }
        XCTFail("summary missing \(fragments) for \(why); got=\(current) texts=\(app.staticTexts.allElementsBoundByIndex.prefix(70).map { $0.label })")
    }

    // C. 用现成三页可识别 PDF 入队完成，再进入第 1/3 页校对，验证多页「下一页」先确认：
    // 继续校对留在原页，放弃并换页到第 2/3 页且未保存的改稿不写盘。
    func testAP09MultiPageSwitchGuardAndDiscard() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        openWholePDFQueue()
        let bar = containing("查看队列")
        XCTAssertTrue(bar.waitForExistence(timeout: 15), "library queue bar after enqueue")
        bar.tap(); settle(1.2)
        XCTAssertTrue(any("识别队列").waitForExistence(timeout: 8), "queue screen heading")
        if !summaryTexts().contains(where: { $0.contains("已完成 3 页") }) {
            waitSummary(["已完成 3 页"], timeout: 300, "three pages complete")
        }
        let openBook = app.buttons["打开指法谱"].firstMatch
        XCTAssertTrue(openBook.waitForExistence(timeout: 120), "three pages merged and openable; summary=\(summaryTexts())")
        shot("ap09-16-queue-three-pages-complete")

        XCTAssertTrue(app.buttons["返回"].firstMatch.waitForExistence(timeout: 5), "queue back")
        app.buttons["返回"].firstMatch.tap(); settle(1.5)
        XCTAssertTrue(any("添加").waitForExistence(timeout: 15), "back to library")
        clearSearchIfAny()
        typeSearch("three-pages-omr-page")
        let original = app.buttons.matching(
            NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "three-pages-omr-page", "3 页")
        ).firstMatch
        XCTAssertTrue(original.waitForExistence(timeout: 15), "3-page original card; labels=\(labels("three-pages").prefix(12))")
        original.press(forDuration: 1.4); settle(1.3)
        XCTAssertTrue(buttonExact("识别").waitForExistence(timeout: 6), "long-press recognition for three-pages")
        buttonExact("识别").tap()
        waitReady(90)
        XCTAssertTrue(containing("第 1/3 页").waitForExistence(timeout: 15), "cached page 1 of 3 opens in proofreading; labels=\(labels("第 ").prefix(10))")
        shot("ap09-17-multipage-proofreading-page1")
        XCTAssertTrue(containing("未发现谱面问题").waitForExistence(timeout: 10), "page1 initial clean rail")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.2065, dy: 0.220)).tap(); settle(1.2)
        XCTAssertTrue(app.buttons["全音符"].waitForExistence(timeout: 5), "duration popup on page1")
        app.buttons["全音符"].tap(); settle(2.5)
        XCTAssertTrue(containing("1 处需要确认").waitForExistence(timeout: 10), "page1 edit has one unresolved issue")

        XCTAssertTrue(buttonExact("下一页").waitForExistence(timeout: 5), "next page button")
        buttonExact("下一页").tap(); settle(1.2)
        XCTAssertTrue(containing("第 1 页还没保存").waitForExistence(timeout: 6), "switch-page unsaved title")
        XCTAssertTrue(containing("换到第 2 页会丢掉当前页的识别结果和修改").exists, "switch-page loss message")
        XCTAssertTrue(app.buttons["继续校对"].exists, "continue proofreading on switch dialog")
        XCTAssertTrue(app.buttons["放弃并换页"].exists, "discard and switch page button")
        print("R225 SWITCH_GUARD labels=\(labels("第 1 页还没保存").prefix(6)) buttons=\(buttons("放弃").prefix(5))")
        shot("ap09-18-page-switch-unsaved-confirm")

        app.buttons["继续校对"].tap(); settle(1)
        XCTAssertTrue(any("校对乐谱").exists, "stay on proofreading after switch cancel")
        XCTAssertTrue(containing("第 1/3 页").exists && containing("1 处需要确认").exists, "page1 unsaved edit and issue retained")
        buttonExact("下一页").tap(); settle(1.2)
        XCTAssertTrue(app.buttons["放弃并换页"].waitForExistence(timeout: 5), "switch dialog again")
        app.buttons["放弃并换页"].tap(); settle(3)
        XCTAssertTrue(containing("第 2/3 页").waitForExistence(timeout: 20), "now on page 2 of 3; labels=\(labels("第 ").prefix(10))")
        XCTAssertTrue(any("校对乐谱").exists, "page2 proofreading ready")
        shot("ap09-19-page2-after-discard-switch")
        print("R225 SWITCH_DISCARD page2 labels=\(labels("第 ").prefix(8))")
    }
}
