import XCTest

/// AP20 · 统一测试 19 · A-P20 第三段（当前 release / 51 本真实原谱基线）。
/// 重验 R152 的整库 .gsbk：真实 UI 加书签 / 批注 → 导出取消 / 保存 → 清装 →
/// 恢复取消 / 坏文件 / 有效整库 / 部分坏项逐条报告 / 已有库合并保留。
final class AP20UnifiedAP20BackupTests: XCTestCase {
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
    private func waitGone(_ e: XCUIElement, timeout: TimeInterval = 20, _ what: String) {
        let exp = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: e)
        XCTAssertEqual(XCTWaiter.wait(for: [exp], timeout: timeout), .completed, "gone: \(what)")
    }
    private func launch(_ args: [String] = ["--skip-guide"]) {
        app.terminate(); sleep(1)
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = args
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
    private func openBook() {
        typeSearch("爱的罗曼史")
        let book = app.buttons["爱的罗曼史, 未知作曲家"]
        XCTAssertTrue(book.waitForExistence(timeout: 10), "51-book generated score card")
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
    private func tapRestore() {
        let restore = any("恢复备份")
        XCTAssertTrue(restore.waitForExistence(timeout: 10), "settings restore backup")
        restore.tap(); settle(2)
    }
    private func pickerPick(_ prefix: String) -> XCUIElement {
        var cell = app.cells.matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
        if !cell.waitForExistence(timeout: 6) {
            let myIpad = app.cells.matching(NSPredicate(format: "label == %@", "我的iPad")).firstMatch
            if myIpad.exists { myIpad.tap(); settle(1) }
        }
        XCTAssertTrue(cell.waitForExistence(timeout: 25), "file picker shows \(prefix)")
        cell.tap(); settle(1)
        return cell
    }

    /// 真实点击在第 5 / 11 页加书签并落一笔朱红粗批注；之后做整库备份。
    func testAP20P20g_SeedBookmarkAndAnnotationThroughUI() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "baseline reading position")
        shot("ap20-p20g-01-reader-before-seed")

        let add = app.buttons["给本页加书签"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 8), "reader top-bar bookmark control")
        add.tap(); settle(0.8)
        XCTAssertTrue(containing("已加入书签：第 5 页").waitForExistence(timeout: 5), "bookmark added receipt")
        shot("ap20-p20g-02-reader-bookmark-added")
        settle(2)

        let ink = app.buttons["批注"].firstMatch
        XCTAssertTrue(ink.waitForExistence(timeout: 8), "reader top-bar annotation control")
        ink.tap(); settle(1)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 5), "annotation bar")
        if !app.buttons["墨色 朱红"].isSelected { app.buttons["墨色 朱红"].tap(); settle(0.3) }
        if !app.buttons["笔粗 粗"].isSelected { app.buttons["笔粗 粗"].tap(); settle(0.3) }
        let a = app.coordinate(withNormalizedOffset: CGVector(dx: 0.32, dy: 0.31))
        let b = app.coordinate(withNormalizedOffset: CGVector(dx: 0.68, dy: 0.31))
        a.press(forDuration: 0.12, thenDragTo: b, withVelocity: .slow, thenHoldForDuration: 0.25)
        settle(1)
        XCTAssertTrue(app.buttons["清除本页"].isEnabled, "one drawn stroke makes clear enabled")
        shot("ap20-p20g-03-reader-one-red-bold-stroke")
        app.buttons["完成"].tap(); settle(1)
        XCTAssertTrue(any("工具").waitForExistence(timeout: 6), "annotation done returns to reader")
        shot("ap20-p20g-04-reader-seeded-before-backup")
    }

    /// 设置 → 导出备份：系统保存面板先取消，再保存到「我的 iPad」根；回执按 51 本整库。
    func testAP20P20h_ExportBackupCancelAndSave() {
        continueAfterFailure = false
        launch(["--skip-guide", "--settings"])
        XCTAssertTrue(any("设置").waitForExistence(timeout: 20), "settings screen")
        XCTAssertTrue(any("外观").waitForExistence(timeout: 8), "settings loaded")
        let export = any("导出备份")
        XCTAssertTrue(export.waitForExistence(timeout: 10), "导出备份")
        shot("ap20-p20h-01-settings-before-backup")

        export.tap()
        XCTAssertTrue(app.buttons["保存"].firstMatch.waitForExistence(timeout: 45), "system save panel")
        settle(1)
        let nameField = app.textFields.matching(identifier: "DOCPicker.filenameTextField").firstMatch
        XCTAssertTrue(nameField.exists, "system save filename field")
        let suggested = nameField.value as? String ?? ""
        print("AP20 suggested backup filename = \(suggested)")
        XCTAssertTrue(suggested.contains("guitar-score-backup") || suggested.contains("吉他谱务"), "backup suggested name: \(suggested)")
        shot("ap20-p20h-02-system-save-panel")
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 6), "system save cancel")
        cancel.tap()
        waitGone(app.buttons["保存"].firstMatch, "save panel dismissed after cancel")
        XCTAssertTrue(containing("备份已取消").waitForExistence(timeout: 10), "backup cancel receipt")
        shot("ap20-p20h-03-backup-cancel-receipt")
        settle(1)

        XCTAssertTrue(export.waitForExistence(timeout: 6), "settings export available again")
        export.tap()
        let save = app.buttons["保存"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 45), "second system save panel")
        settle(1)
        shot("ap20-p20h-04-system-save-panel-again")
        save.tap()
        let receipt = containing("备份已保存")
        XCTAssertTrue(receipt.waitForExistence(timeout: 300), "backup saved receipt within 300s")
        let label = receipt.label
        print("AP20 backup receipt = \(label)")
        // 导出回执沿用现有口径：只计数乐谱 / 原谱 / 伴奏 / 指法修改 / 校对保存稿。
        // 批注、书签、位置、设置进不进文件由宿主解码核对，不把它们硬塞进这条文案。
        for part in ["51 首乐谱", "51 份原谱", "1 段伴奏", "1 份指法修改", "219 页校对保存稿"] {
            XCTAssertTrue(label.contains(part), "backup receipt missing \(part): \(label)")
        }
        XCTAssertFalse(label.contains("未能"), "full export receipt has no failure count: \(label)")
        shot("ap20-p20h-05-backup-saved-receipt")
    }

    /// 宿主机先移走备份文件后单独取消，确认不产生新文件、不改库。
    func testAP20P20i_CancelBackupAloneLeavesNoFile() {
        continueAfterFailure = false
        launch(["--skip-guide", "--settings"])
        XCTAssertTrue(any("设置").waitForExistence(timeout: 20), "settings screen")
        let export = any("导出备份")
        XCTAssertTrue(export.waitForExistence(timeout: 10))
        export.tap()
        XCTAssertTrue(app.buttons["保存"].firstMatch.waitForExistence(timeout: 45), "system save panel")
        settle(1)
        shot("ap20-p20i-01-system-save-panel-cancel-alone")
        app.buttons["取消"].firstMatch.tap()
        waitGone(app.buttons["保存"].firstMatch, "save panel after cancel")
        XCTAssertTrue(containing("备份已取消").waitForExistence(timeout: 10), "cancel receipt")
        shot("ap20-p20i-02-cancel-alone-settings")
    }

    /// 清装空库：系统选择器取消、18 B 坏备份都不写库，返回曲库 / 普通重开仍空。
    func testAP20P20j_FreshRestoreCancelAndInvalidBackup() {
        continueAfterFailure = false
        launch(["--skip-guide", "--settings"])
        XCTAssertTrue(any("设置").waitForExistence(timeout: 20), "fresh settings")
        shot("ap20-p20j-01-fresh-settings-before-restore")

        tapRestore()
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 20), "restore system picker cancel")
        shot("ap20-p20j-02-restore-file-picker")
        cancel.tap()
        XCTAssertTrue(containing("未选择备份文件").waitForExistence(timeout: 10), "picker cancel receipt")
        shot("ap20-p20j-03-restore-cancelled")

        tapRestore()
        let badCell = pickerPick("ap20-invalid.gsbk")
        let invalid = containing("这个文件不是有效的备份。")
        XCTAssertTrue(invalid.waitForExistence(timeout: 25), "invalid backup plain message")
        shot("ap20-p20j-04-invalid-backup-rejected")
        XCTAssertTrue(app.buttons["导出备份"].isEnabled, "settings usable after invalid backup")
        print("AP20 invalid response = \(invalid.label)")
        waitGone(badCell, "bad file picker dismissed")

        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 5)); back.tap(); settle(2)
        XCTAssertTrue(containing("还没有指法谱").waitForExistence(timeout: 8), "invalid backup leaves fresh library empty")
        shot("ap20-p20j-05-invalid-backup-keeps-library-empty")

        launch()
        XCTAssertTrue(containing("还没有指法谱").waitForExistence(timeout: 10), "relaunch: bad backup wrote nothing")
    }

    /// 清装空库 → 恢复有效的 51 本整库备份 → 完整回执与曲库。随后宿主机逐字节核对。
    func testAP20P20k_RestoreValidBackupFreshInstall() {
        continueAfterFailure = false
        launch(["--skip-guide", "--settings"])
        XCTAssertTrue(any("设置").waitForExistence(timeout: 20), "fresh settings")
        tapRestore()
        _ = pickerPick("guitar-score-backup.gsbk")
        let receipt = containing("已恢复备份")
        XCTAssertTrue(receipt.waitForExistence(timeout: 300), "valid 51-book backup restore receipt within 300s")
        let label = receipt.label
        print("AP20 restore receipt = \(label)")
        for part in ["已恢复备份", "51 首乐谱", "51 份原谱", "1 份批注", "1 个书签", "15 项设置", "1 份指法修改", "1 段伴奏", "1 首的节拍器设置", "219 页校对保存稿"] {
            XCTAssertTrue(label.contains(part), "restore receipt missing \(part): \(label)")
        }
        XCTAssertFalse(label.contains("未能恢复"), "valid backup restores without failed items: \(label)")
        shot("ap20-p20k-01-valid-backup-restore-receipt")

        let back = app.buttons["返回"].firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 5)); back.tap(); settle(2)
        typeSearch("爱的罗曼史")
        let score = app.buttons["爱的罗曼史, 未知作曲家"]
        let original = app.buttons["爱的罗曼史, 3 页"]
        XCTAssertTrue(score.waitForExistence(timeout: 12), "restored score card")
        XCTAssertTrue(original.exists, "restored original card")
        shot("ap20-p20k-02-library-after-restore")
    }

    /// 恢复后打开看谱：第 5 / 11 页、第 5 页书签、朱红批注、GSF1 的已保存修改数。
    func testAP20P20l_RestoredReaderBookmarkInkAndFingering() {
        continueAfterFailure = false
        launch()
        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "GSP1 position restored")
        settle(2)
        shot("ap20-p20l-01-restored-reader-page5")

        let nav = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
        XCTAssertTrue(nav.waitForExistence(timeout: 8), "页码与书签入口")
        nav.tap(); settle(1)
        XCTAssertTrue(containing("移除第 5 页书签").waitForExistence(timeout: 6), "GSB1 page 5 bookmark restored")
        shot("ap20-p20l-02-restored-bookmark-panel")
        let close = app.buttons["关闭"].firstMatch
        XCTAssertTrue(close.exists); close.tap(); settle(1)
        ensureChrome()

        XCTAssertTrue(app.buttons["批注"].waitForExistence(timeout: 8), "批注 entry")
        app.buttons["批注"].tap(); settle(1)
        XCTAssertTrue(app.buttons["完成"].waitForExistence(timeout: 5), "annotation bar")
        XCTAssertTrue(app.buttons["清除本页"].isEnabled, "ANNOTATION one restored stroke is clearable")
        shot("ap20-p20l-03-restored-annotation-stroke")
        app.buttons["完成"].tap(); settle(1)
        ensureChrome()

        XCTAssertTrue(any("工具").waitForExistence(timeout: 8), "工具")
        any("工具").tap(); settle(1)
        let edit = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "指法编辑")).firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: 8), "tools has 指法编辑")
        edit.tap()
        let saved = containing("已保存 2 处修改")
        XCTAssertTrue(saved.waitForExistence(timeout: 60), "GSF1 restored, same saved count 2 as R152")
        shot("ap20-p20l-04-restored-fingering-saved-two")
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(1) }
    }

    /// 恢复后从原谱点识别应直接读回第 1 / 3 页保存稿的 14 处确认。
    func testAP20P20m_RestoredProofreadingPageIsReadBack() {
        continueAfterFailure = false
        launch()
        typeSearch("爱的罗曼史")
        let original = app.buttons["爱的罗曼史, 3 页"]
        XCTAssertTrue(original.waitForExistence(timeout: 12), "restored original card")
        original.tap(); settle(3)
        if !any("更多").waitForExistence(timeout: 5) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1)
        }
        XCTAssertTrue(any("更多").waitForExistence(timeout: 15), "original viewer chrome")
        XCTAssertTrue(containing("第 1 / 3 页").waitForExistence(timeout: 10), "ORIGPOSITION default page 1")
        shot("ap20-p20m-01-restored-original-page1")

        let recognize = app.buttons["识别"].firstMatch
        XCTAssertTrue(recognize.waitForExistence(timeout: 8), "original viewer 识别")
        recognize.tap()
        XCTAssertTrue(any("校对乐谱").waitForExistence(timeout: 40), "saved proof page opens directly")
        XCTAssertTrue(containing("14 处需要确认").waitForExistence(timeout: 20), "page 1 saved proof still 14 items")
        XCTAssertFalse(any("识别前检查").exists, "does not restart OMR")
        XCTAssertTrue(containing("打开曲谱").exists)
        shot("ap20-p20m-02-restored-proofreading-page1-cached")
    }

    /// 清装后选可解码但第 2 页校对稿损坏的备份：其余照常恢复，坏项逐条报。
    func testAP20P20n_PartialBackupReportsBadItem() {
        continueAfterFailure = false
        launch(["--skip-guide", "--settings"])
        XCTAssertTrue(any("设置").waitForExistence(timeout: 20), "fresh settings")
        tapRestore()
        _ = pickerPick("ap20-partial.gsbk")
        let receipt = containing("已恢复备份")
        XCTAssertTrue(receipt.waitForExistence(timeout: 300), "partial 51-book backup restores usable items")
        let label = receipt.label
        print("AP20 partial restore receipt = \(label)")
        XCTAssertTrue(label.contains("51 首乐谱") && label.contains("51 份原谱"), "usable items restored: \(label)")
        XCTAssertTrue(label.contains("有 1 项内容未能恢复"), "partial failure count: \(label)")
        XCTAssertTrue(label.contains("218 页校对保存稿"), "other 218 proof pages restored: \(label)")
        XCTAssertTrue(containing("第 2 页的校对保存稿未能恢复").exists, "bad item names page 2")
        XCTAssertTrue(label.contains("原谱「爱的罗曼史.pdf」"), "bad item names original")
        XCTAssertTrue(label.contains("格式损坏或写入失败"), "bad item names plain reason")
        shot("ap20-p20n-01-partial-restore-receipt")
    }

    /// 已有库多出来的第 6 页书签，不被带旧第 5 页书签的整库备份删掉。
    func testAP20P20o_MergeRestoreKeepsLocalExtraBookmark() {
        continueAfterFailure = false
        launch(["--skip-guide", "--settings"])
        XCTAssertTrue(any("设置").waitForExistence(timeout: 20))
        tapRestore(); _ = pickerPick("guitar-score-backup.gsbk")
        XCTAssertTrue(containing("已恢复备份").waitForExistence(timeout: 300), "first valid restore")
        app.buttons["返回"].firstMatch.tap(); settle(2)
        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页")
        let right = app.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5))
        right.tap(); settle(1.5)
        if pageText() != "第 6 / 11 页" { right.tap(); settle(1.5) }
        XCTAssertEqual(pageText(), "第 6 / 11 页", "can turn to page 6")
        let add = app.buttons["给本页加书签"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 8), "add bookmark page 6")
        add.tap(); settle(0.5)
        XCTAssertTrue(containing("已加入书签：第 6 页").waitForExistence(timeout: 5), "local extra page 6 bookmark")
        shot("ap20-p20o-01-local-extra-bookmark-page6-before-merge")

        launch(["--skip-guide", "--settings"])
        tapRestore(); _ = pickerPick("guitar-score-backup.gsbk")
        XCTAssertTrue(containing("已恢复备份").waitForExistence(timeout: 300), "second valid restore")
        app.buttons["返回"].firstMatch.tap(); settle(2)
        openBook(); ensureChrome()
        XCTAssertEqual(pageText(), "第 5 / 11 页", "backup GSP1 page 5 restored")
        let nav = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "页码与书签")).firstMatch
        XCTAssertTrue(nav.waitForExistence(timeout: 8)); nav.tap(); settle(1)
        XCTAssertTrue(containing("移除第 5 页书签").waitForExistence(timeout: 5), "backed-up page 5 bookmark")
        XCTAssertTrue(containing("移除第 6 页书签").waitForExistence(timeout: 5), "local page 6 bookmark kept")
        shot("ap20-p20o-02-merge-restore-keeps-extra-local-bookmark")
    }
}
