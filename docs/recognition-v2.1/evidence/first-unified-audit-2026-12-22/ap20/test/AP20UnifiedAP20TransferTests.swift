import XCTest

/// AP20 · 统一测试 19 · A-P20 第二段（当前 release / 51 本真实原谱基线）。
/// 重验 R151 的 MusicXML / 原谱 PDF 导出取消、保存、同名替换；
/// 并把删除确认延续到真的删除：先删指法谱，再删原谱，宿主核对关联清理。
final class AP20UnifiedAP20TransferTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let baseScore = "爱的罗曼史, 未知作曲家"
    private let baseOriginal = "爱的罗曼史, 3 页"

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
    private func typeSearch(_ text: String) {
        let field = app.textViews.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 6), "library search field")
        field.tap(); settle(0.5)
        if !app.keyboards.firstMatch.waitForExistence(timeout: 2) {
            field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(0.8)
        }
        XCTAssertTrue(app.keyboards.firstMatch.exists, "search field has keyboard focus")
        app.typeText(text); settle(1.0)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func waitGone(_ e: XCUIElement, timeout: TimeInterval = 20, _ what: String) {
        let exp = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: e)
        XCTAssertEqual(XCTWaiter.wait(for: [exp], timeout: timeout), .completed, "gone: \(what)")
    }
    private func waitSavePanel(_ what: String) {
        XCTAssertTrue(app.buttons["保存"].firstMatch.waitForExistence(timeout: 40), "system save panel: \(what)")
        settle(1)
    }
    private func cancelSavePanel(_ what: String) {
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 6), "system cancel button: \(what)")
        cancel.tap()
        waitGone(app.buttons["保存"].firstMatch, "save panel dismissed after cancel")
        settle(1)
    }
    private func longPress(_ label: String) {
        let card = app.buttons[label]
        XCTAssertTrue(card.waitForExistence(timeout: 8), "card for long press: \(label)")
        card.press(forDuration: 0.9); settle(1)
    }
    private func menuExport() {
        let exp = app.buttons["导出"].firstMatch
        XCTAssertTrue(exp.waitForExistence(timeout: 5), "menu 导出")
        exp.tap()
    }
    private func saveAndReplace(_ what: String) {
        let save = app.buttons["保存"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 8), "save button: \(what)")
        save.tap(); settle(2)
        let replace = app.buttons["替换"].firstMatch
        XCTAssertTrue(replace.waitForExistence(timeout: 25), "replace prompt: \(what)")
        shot("ap20-p20-\(what)-replace-confirm")
        replace.tap()
    }
    private func confirmDeletionText(_ expectedTitle: String, _ fragments: [String], _ tag: String) {
        XCTAssertTrue(any(expectedTitle).waitForExistence(timeout: 5), "delete confirm title \(expectedTitle)")
        for f in fragments { XCTAssertTrue(containing(f).exists, "delete confirm names: \(f)") }
        shot("ap20-p20-\(tag)")
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.exists, "delete confirm has 取消")
        cancel.tap(); settle(1)
    }

    // c）指法谱 MusicXML 与的原谱 PDF：系统面板取消、保存到我的 iPad 根、同名替换。
    func testAP20P20c_ExportMusicXmlCancelSaveReplace() {
        continueAfterFailure = false
        launch()
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 6), "baseline score")
        shot("ap20-p20c-01-library-start")

        longPress(baseScore)
        XCTAssertTrue(any("乐谱信息…").exists, "score menu is up")
        XCTAssertTrue(app.buttons["导出"].exists, "score menu has 导出")
        shot("ap20-p20c-02-score-menu")
        menuExport()
        waitSavePanel("MusicXML first cancel")
        let nameField = app.textFields.matching(identifier: "DOCPicker.filenameTextField").firstMatch
        XCTAssertTrue(nameField.exists, "save-name field")
        XCTAssertEqual(nameField.value as? String, "爱的罗曼史", "MusicXML suggested name")
        shot("ap20-p20c-03-musicxml-save-panel")
        cancelSavePanel("MusicXML first cancel")
        shot("ap20-p20c-04-musicxml-cancel-no-receipt")
        XCTAssertFalse(containing("已导出").exists, "cancel leaves no export receipt")
        XCTAssertTrue(app.buttons[baseScore].exists, "cancel leaves score in library")

        longPress(baseScore); menuExport()
        waitSavePanel("MusicXML save")
        app.buttons["保存"].firstMatch.tap()
        let scoreReceipt = containing("已导出 爱的罗曼史.musicxml")
        XCTAssertTrue(scoreReceipt.waitForExistence(timeout: 30), "MusicXML saved receipt")
        print("AP20 musicxml receipt = \(scoreReceipt.label)")
        shot("ap20-p20c-05-musicxml-saved-receipt")

        longPress(baseScore); menuExport()
        waitSavePanel("MusicXML replace")
        shot("ap20-p20c-06-musicxml-save-panel-again")
        saveAndReplace("musicxml")
        XCTAssertTrue(scoreReceipt.waitForExistence(timeout: 30), "MusicXML replace receipt")
        shot("ap20-p20c-07-musicxml-replaced-receipt")
        XCTAssertTrue(app.buttons[baseScore].exists, "score still in library after export")
    }

    func testAP20P20d_ExportOriginalPdfCancelSaveReplace() {
        continueAfterFailure = false
        launch()
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 8), "baseline original")
        XCTAssertTrue(app.buttons[baseScore].exists, "baseline score still there")
        shot("ap20-p20d-01-library-before-original-export")

        longPress(baseOriginal)
        XCTAssertTrue(any("原谱信息…").exists, "original menu is up")
        XCTAssertTrue(app.buttons["导出"].exists, "original menu has 导出")
        XCTAssertFalse(app.buttons["乐谱信息…"].exists, "original menu has no score-info item")
        shot("ap20-p20d-02-original-menu")
        menuExport()
        waitSavePanel("PDF first cancel")
        let nameField = app.textFields.matching(identifier: "DOCPicker.filenameTextField").firstMatch
        XCTAssertTrue(nameField.exists, "save-name field")
        XCTAssertEqual(nameField.value as? String, "爱的罗曼史", "PDF suggested name")
        shot("ap20-p20d-03-pdf-save-panel")
        cancelSavePanel("PDF first cancel")
        XCTAssertFalse(containing("已导出").exists, "PDF cancel leaves no export receipt")
        shot("ap20-p20d-04-pdf-cancel-no-receipt")
        XCTAssertTrue(app.buttons[baseOriginal].exists, "cancel leaves original in library")

        longPress(baseOriginal); menuExport()
        waitSavePanel("PDF save")
        app.buttons["保存"].firstMatch.tap()
        let pdfReceipt = containing("已导出 爱的罗曼史.pdf")
        XCTAssertTrue(pdfReceipt.waitForExistence(timeout: 30), "PDF saved receipt")
        print("AP20 pdf receipt = \(pdfReceipt.label)")
        shot("ap20-p20d-05-pdf-saved-receipt")

        longPress(baseOriginal); menuExport()
        waitSavePanel("PDF replace")
        shot("ap20-p20d-06-pdf-save-panel-again")
        saveAndReplace("pdf")
        XCTAssertTrue(pdfReceipt.waitForExistence(timeout: 30), "PDF replace receipt")
        shot("ap20-p20d-07-pdf-replaced-receipt")
        XCTAssertTrue(app.buttons[baseOriginal].exists, "original still in library after export")
    }

    // e）两种删除先看说明并取消；随后真删指法谱，确认原谱仍在、跨重启仍不在。
    //    本用例结束后宿主机核对：整本 / 缓存 / 音频文件、链接、书签位置、指法 / 节拍器 / 最近记录等清理。
    func testAP20P20e_DeleteScoreConfirmCancelThenActualCleanup() {
        continueAfterFailure = false
        launch()
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseScore].waitForExistence(timeout: 8), "baseline score")
        XCTAssertTrue(app.buttons[baseOriginal].exists, "baseline original")
        shot("ap20-p20e-01-before-delete-menu")

        longPress(baseScore)
        XCTAssertTrue(app.buttons["删除"].firstMatch.exists, "score menu 删除")
        app.buttons["删除"].firstMatch.tap(); settle(1)
        confirmDeletionText("删除这首指法谱？", ["及其批注", "原谱不受影响"], "e-02-score-delete-confirm")
        XCTAssertTrue(app.buttons[baseScore].exists, "cancel keeps score")
        XCTAssertTrue(app.buttons[baseOriginal].exists, "cancel keeps original")

        longPress(baseOriginal)
        XCTAssertTrue(app.buttons["删除"].firstMatch.exists, "original menu 删除")
        app.buttons["删除"].firstMatch.tap(); settle(1)
        confirmDeletionText("删除这份原谱？", ["它与指法谱的链接", "识别进度与暂存结果也会清除", "已生成的指法谱保留"], "e-03-original-delete-confirm")
        XCTAssertTrue(app.buttons[baseOriginal].exists, "cancel keeps original")
        XCTAssertTrue(app.buttons[baseScore].exists, "cancel keeps score")
        shot("ap20-p20e-04-library-unchanged-after-delete-cancel")

        // 真删指法谱。
        longPress(baseScore)
        app.buttons["删除"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("删除这首指法谱？").waitForExistence(timeout: 5), "score delete confirm again")
        let confirm = app.buttons["删除"].firstMatch
        XCTAssertTrue(confirm.exists, "score delete confirm action")
        confirm.tap()
        waitGone(app.buttons[baseScore], timeout: 20, "deleted score leaves library")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 8), "deleting score keeps its original")
        shot("ap20-p20e-05-after-score-delete-original-kept")

        app.terminate(); sleep(1)
        app.launch(); XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30)); settle(2)
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 8), "relaunch: original still present")
        XCTAssertFalse(app.buttons[baseScore].exists, "relaunch: deleted score stays gone")
        shot("ap20-p20e-06-relaunch-original-only")
    }

    // f）承接 e：真删原谱及其隐藏校对页 / 链接 / 进度；曲库与重启都不再有目标。
    func testAP20P20f_DeleteOriginalCleanupAndLibraryNoGhost() {
        continueAfterFailure = false
        launch()
        typeSearch("爱的罗曼史")
        XCTAssertTrue(app.buttons[baseOriginal].waitForExistence(timeout: 8), "original after score delete")
        XCTAssertFalse(app.buttons[baseScore].exists, "score already deleted by e")

        longPress(baseOriginal)
        app.buttons["删除"].firstMatch.tap(); settle(1)
        XCTAssertTrue(any("删除这份原谱？").waitForExistence(timeout: 5), "original delete confirm")
        let confirm = app.buttons["删除"].firstMatch
        XCTAssertTrue(confirm.exists, "original delete confirm action")
        confirm.tap()
        waitGone(app.buttons[baseOriginal], timeout: 25, "deleted original leaves library")
        XCTAssertTrue(any("没有找到「爱的罗曼史」").waitForExistence(timeout: 8), "search empty state after deleting both")
        shot("ap20-p20f-01-after-original-delete-empty-search")

        app.terminate(); sleep(1)
        app.launch(); XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30)); settle(2)
        typeSearch("爱的罗曼史")
        XCTAssertTrue(any("没有找到「爱的罗曼史」").waitForExistence(timeout: 8), "relaunch: no ghost result after delete")
        shot("ap20-p20f-02-relaunch-no-ghost")
    }
}
