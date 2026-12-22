import XCTest

/// 第一次统一审计 · A-P06 原谱整理（调序 / 转正 / 移除 / 补页）。
/// 只走 M5 封存最终包；不改产品源码。三页 PDF 先放入 Documents/AP06-fixtures，
/// 由系统 Files 选择器真实导入；补页时真实点系统相册的 R161-C 侧躺夹具。
final class R222AP06AuditTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.guitarscore.app")
    private let title = "ap06-three-pages"

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }
    private func any(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }
    private func containing(_ fragment: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func labels(_ fragment: String) -> [String] {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(40).map { $0.label }
    }
    private func buttons(_ fragment: String) -> [String] {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment))
            .allElementsBoundByIndex.prefix(40).map { $0.label }
    }
    private func button(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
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
        XCTAssertTrue(placeholder.waitForExistence(timeout: 6), "search placeholder before typing")
        placeholder.tap(); settle(0.5)
        app.typeText(text); settle(1)
        if app.buttons["完成"].exists { app.buttons["完成"].tap(); settle(0.8) }
    }
    private func showChrome() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
    }
    /// If viewer chrome is already open, leave it open; only tap center when it is hidden.
    private func ensureViewerChrome(_ timeout: Double = 15) {
        if app.buttons["更多"].waitForExistence(timeout: 1.2) { return }
        showChrome()
        if !app.buttons["更多"].waitForExistence(timeout: timeout) {
            showChrome()
        }
        XCTAssertTrue(app.buttons["更多"].waitForExistence(timeout: 8),
                      "viewer 更多 after ensure; labels=\(labels("第").prefix(12)) buttons=\(buttons("返回").prefix(8))")
    }
    private func pageText() -> String {
        let m = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label MATCHES %@", "第 [0-9]+ / [0-9]+ 页")).firstMatch
        return m.exists ? m.label : "(no-page)"
    }
    private func waitPage(_ expected: String, _ timeout: Double = 30) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if pageText() == expected { return true }
            if !app.buttons["更多"].exists && app.buttons["返回"].exists == false && containing("原谱页面").exists {
                showChrome()
            }
            Thread.sleep(forTimeInterval: 0.4)
        }
        return false
    }
    private func expectPage(_ expected: String, _ timeout: Double = 30) {
        XCTAssertTrue(waitPage(expected, timeout), "expected \(expected), got \(pageText()); labels=\(labels("第").prefix(14))")
    }
    private func waitForPicker() {
        let cancel = app.buttons["取消"].firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 12), "system file picker cancel")
        let deadline = Date().addingTimeInterval(10)
        while Date() < deadline && app.cells.count == 0 { Thread.sleep(forTimeInterval: 0.25) }
        XCTAssertGreaterThan(app.cells.count, 0, "system file picker rows")
    }
    private func selectFixture(_ fragment: String) {
        let target = app.cells.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
        if !target.waitForExistence(timeout: 2.5) {
            let myIPad = app.staticTexts["我的iPad"].firstMatch
            if myIPad.waitForExistence(timeout: 3) { myIPad.tap(); settle(1) }
        }
        if !target.waitForExistence(timeout: 2) {
            let folder = app.cells.matching(NSPredicate(format: "identifier BEGINSWITH %@", "吉他谱务,")).firstMatch
            if folder.waitForExistence(timeout: 5) { folder.tap(); settle(2) }
        }
        if !target.waitForExistence(timeout: 2) {
            let sub = app.cells.matching(NSPredicate(format: "label CONTAINS %@", "AP06-fixtures")).firstMatch
            if sub.waitForExistence(timeout: 4) { sub.tap(); settle(2) }
        }
        XCTAssertTrue(target.waitForExistence(timeout: 6),
                      "fixture \(fragment); cells=\(app.cells.allElementsBoundByIndex.prefix(24).map { $0.label })")
        print("R222 AP06 pick \(target.label)")
        target.tap()
    }
    private func importOriginalFixture(_ fragment: String, pageText: String) {
        XCTAssertTrue(any("添加").waitForExistence(timeout: 8), "library add before import")
        any("添加").tap(); settle(1)
        let entry = containing("导入原谱")
        XCTAssertTrue(entry.waitForExistence(timeout: 6), "import original entry")
        entry.tap(); settle(2)
        waitForPicker()
        selectFixture(fragment)
        settle(2)
        typeSearch(fragment)
        let imported = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
        XCTAssertTrue(imported.waitForExistence(timeout: 20),
                      "imported card \(fragment); labels=\(labels(fragment).prefix(8))")
        XCTAssertTrue(imported.label.contains(pageText), "imported card \(imported.label) includes \(pageText)")
        XCTAssertFalse(containing("导入原乐谱失败").exists, "no import failure banner")
        print("R222 AP06 imported \(imported.label)")
    }
    private func card(_ fragment: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fragment)).firstMatch
    }
    private func openExistingOriginal(_ where_: String) {
        clearSearchIfAny()
        typeSearch(title)
        let c = card(title)
        XCTAssertTrue(c.waitForExistence(timeout: 8), "card before open \(where_)")
        c.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "original viewer \(where_)")
        settle(2.5)
    }
    private func openOrganizer() {
        ensureViewerChrome()
        app.buttons["更多"].tap(); settle(1.2)
        let item = button("整理页面")
        XCTAssertTrue(item.waitForExistence(timeout: 6), "organizer menu item; buttons=\(buttons("整理").prefix(8))")
        item.tap(); settle(2.5)
        XCTAssertTrue(containing("整理原谱页面").waitForExistence(timeout: 12), "organizer heading")
        XCTAssertTrue(button("保存整理后的原谱").waitForExistence(timeout: 8), "organizer save")
        settle(1)
    }
    private func expectOrganizerClean(_ expectedSummary: String, _ where_: String) {
        XCTAssertFalse(button("保存整理后的原谱").isEnabled, "untouched save disabled \(where_)")
        XCTAssertFalse(button("撤销刚才的移除").isEnabled, "untouched undo disabled \(where_)")
        XCTAssertTrue(containing(expectedSummary).waitForExistence(timeout: 6),
                      "fresh summary \(expectedSummary) \(where_); labels=\(labels("将按").prefix(8))")
        XCTAssertFalse(containing("已右转 90°").exists, "no stale right rotation \(where_)")
        XCTAssertFalse(containing("已左转 90°").exists, "no stale left rotation \(where_)")
    }
    private func expectButton(_ label: String, _ timeout: Double = 6, _ message: String = "") {
        XCTAssertTrue(app.buttons[label].waitForExistence(timeout: timeout),
                      "\(message) button=\(label); buttons=\(buttons(label).prefix(8))")
    }

    /// 新设备空库导入 3 页夹具；查看器旧第 3 页加书签并 125%；整理页调序/转正/移除后取消，
    /// 再次整理后杀进程：两次草稿都丢弃，原谱仍 3 页且原书签与 125% 保留。
    func testAP06CancelReopenKillDiscardDraft() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        shot("ap06-01-library-empty")
        importOriginalFixture(title, pageText: "3 页")
        shot("ap06-02-imported-three-page-card")

        card(title).tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "original viewer opens")
        settle(2.5)
        ensureViewerChrome()
        expectPage("第 1 / 3 页")
        app.buttons["下一页 ›"].tap(); settle(1.6)
        app.buttons["下一页 ›"].tap(); settle(2)
        expectPage("第 3 / 3 页")
        app.buttons["给本页加书签"].tap()
        XCTAssertTrue(containing("已加入书签：第 3 页").waitForExistence(timeout: 3),
                      "page3 bookmark notice; labels=\(labels("书签").prefix(8))")
        expectButton("取消本页书签", 5, "page3 bookmark active")
        settle(3.4)
        app.buttons["＋"].tap(); settle(1.5)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "page3 zoom 125")
        shot("ap06-03-viewer-seeded-page3-bookmarked-zoom125")

        openOrganizer()
        expectOrganizerClean("将按以上 3 页顺序更新原谱", "first open")
        XCTAssertFalse(button("第 1 页，前移").isEnabled, "first page cannot move earlier")
        XCTAssertFalse(button("第 3 页，后移").isEnabled, "last page cannot move later")
        XCTAssertTrue(button("第 1 页，向左转").isEnabled && button("第 1 页，向右转").isEnabled, "rotate controls enabled")
        XCTAssertTrue(button("第 1 页，移除").isEnabled, "remove control enabled with three pages")
        XCTAssertTrue(containing("第 1 页预览").exists && containing("第 2 页预览").exists && containing("第 3 页预览").exists,
                      "three preview images; labels=\(labels("预览").prefix(8))")
        shot("ap06-04-organizer-initial-three-clean")

        // Dirty draft: [old3, old1, old2], rotate new page2 (old1), try removing new page1.
        button("第 3 页，前移").tap(); settle(1.1)
        button("第 2 页，前移").tap(); settle(1.1)
        button("第 2 页，向右转").tap(); settle(1.1)
        XCTAssertTrue(containing("已右转 90°").waitForExistence(timeout: 5), "draft rotation label")
        button("第 1 页，移除").tap(); settle(1.1)
        XCTAssertTrue(containing("将按以上 2 页顺序更新原谱").waitForExistence(timeout: 5), "draft is two pages")
        XCTAssertTrue(button("撤销刚才的移除").isEnabled, "undo remove enabled")
        XCTAssertTrue(button("保存整理后的原谱").isEnabled, "dirty save enabled")
        shot("ap06-05-organizer-dirty-reordered-rotated-removed")

        button("取消整理页面").tap(); settle(2.2)
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 10), "cancel returns viewer")
        ensureViewerChrome()
        expectPage("第 3 / 3 页", 15)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "cancel keeps viewer zoom")
        expectButton("取消本页书签", 5, "cancel keeps page3 bookmark")
        shot("ap06-06-after-organizer-cancel-original-still-three")

        openOrganizer()
        expectOrganizerClean("将按以上 3 页顺序更新原谱", "after cancel")
        XCTAssertFalse(button("第 1 页，前移").isEnabled, "after cancel first page reset")
        shot("ap06-07-organizer-fresh-after-cancel")

        // Dirty again, then kill; no save was ever requested.
        button("第 3 页，前移").tap(); settle(1.1)
        shot("ap06-08-organizer-dirty-before-kill")
        mark("R222 AP06 CANCEL BEFORE KILL")
        app.terminate(); settle(1)

        launch()
        openExistingOriginal("after kill")
        ensureViewerChrome()
        expectPage("第 3 / 3 页", 20)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "kill keeps viewer zoom 125")
        expectButton("取消本页书签", 5, "kill keeps page3 bookmark")
        shot("ap06-09-after-kill-original-viewer-still-three")
        openOrganizer()
        expectOrganizerClean("将按以上 3 页顺序更新原谱", "after kill")
        XCTAssertFalse(button("第 1 页，前移").isEnabled, "after kill first page reset")
        shot("ap06-10-organizer-fresh-after-kill")
        button("取消整理页面").tap(); settle(1.5)
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 8), "cancel after kill returns viewer")
        mark("R222 AP06 CANCEL KILL DONE")
    }

    /// 旧第 3 页有书签且 125%；(1) C 前移两次成第 1 页、C 右转、A 左转、B 移除→撤销→再移除，
    /// 保存 2 页；新原谱第 1/2 页继承书签与 125%；去第 2 页后杀进程重开在第 2 页，回第 1 页仍在。
    func testAP06ReorderRotateRemoveSaveAndMigrateReaderState() {
        continueAfterFailure = false
        launch()
        openExistingOriginal("reorder baseline")
        ensureViewerChrome()
        expectPage("第 3 / 3 页", 20)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "seeded zoom 125")
        expectButton("取消本页书签", 5, "seeded page3 bookmark")
        shot("ap06-11-reorder-baseline-page3-bookmarked-zoom125")

        openOrganizer()
        expectOrganizerClean("将按以上 3 页顺序更新原谱", "reorder baseline")
        // Old [A,B,C] -> [C,A,B].
        button("第 3 页，前移").tap(); settle(1.1)
        button("第 2 页，前移").tap(); settle(1.2)
        XCTAssertTrue(containing("将按以上 3 页顺序更新原谱").waitForExistence(timeout: 5), "still 3 pages after reorder")
        // New page1=old C, new page2=old A, new page3=old B.
        button("第 1 页，向右转").tap(); settle(1.1)
        XCTAssertTrue(containing("已右转 90°").waitForExistence(timeout: 5), "page1 right 90")
        button("第 2 页，向左转").tap(); settle(1.1)
        XCTAssertTrue(containing("已左转 90°").waitForExistence(timeout: 5), "page2 left 90")
        button("第 3 页，移除").tap(); settle(1.2)
        XCTAssertTrue(containing("将按以上 2 页顺序更新原谱").waitForExistence(timeout: 5), "remove old B -> 2 pages")
        XCTAssertTrue(button("撤销刚才的移除").isEnabled, "undo remove available")
        shot("ap06-12-organizer-two-pages-before-undo")
        button("撤销刚才的移除").tap(); settle(1.1)
        XCTAssertTrue(containing("将按以上 3 页顺序更新原谱").waitForExistence(timeout: 5), "undo returns old B as page3")
        XCTAssertFalse(button("撤销刚才的移除").isEnabled, "undo consumed")
        shot("ap06-13-organizer-three-pages-after-undo")
        button("第 3 页，移除").tap(); settle(1.2)
        XCTAssertTrue(containing("将按以上 2 页顺序更新原谱").waitForExistence(timeout: 5), "final organizer two pages")
        shot("ap06-14-organizer-final-c-rotated-a-rotated-remove-b")

        let save = button("保存整理后的原谱")
        XCTAssertTrue(save.isEnabled, "save enabled before final save")
        save.tap()
        let notice = containing("页面已更新：现在共 2 页")
        XCTAssertTrue(notice.waitForExistence(timeout: 120),
                      "first save notice; labels=\(labels("页面已更新").prefix(8))")
        let noticeText = notice.label
        mark("R222 AP06 SAVE1 NOTICE=\(noticeText)")
        XCTAssertFalse(noticeText.contains("未能迁移") || noticeText.contains("未能等待"), "no migration failure wording: \(noticeText)")
        shot("ap06-15-save1-receipt-two-pages")

        ensureViewerChrome(60)
        expectPage("第 1 / 2 页", 20)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 6), "zoom 125 migrated with new original id")
        expectButton("取消本页书签", 6, "old page3 bookmark follows C to new page1")
        shot("ap06-16-save1-opened-new-page1-c-bookmark-zoom125")
        app.buttons["下一页 ›"].tap(); settle(2)
        expectPage("第 2 / 2 页", 15)
        expectButton("给本页加书签", 5, "new page2 A has no inherited bookmark")
        shot("ap06-17-save1-page2-a-left-rotated")
        // Leave the viewer at page2, then hard-kill and relaunch to verify persisted page count and page state.
        mark("R222 AP06 SAVE1 BEFORE KILL")
        app.terminate(); settle(1)

        launch()
        openExistingOriginal("after save1 kill")
        ensureViewerChrome()
        expectPage("第 2 / 2 页", 20)
        expectButton("给本页加书签", 5, "relaunch page2 still unbookmarked")
        shot("ap06-18-after-save1-kill-relaunch-page2")
        app.buttons["‹ 上一页"].tap(); settle(2)
        expectPage("第 1 / 2 页", 15)
        expectButton("取消本页书签", 5, "page1 bookmark persists after kill")
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "zoom persists after kill")
        shot("ap06-19-after-save1-kill-back-to-page1-bookmark-zoom")
        mark("R222 AP06 SAVE1 DONE")
    }

    /// 接上段两页：整理页从真实系统相册补 R161-C 侧躺页→第3页右转→前移成第2页→保存3页；
    /// 回执不虚报校对稿/整本已迁移（本段没有识别稿或整本）；查看 1/3、2/3、3/3；杀进程重开仍 3 页。
    func testAP06AddPhotoRotateMoveSaveAndRelaunch() {
        continueAfterFailure = false
        launch()
        openExistingOriginal("add-page baseline")
        ensureViewerChrome()
        expectPage("第 1 / 2 页", 20)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "two-page original still zoom 125")
        expectButton("取消本页书签", 5, "two-page original page1 still bookmarked")
        shot("ap06-20-add-baseline-two-pages-page1-bookmark-zoom")

        openOrganizer()
        expectOrganizerClean("将按以上 2 页顺序更新原谱", "add baseline")
        let addCandidates = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "从相册补页")).allElementsBoundByIndex
        XCTAssertFalse(addCandidates.isEmpty, "add-from-photos control exists")
        print("R222 AP06 ADD_CANDIDATES=\(addCandidates.prefix(8).map { "\($0.label) h=\($0.frame.height)" })")
        let add = addCandidates.first(where: { $0.frame.height < 100 })!
        add.tap(); settle(3)
        let done = app.buttons["完成"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 15), "system photo picker while adding page; buttons=\(buttons("完成").prefix(6))")
        shot("ap06-21-add-system-photo-picker")
        // iOS 26.5's picker also shows Apple's sample photos. R161-C is the newest and first grid
        // cell (top-left, shown sideways), verified in the picker screenshot before selection.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.472)).tap(); settle(1)
        XCTAssertTrue(done.isEnabled, "one photo selected for add page")
        shot("ap06-22-add-photo-selected")
        done.tap(); settle(2.5)
        XCTAssertTrue(containing("将按以上 3 页顺序更新原谱").waitForExistence(timeout: 60),
                      "new photo appended as page3; labels=\(labels("将按").prefix(8))")
        shot("ap06-23-organizer-photo-appended-page3")
        let rotate3 = button("第 3 页，向右转")
        XCTAssertTrue(rotate3.waitForExistence(timeout: 6), "rotate new page3")
        rotate3.tap(); settle(1.2)
        XCTAssertTrue(containing("已右转 90°").waitForExistence(timeout: 5), "new page right-rotation label")
        shot("ap06-24-organizer-new-page3-rotated-right")
        button("第 3 页，前移").tap(); settle(1.3)
        XCTAssertTrue(containing("将按以上 3 页顺序更新原谱").waitForExistence(timeout: 5), "moved new photo to page2")
        shot("ap06-25-organizer-new-photo-now-page2-before-save")

        let save = button("保存整理后的原谱")
        XCTAssertTrue(save.isEnabled, "save enabled with newly added page")
        save.tap()
        let notice = containing("页面已更新：现在共 3 页")
        XCTAssertTrue(notice.waitForExistence(timeout: 150),
                      "second save notice; labels=\(labels("页面已更新").prefix(8))")
        let noticeText = notice.label
        mark("R222 AP06 SAVE2 NOTICE=\(noticeText)")
        XCTAssertFalse(noticeText.contains("未能迁移") || noticeText.contains("未能等待"), "no false failure wording: \(noticeText)")
        XCTAssertFalse(noticeText.contains("已保存的校对稿和整本指法谱已随页面更新"), "must not invent proof/book migration: \(noticeText)")
        shot("ap06-26-save2-receipt-three-pages-with-new-photo")

        ensureViewerChrome(60)
        expectPage("第 1 / 3 页", 20)
        expectButton("取消本页书签", 6, "page1 bookmark survives add/move")
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "zoom survives add/move")
        shot("ap06-27-save2-viewer-page1-of3")
        app.buttons["下一页 ›"].tap(); settle(2)
        expectPage("第 2 / 3 页", 15)
        expectButton("给本页加书签", 5, "new page2 photo is not bookmarked")
        shot("ap06-28-save2-viewer-page2-new-photo-upright")
        app.buttons["下一页 ›"].tap(); settle(2)
        expectPage("第 3 / 3 页", 15)
        shot("ap06-29-save2-viewer-page3-of3")

        mark("R222 AP06 SAVE2 BEFORE KILL")
        app.terminate(); settle(1)
        launch()
        openExistingOriginal("after save2 kill")
        ensureViewerChrome()
        expectPage("第 3 / 3 页", 20)
        shot("ap06-30-after-save2-kill-relaunch-page3")
        app.buttons["‹ 上一页"].tap(); settle(1.7)
        app.buttons["‹ 上一页"].tap(); settle(1.8)
        expectPage("第 1 / 3 页", 15)
        expectButton("取消本页书签", 5, "page1 bookmark persists across add/move + kill")
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "zoom persists across add/move + kill")
        shot("ap06-31-after-save2-kill-back-page1-bookmark-zoom")
        mark("R222 AP06 SAVE2 DONE")
    }

    /// Save-error branch when the host has made Originals read-only: plain-language error,
    /// stay in organizer, draft preserved and Save enabled; Cancel returns to unchanged original.
    func testAP06SaveFailureKeepsDraftAndOriginalUnchanged() {
        continueAfterFailure = false
        launch()
        openExistingOriginal("readonly-save baseline")
        ensureViewerChrome()
        expectPage("第 1 / 3 页", 20)
        shot("ap06-32-readonly-baseline-three-pages")
        openOrganizer()
        expectOrganizerClean("将按以上 3 页顺序更新原谱", "readonly-save baseline")
        button("第 3 页，前移").tap(); settle(1.2)
        XCTAssertTrue(button("保存整理后的原谱").isEnabled, "dirty save enabled before forced write failure")
        shot("ap06-33-readonly-dirty-before-save")
        button("保存整理后的原谱").tap()
        let error = containing("原文件没有改动")
        XCTAssertTrue(error.waitForExistence(timeout: 45),
                      "save failure plain error; labels=\(labels("原文件").prefix(10)) labelsSave=\(labels("保存").prefix(10))")
        mark("R222 AP06 READONLY ERROR=\(error.label)")
        shot("ap06-34-readonly-save-failed-plain-error")
        XCTAssertTrue(containing("整理原谱页面").exists, "stays in organizer after failed save")
        XCTAssertTrue(button("保存整理后的原谱").isEnabled, "draft kept and save can be retried")
        XCTAssertTrue(containing("将按以上 3 页顺序更新原谱").exists, "draft still has three pages")
        shot("ap06-35-readonly-save-failed-draft-retained")
        button("取消整理页面").tap(); settle(2.2)
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 8), "cancel after failed save returns viewer")
        ensureViewerChrome()
        expectPage("第 1 / 3 页", 15)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "failed save leaves original/page prefs intact")
        expectButton("取消本页书签", 5, "failed save leaves page1 bookmark intact")
        shot("ap06-36-after-readonly-failed-save-cancel-original-intact")
        mark("R222 AP06 READONLY DONE")
    }

    private func unresolvedCount() -> Int {
        let el = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "^[0-9]+ 处需要确认$")).firstMatch
        if !el.exists { return 0 }
        return Int(el.label.components(separatedBy: " ").first ?? "") ?? -1
    }
    private func acknowledgeAll() -> Int {
        var taps = 0
        let initial = unresolvedCount()
        for _ in 0..<160 {
            if unresolvedCount() == 0 { break }
            let ack = app.buttons["确认保留"].firstMatch
            if ack.exists && ack.isEnabled { ack.tap(); taps += 1; settle(0.3) }
            let next = app.buttons["下一处"].firstMatch
            if next.exists && next.isEnabled { next.tap(); settle(0.3) }
        }
        let remaining = unresolvedCount()
        print("R222 AP06 ACK initial=\(initial) taps=\(taps) remaining=\(remaining)")
        XCTAssertEqual(remaining, 0, "all initial issues acknowledged before saving")
        return taps
    }
    private func openTitleCard(_ t: String, pageCount: String, where_: String) {
        clearSearchIfAny()
        typeSearch(t)
        let c = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", t, pageCount)).firstMatch
        XCTAssertTrue(c.waitForExistence(timeout: 10), "card \(t) \(pageCount) \(where_); labels=\(labels(t).prefix(10))")
        print("R222 AP06 OPEN CARD \(c.label)")
        c.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "original viewer \(where_)")
        settle(2.5)
    }
    private func ensureReaderChrome() {
        if !any("工具").waitForExistence(timeout: 10) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); settle(1.2)
        }
        XCTAssertTrue(any("工具").waitForExistence(timeout: 15),
                      "reader chrome; labels=\(labels("返回").prefix(8))")
    }

    /// Setup for proof/book migration: import the M5/E-01 real 2380x3368 printed page as a fresh
    /// original, run the replacement local detector through the real UI, save the proof page and
    /// produce its linked whole-book score. No host data seeding for proofreading.
    func testAP06PrepareRecognizedProofAndWholeBook() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        importOriginalFixture("ap06-proof-pdf", pageText: "1 页")
        shot("ap06-37-proof-original-imported-card")
        let c = card("ap06-proof-pdf")
        c.tap()
        XCTAssertTrue(containing("原谱页面").waitForExistence(timeout: 25), "proof original viewer opens")
        settle(2.5)
        ensureViewerChrome()
        expectPage("第 1 / 1 页", 15)
        shot("ap06-38-proof-original-before-recognition")
        app.buttons["识别"].tap()
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40),
                      "proof preflight; labels=\(labels("识别").prefix(12))")
        let summary = labels("这张").joined(separator: " | ") + " || " + labels("没有找到").joined(separator: " | ")
        print("R222 AP06 PROOF QG=\(summary)")
        XCTAssertTrue(summary.contains("这张谱面看起来很清楚") || summary.contains("这张照片可能不够清楚"),
                      "plain preflight verdict")
        shot("ap06-39-proof-preflight")
        app.buttons["开始识别"].tap()
        let deadline = Date().addingTimeInterval(45)
        var progress = ""
        while Date() < deadline {
            if containing("本地检测器").exists {
                progress = labels("本地检测器").joined(separator: " || ")
                if !progress.isEmpty { break }
            }
            if any("识别失败").exists { break }
            Thread.sleep(forTimeInterval: 0.08)
        }
        XCTAssertTrue(progress.contains("新识别"), "new local detector progress: \(progress)")
        XCTAssertTrue(any("正在识别").exists, "running heading while detector progresses")
        shot("ap06-40-proof-new-local-detector-progress")
        let readyDeadline = Date().addingTimeInterval(300)
        while Date() < readyDeadline && !any("校对乐谱").exists && !any("识别失败").exists {
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertTrue(any("校对乐谱").exists, "proofreading ready; labels=\(labels("识别").prefix(18))")
        XCTAssertFalse(any("识别失败").exists, "recognition did not fail")
        settle(2)
        shot("ap06-41-proof-proofreading-ready")
        let initialIssues = unresolvedCount()
        print("R222 AP06 PROOF initial issues=\(initialIssues)")
        _ = acknowledgeAll()
        let save = app.buttons["保存到乐谱"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 8), "proof save button")
        XCTAssertTrue(save.isEnabled, "proof save enabled after acknowledgements")
        shot("ap06-42-proof-all-issues-acknowledged")
        save.tap()
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 90), "saved proof offers open linked whole book")
        XCTAssertFalse(any("尚未保存").exists, "saved proof is clean")
        shot("ap06-43-proof-saved-open-score")
        print("R222 AP06 PROOF SAVED")
        app.buttons["返回乐谱"].tap()
        XCTAssertTrue(any("添加").waitForExistence(timeout: 12), "library after proof save")
        settle(1)
        let original = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "ap06-proof-pdf", "1 页")).firstMatch
        XCTAssertTrue(original.waitForExistence(timeout: 12), "original card remains 1 page")
        let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "ap06-proof-pdf", " 页")).firstMatch
        XCTAssertTrue(generated.waitForExistence(timeout: 10), "linked generated score card exists; labels=\(labels("ap06-proof-pdf").prefix(10))")
        shot("ap06-44-proof-library-original-and-linked-score")
        print("R222 AP06 PROOF SETUP DONE original=\(original.label) generated=\(generated.label)")
    }

    /// Preserve a proof page + linked whole book while adding an unrecognized real photo page:
    /// move new photo ahead of old proof page, rotate none; save must say one proof retained and
    /// reader state waits for whole book regeneration instead of pretending it already moved.
    func testAP06UnrecognizedAddedPageDefersProofAndBookMigration() {
        continueAfterFailure = false
        launch()
        openTitleCard("ap06-proof-pdf", pageCount: "1 页", where_: "proof baseline")
        ensureViewerChrome()
        expectPage("第 1 / 1 页", 20)
        app.buttons["给本页加书签"].tap()
        XCTAssertTrue(containing("已加入书签：第 1 页").waitForExistence(timeout: 3), "proof original bookmark notice")
        expectButton("取消本页书签", 5, "proof original bookmark active")
        settle(3.2)
        app.buttons["＋"].tap(); settle(1.5)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "proof original zoom 125")
        shot("ap06-45-proof-deferred-baseline-bookmark-zoom125")

        openOrganizer()
        expectOrganizerClean("将按以上 1 页顺序更新原谱", "proof deferred baseline")
        let addCandidates = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "从相册补页")).allElementsBoundByIndex
        print("R222 AP06 DEFER ADD_CANDIDATES=\(addCandidates.prefix(8).map { "\($0.label) h=\($0.frame.height)" })")
        let add = addCandidates.first(where: { $0.frame.height < 100 })!
        add.tap(); settle(3)
        let done = app.buttons["完成"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 15), "photo picker for live proof page")
        shot("ap06-46-defer-photo-picker")
        // Photos keeps its own capture-date order: R161-C is cell 1 and the newly added real
        // STUDY 2 page (same bytes as ap06-proof-pdf.pdf's page) is cell 2, confirmed in the picker.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.54, dy: 0.472)).tap(); settle(1)
        XCTAssertTrue(done.isEnabled, "one real proof photo selected")
        shot("ap06-47-defer-real-photo-selected")
        done.tap(); settle(2.5)
        XCTAssertTrue(containing("将按以上 2 页顺序更新原谱").waitForExistence(timeout: 60),
                      "new real photo appended as page2; labels=\(labels("将按").prefix(8))")
        shot("ap06-48-defer-photo-appended-page2")
        button("第 2 页，前移").tap(); settle(1.3)
        XCTAssertTrue(containing("将按以上 2 页顺序更新原谱").waitForExistence(timeout: 5), "new photo now page1, proof old page now page2")
        shot("ap06-49-defer-photo-first-proof-second-before-save")
        let save = button("保存整理后的原谱")
        XCTAssertTrue(save.isEnabled, "save enabled for proof+new unrecognized page")
        save.tap()
        let notice = containing("页面已更新：现在共 2 页")
        XCTAssertTrue(notice.waitForExistence(timeout: 150),
                      "deferred save notice; labels=\(labels("页面已更新").prefix(8))")
        let text = notice.label
        mark("R222 AP06 DEFER NOTICE=\(text)")
        XCTAssertTrue(text.contains("已保留 1 页校对稿"), "one old proof page retained: \(text)")
        XCTAssertTrue(text.contains("将在整本指法谱生成后随页序同步"), "deferral explicitly says whole-book reader state waits: \(text)")
        XCTAssertFalse(text.contains("已保存的校对稿和整本指法谱已随页面更新"), "must not claim whole book already rebuilt: \(text)")
        shot("ap06-50-defer-save-receipt-retained-proof-waits-for-book")

        ensureViewerChrome(60)
        expectPage("第 2 / 2 页", 20)
        XCTAssertTrue(app.staticTexts["125%"].waitForExistence(timeout: 5), "old proof's zoom follows old content to page2")
        expectButton("取消本页书签", 6, "old proof page bookmark follows old content to new page2")
        shot("ap06-51-defer-viewer-page2-old-proof-bookmark-zoom125")
        app.buttons["‹ 上一页"].tap(); settle(2)
        expectPage("第 1 / 2 页", 15)
        expectButton("给本页加书签", 5, "new photo page1 carries no old bookmark")
        shot("ap06-52-defer-viewer-page1-new-photo-not-bookmarked")
        mark("R222 AP06 DEFER DONE")
    }

    /// Finish the deferred path: the new real photo page goes through the same replacement
    /// local detector; when every page has a saved proof, the whole book is rebuilt and
    /// the previously deferred reader state is migrated. Host verifies the files afterward.
    func testAP06RecognizeAddedPhotoPageFinishesBookMigration() {
        continueAfterFailure = false
        launch()
        openTitleCard("ap06-proof-pdf", pageCount: "2 页", where_: "rebuild baseline")
        ensureViewerChrome()
        expectPage("第 1 / 2 页", 20)
        XCTAssertTrue(app.buttons["给本页加书签"].exists, "new unrecognized page1 starts without old bookmark")
        shot("ap06-53-rebuild-baseline-new-page1-unrecognized")
        app.buttons["识别"].tap()
        XCTAssertTrue(any("识别前检查").waitForExistence(timeout: 40),
                      "new page quality gate; labels=\(labels("识别").prefix(12))")
        shot("ap06-54-rebuild-new-photo-preflight")
        app.buttons["开始识别"].tap()
        let deadline = Date().addingTimeInterval(45)
        var progress = ""
        while Date() < deadline {
            if containing("本地检测器").exists {
                progress = labels("本地检测器").joined(separator: " || ")
                if !progress.isEmpty { break }
            }
            if any("识别失败").exists { break }
            Thread.sleep(forTimeInterval: 0.08)
        }
        XCTAssertTrue(progress.contains("新识别"), "second page also uses new detector: \(progress)")
        shot("ap06-55-rebuild-second-page-new-detector")
        let readyDeadline = Date().addingTimeInterval(300)
        while Date() < readyDeadline && !any("校对乐谱").exists && !any("识别失败").exists {
            Thread.sleep(forTimeInterval: 0.3)
        }
        XCTAssertTrue(any("校对乐谱").exists, "second page proofreading ready; labels=\(labels("识别").prefix(18))")
        XCTAssertFalse(any("识别失败").exists, "second page recognition did not fail")
        settle(2)
        shot("ap06-56-rebuild-second-page-proofreading-ready")
        _ = acknowledgeAll()
        let save = app.buttons["保存到乐谱"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 8) && save.isEnabled, "second proof can be saved")
        shot("ap06-57-rebuild-second-page-acknowledged")
        save.tap()
        XCTAssertTrue(app.buttons["打开曲谱"].waitForExistence(timeout: 90), "all proofs saved offers rebuilt whole book")
        XCTAssertFalse(any("尚未保存").exists, "second proof saved cleanly")
        shot("ap06-58-rebuild-all-proofs-saved-open-score")
        app.buttons["打开曲谱"].tap()
        ensureReaderChrome()
        let bookPage = pageText()
        print("R222 AP06 REBUILD READER PAGE=\(bookPage)")
        XCTAssertNotEqual(bookPage, "(no-page)", "rebuilt whole book opens in reader")
        shot("ap06-59-rebuild-opened-whole-book")
        mark("R222 AP06 REBUILD DONE PAGE=\(bookPage)")
    }


    /// D-100 acceptance: after the real save has rebuilt the whole book and
    /// consumed Pending, kill the app and reopen the generated book from the
    /// library. This does not mutate library data and only observes the UI.
    func testD100ReopenRebuiltBookAndProofState() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        typeSearch("ap06-proof-pdf")
        let original = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "ap06-proof-pdf", "2 页")).firstMatch
        let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "ap06-proof-pdf", " 页")).firstMatch
        XCTAssertTrue(original.waitForExistence(timeout: 12), "original card remains 2 pages; labels=\(labels("ap06-proof-pdf").prefix(12))")
        XCTAssertTrue(generated.waitForExistence(timeout: 12), "linked generated book card after reopen; labels=\(labels("ap06-proof-pdf").prefix(12))")
        print("R222 D100 REOPEN CARDS original=\(original.label) generated=\(generated.label)")
        shot("d100-reopen-01-library-original-and-rebuilt-book")
        generated.tap()
        settle(2.5)
        ensureReaderChrome()
        XCTAssertTrue(waitPage("第 4 / 4 页", 20), "reopened rebuilt book at migrated continuation; got \(pageText())")
        XCTAssertTrue(app.buttons["取消本页书签"].firstMatch.waitForExistence(timeout: 8), "migrated whole-book bookmark visible after reopen")
        print("R222 D100 REOPEN READER PAGE=\(pageText()) BOOKMARK=取消本页书签")
        shot("d100-reopen-02-rebuilt-book-page4-bookmark")
        mark("R222 D100 REOPEN DONE PAGE=\(pageText())")
    }


    /// D-100 stronger fixture: before rebuilding, open the existing linked
    /// whole book through the real UI, turn to its later page, bookmark that
    /// page through the real control, and leave the reading position there.
    func testD100SeedWholeBookBookmarkAndReadingPosition() {
        continueAfterFailure = false
        launch()
        clearSearchIfAny()
        typeSearch("ap06-proof-pdf")
        let generated = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "ap06-proof-pdf", " 页")).firstMatch
        XCTAssertTrue(generated.waitForExistence(timeout: 12), "existing linked book card; labels=\(labels("ap06-proof-pdf").prefix(12))")
        generated.tap()
        settle(2.5)
        ensureReaderChrome()
        let first = pageText()
        XCTAssertNotEqual(first, "(no-page)", "old linked whole book reader page")
        shot("d100-seed-01-old-book-page1")
        print("R222 D100 SEED OLD BOOK INITIAL=\(first)")
        let right = app.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5))
        right.tap(); settle(1.8)
        let later = pageText()
        XCTAssertNotEqual(later, first, "turned to later page of old whole book")
        let add = app.buttons["给本页加书签"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 8), "old book add bookmark control")
        add.tap(); settle(0.8)
        XCTAssertTrue(containing("已加入书签").waitForExistence(timeout: 6), "bookmark added receipt")
        settle(2)
        shot("d100-seed-02-old-book-later-page-bookmarked")
        print("R222 D100 SEED OLD BOOK LATER=\(later) BOOKMARKED")
        app.terminate(); settle(1)
        launch()
        clearSearchIfAny()
        typeSearch("ap06-proof-pdf")
        let again = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND NOT (label CONTAINS %@)", "ap06-proof-pdf", " 页")).firstMatch
        XCTAssertTrue(again.waitForExistence(timeout: 12), "linked book after seed relaunch")
        again.tap(); settle(2.5)
        ensureReaderChrome()
        XCTAssertEqual(pageText(), later, "seeded reading position survives relaunch before rebuild")
        XCTAssertTrue(app.buttons["取消本页书签"].firstMatch.waitForExistence(timeout: 8), "seeded whole-book bookmark survives relaunch")
        shot("d100-seed-03-old-book-bookmark-position-reopened")
        print("R222 D100 SEED CONFIRMED PAGE=\(pageText()) BOOKMARK=取消本页书签")
        mark("R222 D100 SEED DONE PAGE=\(pageText())")
    }

}
